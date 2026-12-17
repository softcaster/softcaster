package org.softcaster.easy_pricer_mds_core.batches;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.softcaster.core.data.BondFutureMasterData;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.core.data.VolatilityForward;
import org.softcaster.core.data.VolatilityPoint;
import org.softcaster.core.data.VolatilitySurfaceDAO;
import org.softcaster.core.data.VolatilitySurfaceEntity;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Superficie di volatilita' di un future su titoli di stato dai grafici
 * QuikVol di CME (QuikStrike), vista Constant Maturity: la risposta del
 * grafico copiata dagli strumenti del browser (Network, Copy response) e
 * salvata nella cartella CME_VOL_DIRECTORY con il codice della superficie
 * nel nome (FV-VOL.txt, FV-VOL_ATM.json...), oppure dalla griglia dei
 * settlement di QuikStrike. Tre formati, riconosciuti dal contenuto:
 *
 *  1. ATM &gt; Implied vs Actual: JSON {"d": {"Series": [...]}}, una serie
 *     "FV_30 ATM" con un punto al giorno: x = data (millisecondi UTC),
 *     Future = prezzo del future, ATMVol = volatilita' ATM (decimale). La
 *     serie storica (20-Day HV) si ignora;
 *  2. Vol Curves &gt; By Strike: aggiornamento parziale di pagina ASP.NET con
 *     lo script del grafico; nel parametro JSONSettings la serie
 *     "FV_30 (11/12/2026)" ha punti x = strike, y = volatilita' (decimale).
 *     La data e' nel formato della cultura del prodotto (Product.Culture:
 *     it-IT giorno/mese, en-US mese/giorno);
 *  3. QuikStrike &gt; Settlements, report Standard, vista Prices: la griglia
 *     copiata dalla pagina, un file per scadenza con serie e data nel nome
 *     perche' la griglia non le riporta (FV-VOL_FVH7_20261216.txt). Colonne:
 *     call chg/prior/settle, strike, put settle/prior/chg, volatilita'
 *     settle/prior/chg, volatilita' in bp (3), open interest (4). Premi in
 *     64esimi (9,215 = 9 + 21,5/64). Scadenze quotate vere: a parita' di data
 *     i settlement sostituiscono lo smile a scadenza costante.
 *
 * Formati 1 e 2: volatilita' di Black sul prezzo del future, a scadenza costante di N giorni
 * (FV_30 = 30 giorni): ogni rilevazione e' una sola scadenza, data + N
 * giorni. Lo smile per strike e' una rilevazione completa
 * (VolatilitySurfaceDAO.replacePoints), con il forward = future del giorno se
 * lo storico ATM lo riporta. I giorni dello storico ATM senza una rilevazione
 * gia' salvata diventano rilevazioni con il solo punto ATM (strike vuoto:
 * volatilita' uguale per ogni strike) e il forward = future; i giorni gia'
 * salvati (es. con lo smile) non si toccano.
 */
@Service("bondFutureVolatilityImportHelper")
public class BondFutureVolatilityImportHelper {

    private static final Logger log = LoggerFactory.getLogger(BondFutureVolatilityImportHelper.class);

    public static final String SOURCE = "QUIKSTRIKE";

