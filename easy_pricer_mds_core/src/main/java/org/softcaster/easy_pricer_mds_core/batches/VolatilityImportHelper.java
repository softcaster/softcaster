package org.softcaster.easy_pricer_mds_core.batches;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.softcaster.core.data.ForexMasterData;
import org.softcaster.core.data.VolatilityPoint;
import org.softcaster.core.data.VolatilitySurfaceDAO;
import org.softcaster.core.data.VolatilitySurfaceEntity;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.FxForwardCalculator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Batch delle superfici di volatilita' delle coppie di cambi dalle griglie
 * QuikStrike Settlements delle opzioni CME sul future (es. EUU sul future 6E),
 * un file per scadenza: EURUSD-VOL_EUUH7_20261216.txt.
 *
 * Le volatilita' di future e spot coincidono di fatto (il future su cambi e'
 * un forward): i punti vanno sulla superficie della coppia, con lo strike
 * portato in termini di forward della coppia alla consegna OTC della stessa
 * scadenza, K x F_coppia / F_future (stessa moneyness,
 * FxForwardCalculator.optionForward). Le opzioni OTC e gli accumulator leggono
 * la superficie con il proprio strike; le opzioni su future riportano il loro
 * (OptionCalculator.surfaceVolatility).
 *
 * Salvataggio (VolatilitySurfaceDAO.replacePoints): una rilevazione completa;
 * una data piu' recente della superficie corrente la sposta nello storico.
 */
@Service("volatilityImportHelper")
public class VolatilityImportHelper {

    private static final Logger log = LoggerFactory.getLogger(VolatilityImportHelper.class);

    // griglie QuikStrike Settlements delle opzioni su future su cambi (EUU): premio
    // minimo dell'opzione fuori dal denaro 0,0005 (5 tick), strike entro il 90%-110% del future
    private static final double GRID_MIN_PREMIUM = 0.0005;
    private static final double GRID_MIN_MONEYNESS = 0.9;
    private static final double GRID_MAX_MONEYNESS = 1.1;
    public static final String GRID_SOURCE = "QUIKSTRIKE_SETTLE";

    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private VolatilitySurfaceDAO volatilitySurfaceDAO;
    @Autowired
    private FxForwardCalculator fxForwardCalculator;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;
    @Autowired
    private org.softcaster.core.data.InstrumentQuoteDAO instrumentQuoteDAO;

    /**
     * Esito di un import: data di rilevazione, opzioni lette, punti caricati e
     * opzioni scartate per motivo.
     */
    public record ImportResult(String surface, LocalDate referenceDate, int options, int loaded, Map<String, Integer> skipped,
            List<String> warnings) {

        public ImportResult(String surface, LocalDate referenceDate, int options, int loaded, Map<String, Integer> skipped) {
            this(surface, referenceDate, options, loaded, skipped, List.of());
        }

        public String describe() {
            return surface + " as of " + referenceDate + ": " + loaded + " points from " + options + " options"
                    + (skipped.isEmpty() ? "" : ", skipped " + skipped)
                    + (warnings.isEmpty() ? "" : "\n  WARNING: " + String.join("\n  WARNING: ", warnings));
        }
    }

    /**
     * Griglie QuikStrike Settlements della superficie con la data piu'
     * recente (EURUSD-VOL_EUUH7_20261216.txt, una per scadenza), vuoto se non
     * ce ne sono.
     */
    public static List<Path> settlementGridFiles(Path directory, String surfaceCode) {
        List<Path> files = QuikStrikeSettlements.files(directory, surfaceCode);
        LocalDate last = files.stream().map(QuikStrikeSettlements::fileDate).filter(java.util.Objects::nonNull)
                .max(LocalDate::compareTo).orElse(null);
        return last == null ? List.of() : files.stream().filter(f -> last.equals(QuikStrikeSettlements.fileDate(f))).toList();
    }

    /**
     * Superficie della coppia dalle griglie QuikStrike Settlements delle
     * opzioni sul future su cambi (es. EUU su 6E), tutte della stessa data:
     * una rilevazione completa con le scadenze dei file. Per ogni scadenza:
     * future dalla parita' put-call, volatilita' di settlement CME delle
     * opzioni fuori dal denaro con premio sufficiente, strike portato nel
     * forward della coppia alla scadenza (K x F_coppia / F_future, stessa
     * moneyness).
     *
     * Scadenza delle opzioni mensili e trimestrali CME su cambi: secondo
     * venerdi' prima del terzo mercoledi' del mese (EUUH7: 05/03/2027); se
     * festivo, il lavorativo precedente. Sottostante: il future trimestrale
     * del mese o il successivo (6EH7 per EUUF7, EUUG7, EUUH7).
     *
     * @param futureSymbol simbolo CME del future (6E): il prezzo del future
     *                     nel DB della stessa data si confronta con quello implicito
     * @param maxDate      data ufficiale: griglie successive rifiutate
     */
    public ImportResult importSettlementGrids(String code, List<Path> files, String futureSymbol, LocalDate maxDate) {
        log.info("=== Volatility import {} from {} ===", code, files);
        List<QuikStrikeSettlements.Grid> grids = new ArrayList<>();
        for (Path file : files) {
            String text = QuikStrikeSettlements.read(file);
            if (!QuikStrikeSettlements.isGrid(text)) {
                throw new IllegalArgumentException(file.getFileName() + " is not a QuikStrike Settlements grid"
                        + " (Standard report, Prices view)");
            }
            grids.add(QuikStrikeSettlements.parse(file, text, QuikStrikeSettlements::decimal));
        }
        if (grids.isEmpty()) {
            throw new IllegalArgumentException("No settlement grid for " + code);
        }
        LocalDate date = grids.get(0).date();
        if (grids.stream().anyMatch(g -> !g.date().equals(date))) {
            throw new IllegalArgumentException("Settlement grids of " + code + " with different dates: " + files);
        }
        if (date.isAfter(maxDate)) {
            throw new IllegalArgumentException("Settlements of " + code + " as of " + date + ", after the official date " + maxDate);
        }
        ImportResult result = transactionTemplate.execute(status -> importGridsInTransaction(code, grids, futureSymbol, date));
        log.info("=== {} ===", result.describe());
        return result;
    }