    // FV_30, TY_30...: simbolo del prodotto e giorni della scadenza costante
    private static final Pattern CONSTANT_MATURITY = Pattern.compile("^\\s*([A-Z0-9]+)_(\\d+)\\b");
    // data nel nome della serie dello smile: "FV_30 (11/12/2026)"
    private static final Pattern SERIES_DATE = Pattern.compile("\\((\\d{1,2}/\\d{1,2}/\\d{4})\\)");
    // quantificatori possessivi: la stringa e' lunga decine di KB, con l'alternanza normale la regex va in StackOverflow
    private static final Pattern JSON_SETTINGS = Pattern.compile("\"JSONSettings\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"");

    public static final String SETTLEMENT_SOURCE = "QUIKSTRIKE_SETTLE";

    // premio minimo dell'opzione fuori dal denaro, 2/64 (4 tick): sotto, la volatilita' e' rumore del tick
    private static final double SETTLEMENT_MIN_PREMIUM = 2. / 64.;
    private static final double SETTLEMENT_MIN_MONEYNESS = 0.9;
    private static final double SETTLEMENT_MAX_MONEYNESS = 1.1;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private VolatilitySurfaceDAO volatilitySurfaceDAO;
    @Autowired
    private InstrumentQuoteDAO instrumentQuoteDAO;

    /**
     * Volatilita' ATM di un giorno (storico ATM).
     */
    record AtmPoint(LocalDate date, int days, double future, double volatility) {
    }

    /**
     * Smile per strike di un giorno.
     */
    record StrikeCurve(LocalDate date, int days, TreeMap<Double, Double> volatilities) {
    }

    /**
     * Contenuto dei file letti.
     */
    record QuikVolData(List<AtmPoint> atm, List<StrikeCurve> curves) {
    }

    /**
     * Scadenza delle opzioni mensili CBOT sui Treasury: ultimo venerdi' che
     * precede di almeno due giorni lavorativi l'ultimo lavorativo del mese
     * prima di quello dell'opzione (FVH7: 19/02/2027); se festivo, il
     * lavorativo precedente.
     */
    static LocalDate treasuryOptionExpiry(QuikStrikeSettlements.Grid grid, Calendar calendar) {
        LocalDate last = calendar.getPreviousBusinessDate(grid.optionMonth().atDay(1), 1);
        LocalDate friday = calendar.getPreviousBusinessDate(last, 2)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        return calendar.isBusinessDay(friday) ? friday : calendar.getPreviousBusinessDate(friday, 1);
    }

    /**
     * File QuikVol della superficie nella cartella: il nome inizia con il
     * codice della superficie (FV-VOL.txt, FV-VOL_ATM.json, FV-VOL_20261211.txt),
     * estensione .txt o .json.
     */
    public static List<Path> surfaceFiles(Path directory, String surfaceCode) {
        Pattern name = Pattern.compile(Pattern.quote(surfaceCode) + "([_ ].*)?\\.(txt|json)", Pattern.CASE_INSENSITIVE);
        try (var files = Files.list(directory)) {
            return files.filter(p -> Files.isRegularFile(p) && name.matcher(p.getFileName().toString()).matches())
                    .sorted().toList();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + directory + ": " + e.getMessage(), e);
        }
    }

    /**
     * @param code superficie del future (es. FV-VOL, sottostante ZFH7)
     * @param files risposte dei grafici QuikVol (storico ATM e/o smile per strike)
     * @param maxDate ultima data di rilevazione accettata (data ufficiale)
     * @return esito: data della rilevazione piu' recente, punti letti e caricati
     */
    public VolatilityImportHelper.ImportResult importFiles(String code, List<Path> files, LocalDate maxDate) {
        log.info("=== Volatility import {} from {} ===", code, files);
        if (files.isEmpty()) {
            throw new IllegalArgumentException("No QuikVol file for " + code);
        }
        List<AtmPoint> atm = new ArrayList<>();
        List<StrikeCurve> curves = new ArrayList<>();
        List<QuikStrikeSettlements.Grid> grids = new ArrayList<>();
        for (Path file : files) {
            String text = QuikStrikeSettlements.read(file);
            if (QuikStrikeSettlements.isGrid(text)) {
                grids.add(QuikStrikeSettlements.parse(file, text, QuikStrikeSettlements::sixtyFourths));
                continue;
            }
            QuikVolData data = parse(file);
            atm.addAll(data.atm());
            curves.addAll(data.curves());
        }
        VolatilityImportHelper.ImportResult result = transactionTemplate.execute(status ->
                importInTransaction(code, atm, curves, grids, maxDate));
        log.info("=== {} ===", result.describe());
        return result;
    }

    private VolatilityImportHelper.ImportResult importInTransaction(String code, List<AtmPoint> atm,
            List<StrikeCurve> curves, List<QuikStrikeSettlements.Grid> grids, LocalDate maxDate) {
        VolatilitySurfaceEntity surface = volatilitySurfaceDAO.findByCode(code)
                .orElseThrow(() -> new NoSuchElementException("Volatility surface not found: " + code));
        if (!(Hibernate.unproxy(surface.getUnderlying()) instanceof BondFutureMasterData future)) {
            throw new IllegalArgumentException("Volatility surface " + code + " is not on a bond future");
        }
        Integer id = surface.getIdVolatilitySurface();
        Map<String, Integer> skipped = new TreeMap<>();
        Map<LocalDate, AtmPoint> atmByDate = new TreeMap<>();
        for (AtmPoint a : atm) {
            atmByDate.put(a.date(), a);
        }
        List<String> warnings = new ArrayList<>();
        int read = atm.size() + curves.stream().mapToInt(c -> c.volatilities().size()).sum()
                + grids.stream().mapToInt(g -> g.rows().size()).sum();
        int loaded = 0;
        LocalDate last = null;

        // 0. settlement: una rilevazione per data, con le scadenze di tutti i file di quella data
        Map<LocalDate, List<QuikStrikeSettlements.Grid>> gridsByDate = new TreeMap<>();
        for (QuikStrikeSettlements.Grid g : grids) {
            if (g.date().isAfter(maxDate)) {
                skipped.merge("settlements after the official date", g.rows().size(), Integer::sum);
            } else if (!future.getCode().toUpperCase().endsWith(g.underlyingMonth())) {
                // es. FVJ7 e' su ZFM7: il suo future non e' quello della superficie
                skipped.merge(g.series() + " not on " + future.getCode(), g.rows().size(), Integer::sum);
            } else {
                gridsByDate.computeIfAbsent(g.date(), d -> new ArrayList<>()).add(g);
            }
        }
        Set<LocalDate> settlementDates = new HashSet<>();
        for (Map.Entry<LocalDate, List<QuikStrikeSettlements.Grid>> e : gridsByDate.entrySet()) {
            int saved = saveSettlements(code, id, future, e.getKey(), e.getValue(), skipped, warnings);
            if (saved > 0) {
                settlementDates.add(e.getKey());
                loaded += saved;
                last = e.getKey(); // date crescenti
            }
        }

        // 1. smile per strike, in ordine di data: l'ultimo resta la superficie corrente
        List<StrikeCurve> sorted = curves.stream().sorted((a, b) -> a.date().compareTo(b.date())).toList();
        Set<LocalDate> smileDates = new HashSet<>(settlementDates);
        for (StrikeCurve c : sorted) {
            if (settlementDates.contains(c.date())) {
                skipped.merge("smile replaced by settlements", c.volatilities().size(), Integer::sum);
                continue;
            }
            if (c.date().isAfter(maxDate)) {
                skipped.merge("smile after the official date", c.volatilities().size(), Integer::sum);
                continue;
            }
            LocalDate expiry = c.date().plusDays(c.days());
            List<VolatilityPoint> points = new ArrayList<>();
            c.volatilities().forEach((strike, vol) -> points.add(new VolatilityPoint(id, c.date(), expiry, strike, vol, SOURCE)));
            volatilitySurfaceDAO.replacePoints(id, c.date(), points);
            AtmPoint a = atmByDate.get(c.date());
            if (a != null) {
                volatilitySurfaceDAO.replaceForwards(id, c.date(),
                        List.of(new VolatilityForward(id, c.date(), expiry, a.future(), null, SOURCE)));
            }
            log.info("{} as of {}: smile of {} strikes, expiry {}{}", code, c.date(), points.size(), expiry,
                    a == null ? "" : ", future " + a.future());
            smileDates.add(c.date());
            loaded += points.size();
            last = last == null || c.date().isAfter(last) ? c.date() : last;
        }

        // 2. storico ATM: solo i giorni senza una rilevazione gia' salvata
        for (AtmPoint a : atmByDate.values()) {
            if (smileDates.contains(a.date())) {
                continue; // gia' usato come forward dello smile
            }
            if (a.date().isAfter(maxDate)) {
                skipped.merge("ATM after the official date", 1, Integer::sum);
                continue;
            }
            if (volatilitySurfaceDAO.findLastReferenceDate(id, a.date()).filter(a.date()::equals).isPresent()) {
                skipped.merge("ATM date already loaded", 1, Integer::sum);
                continue;
            }
            LocalDate expiry = a.date().plusDays(a.days());
            volatilitySurfaceDAO.replacePoints(id, a.date(),
                    List.of(new VolatilityPoint(id, a.date(), expiry, null, a.volatility(), SOURCE)));
            volatilitySurfaceDAO.replaceForwards(id, a.date(),
                    List.of(new VolatilityForward(id, a.date(), expiry, a.future(), null, SOURCE)));
            loaded++;
            last = last == null || a.date().isAfter(last) ? a.date() : last;
        }
        if (loaded == 0 && last == null) {
            last = volatilitySurfaceDAO.findLastReferenceDate(id, maxDate).orElse(maxDate);
        }
        return new VolatilityImportHelper.ImportResult(code, last, read, loaded, skipped, warnings);
    }