    private ImportResult importGridsInTransaction(String code, List<QuikStrikeSettlements.Grid> grids, String futureSymbol,
            LocalDate date) {
        VolatilitySurfaceEntity surface = volatilitySurfaceDAO.findByCode(code)
                .orElseThrow(() -> new NoSuchElementException("Volatility surface not found: " + code));
        if (!(Hibernate.unproxy(surface.getUnderlying()) instanceof ForexMasterData pair)) {
            throw new IllegalArgumentException("Volatility surface " + code + " is not on a currency pair");
        }
        marketDataService.loadSpotPrice();
        marketDataService.reloadCurves(List.of(pair.getCcyIrc(), pair.getBcyIrc()));
        org.softcaster.easy_pricer_mds_core.Calendar calendar = new org.softcaster.easy_pricer_mds_core.Calendar(pair.getCurrencyList());

        Integer id = surface.getIdVolatilitySurface();
        Map<String, Integer> skipped = new TreeMap<>();
        List<String> warnings = new ArrayList<>();
        List<VolatilityPoint> points = new ArrayList<>();
        java.util.Set<LocalDate> expiries = new java.util.HashSet<>();
        int read = 0;
        for (QuikStrikeSettlements.Grid g : grids) {
            read += g.rows().size();
            LocalDate expiry = fxOptionExpiry(g, calendar);
            if (!expiry.isAfter(date)) {
                skipped.merge(g.series() + " expired", g.rows().size(), Integer::sum);
                continue;
            }
            if (!expiries.add(expiry)) {
                throw new IllegalArgumentException("Two settlement files with the expiry of " + g.series() + " as of " + date);
            }
            double future = g.impliedFuture();
            double pairForward = fxForwardCalculator.optionForward(pair, date, expiry);
            int before = points.size();
            for (QuikStrikeSettlements.Row r : g.usableRows(GRID_MIN_PREMIUM, GRID_MIN_MONEYNESS, GRID_MAX_MONEYNESS, skipped)) {
                points.add(new VolatilityPoint(id, date, expiry, round(r.strike() * pairForward / future), r.volatility(),
                        GRID_SOURCE));
            }
            log.info("{} as of {}: {} settlements, {} strikes, expiry {}, future {}, pair forward {}", code, date,
                    g.series(), points.size() - before, expiry, future, pairForward);
            if (futureSymbol != null && !futureSymbol.isBlank()) {
                String futureCode = futureSymbol + g.underlyingMonth();
                org.softcaster.core.data.InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(futureCode);
                Double tick = quote != null && Hibernate.unproxy(quote.getMasterData())
                        instanceof org.softcaster.core.data.FutureMasterData f && f.getProduct() != null
                        ? f.getProduct().getTickSize() : null;
                double tolerance = Math.max(2 * (tick == null ? 0. : tick), 0.0002);
                for (String w : QuikStrikeSettlements.quoteWarnings(futureCode, quote, tick, g, future, tolerance)) {
                    if (!warnings.contains(w)) {
                        warnings.add(w);
                    }
                }
            }
        }
        if (points.isEmpty()) {
            throw new IllegalArgumentException("No usable volatility in the settlement grids of " + code + ": " + skipped);
        }
        volatilitySurfaceDAO.replacePoints(id, date, points);
        return new ImportResult(code, date, read, points.size(), skipped, warnings);
    }

    /**
     * Secondo venerdi' prima del terzo mercoledi' del mese dell'opzione, il
     * lavorativo precedente se festivo.
     */
    static LocalDate fxOptionExpiry(QuikStrikeSettlements.Grid grid, org.softcaster.easy_pricer_mds_core.Calendar calendar) {
        LocalDate thirdWednesday = grid.optionMonth().atDay(1)
                .with(java.time.temporal.TemporalAdjusters.dayOfWeekInMonth(3, java.time.DayOfWeek.WEDNESDAY));
        LocalDate friday = thirdWednesday.minusDays(12);
        return calendar.isBusinessDay(friday) ? friday : calendar.getPreviousBusinessDate(friday, 1);
    }

    private static double round(double strike) {
        return Math.round(strike * 1e6) / 1e6;
    }
}