    /**
     * Rilevazione di una data dai settlement: per ogni scadenza un punto per
     * strike (volatilita' CME, se l'opzione fuori dal denaro ha un premio
     * sufficiente) e il forward = future implicito nei premi.
     *
     * @return punti salvati, 0 se nessuno e' utilizzabile
     */
    private int saveSettlements(String code, Integer id, BondFutureMasterData future, LocalDate date,
            List<QuikStrikeSettlements.Grid> grids, Map<String, Integer> skipped, List<String> warnings) {
        Calendar calendar = new Calendar(future.getProduct().getCurrency());
        List<VolatilityPoint> points = new ArrayList<>();
        List<VolatilityForward> forwards = new ArrayList<>();
        Set<LocalDate> expiries = new HashSet<>();
        for (QuikStrikeSettlements.Grid g : grids) {
            LocalDate expiry = treasuryOptionExpiry(g, calendar);
            if (!expiry.isAfter(date)) {
                skipped.merge(g.series() + " expired", g.rows().size(), Integer::sum);
                continue;
            }
            if (!expiries.add(expiry)) {
                throw new IllegalArgumentException("Two settlement files with the expiry of " + g.series() + " as of " + date);
            }
            double implied = g.impliedFuture();
            int before = points.size();
            for (QuikStrikeSettlements.Row r : g.usableRows(SETTLEMENT_MIN_PREMIUM, SETTLEMENT_MIN_MONEYNESS,
                    SETTLEMENT_MAX_MONEYNESS, skipped)) {
                points.add(new VolatilityPoint(id, date, expiry, r.strike(), r.volatility(), SETTLEMENT_SOURCE));
            }
            if (points.size() > before) {
                forwards.add(new VolatilityForward(id, date, expiry, implied, null, SETTLEMENT_SOURCE));
            }
            log.info("{} as of {}: {} settlements, {} strikes, expiry {}, future {}", code, date, g.series(),
                    points.size() - before, expiry, implied);
            Double tick = future.getProduct().getTickSize();
            for (String w : QuikStrikeSettlements.quoteWarnings(future.getCode(),
                    instrumentQuoteDAO.findByMasterDataId(future.getIdMasterData()), tick, g, implied,
                    tick == null ? 0. : 2 * tick)) {
                if (!warnings.contains(w)) {
                    warnings.add(w);
                }
            }
        }
        if (points.isEmpty()) {
            return 0;
        }
        volatilitySurfaceDAO.replacePoints(id, date, points);
        volatilitySurfaceDAO.replaceForwards(id, date, forwards);
        return points.size();
    }

    // ------------------------------------------------------------------------
    // -- Lettura dei file
    // ------------------------------------------------------------------------

    static QuikVolData parse(Path file) {
        String text = QuikStrikeSettlements.read(file);
        try {
            if (text.trim().startsWith("{")) {
                return new QuikVolData(parseAtmHistory(MAPPER.readTree(text), file), List.of());
            }
            Matcher m = JSON_SETTINGS.matcher(text);
            List<StrikeCurve> curves = new ArrayList<>();
            while (m.find()) {
                // il valore e' una stringa JSON: si toglie l'escape e si legge il JSON interno
                String settings = MAPPER.readValue("\"" + m.group(1) + "\"", String.class);
                JsonNode chart = MAPPER.readTree(settings);
                if ("strike".equalsIgnoreCase(chart.path("curvetype").asText())) {
                    curves.addAll(parseStrikeCurves(chart, file));
                }
            }
            if (curves.isEmpty()) {
                throw new IllegalArgumentException(file.getFileName() + " is not a QuikVol ATM history (Implied vs Actual),"
                        + " a Vol Curves By Strike response or a Settlements grid (Standard report)");
            }
            return new QuikVolData(List.of(), curves);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid JSON in " + file.getFileName() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Serie "XX_N ATM" della risposta Implied vs Actual.
     */
    static List<AtmPoint> parseAtmHistory(JsonNode root, Path file) {
        List<AtmPoint> points = new ArrayList<>();
        for (JsonNode series : root.path("d").path("Series")) {
            String symbol = series.path("Symbol").asText("");
            if (!symbol.toUpperCase().endsWith(" ATM")) {
                continue; // volatilita' storica (20-Day HV)
            }
            int days = constantMaturityDays(symbol, file);
            for (JsonNode p : series.path("Points")) {
                JsonNode vol = p.path("ATMVol");
                JsonNode future = p.path("Future");
                if (!vol.isNumber() || !future.isNumber() || vol.asDouble() <= 0 || vol.asDouble() >= 5) {
                    continue;
                }
                LocalDate date = Instant.ofEpochMilli(p.path("x").asLong()).atZone(ZoneOffset.UTC).toLocalDate();
                points.add(new AtmPoint(date, days, future.asDouble(), vol.asDouble()));
            }
        }
        if (points.isEmpty()) {
            throw new IllegalArgumentException("No ATM series (e.g. FV_30 ATM) in " + file.getFileName()
                    + ": save the Constant Maturity > Implied vs Actual response");
        }
        return points;
    }

    /**
     * Serie dello smile nel JSONSettings del grafico By Strike.
     */
    static List<StrikeCurve> parseStrikeCurves(JsonNode chart, Path file) {
        String culture = chart.path("Product").path("Culture").asText("");
        DateTimeFormatter format = DateTimeFormatter.ofPattern(culture.startsWith("en-US") ? "M/d/yyyy" : "d/M/yyyy");
        List<StrikeCurve> curves = new ArrayList<>();
        for (JsonNode series : chart.path("Series")) {
            String name = series.path("name").asText("");
            Matcher d = SERIES_DATE.matcher(name);
            if (!d.find()) {
                throw new IllegalArgumentException("No date in the series '" + name + "' of " + file.getFileName());
            }
            LocalDate date;
            try {
                date = LocalDate.parse(d.group(1), format);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("Invalid date '" + d.group(1) + "' (culture " + culture + ") in "
                        + file.getFileName(), e);
            }
            int days = constantMaturityDays(name, file);
            TreeMap<Double, Double> vols = new TreeMap<>();
            for (JsonNode p : series.path("data")) {
                if (p.path("x").isNumber() && p.path("y").isNumber()) {
                    double strike = p.path("x").asDouble();
                    double vol = p.path("y").asDouble();
                    if (strike > 0 && vol > 0 && vol < 5) {
                        vols.put(strike, vol);
                    }
                }
            }
            if (!vols.isEmpty()) {
                curves.add(new StrikeCurve(date, days, vols));
            }
        }
        return curves;
    }

    private static int constantMaturityDays(String symbol, Path file) {
        Matcher m = CONSTANT_MATURITY.matcher(symbol);
        if (!m.find()) {
            throw new IllegalArgumentException("Series '" + symbol + "' in " + file.getFileName()
                    + " is not a constant maturity (e.g. FV_30): choose the Constant Maturity view in QuikVol");
        }
        return Integer.parseInt(m.group(2));
    }
}
