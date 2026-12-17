package org.softcaster.easy_pricer_mds_core.batches;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.softcaster.core.data.InstrumentQuote;

/**
 * Griglia di QuikStrike &gt; Settlements (report Standard, vista Prices)
 * copiata dalla pagina: un file per serie, con serie e data del settlement nel
 * nome perche' la griglia non le riporta (FV-VOL_FVH7_20261216.txt,
 * EURUSD-VOL_EUUH7_20261216.txt). Nessuna intestazione; colonne: call
 * chg/prior/settle, strike, put settle/prior/chg, volatilita'
 * settle/prior/chg, per alcuni prodotti la volatilita' in bp (3), open
 * interest (4): 14 o 17 colonne. Decimali con la virgola, migliaia col punto
 * (solo nell'open interest). Il formato dei premi dipende dal prodotto (64esimi
 * per i Treasury, decimali per i cambi): lo sceglie chi legge.
 */
final class QuikStrikeSettlements {

    // serie e data nel nome del file: <superficie>_<serie>_<aaaammgg>.txt
    private static final Pattern FILE = Pattern.compile("_([A-Z0-9]+)_(\\d{8})\\.txt$", Pattern.CASE_INSENSITIVE);
    // opzioni mensili (FVH7, EUUH7); le settimanali (FV1F7, WF4Z6) hanno altre regole di scadenza
    private static final Pattern MONTHLY_SERIES = Pattern.compile("^[A-Z0-9]{2,3}([FGHJKMNQUVXZ])(\\d)$");
    private static final String MONTH_CODES = "FGHJKMNQUVXZ";
    private static final int STRIKE = 3;
    private static final int CALL = 2;
    private static final int PUT = 4;
    private static final int VOLATILITY = 7;

    private QuikStrikeSettlements() {
    }

    /**
     * Riga della griglia: premi e volatilita' in decimale.
     */
    record Row(double strike, double call, double put, double volatility) {
    }

    /**
     * Griglia di una serie (es. FVH7) a una data.
     */
    record Grid(String series, LocalDate date, List<Row> rows) {

        /**
         * Future implicito nei premi: parita' put-call allo strike con call e
         * put piu' vicine, dove sconto ed esercizio anticipato non contano.
         */
        double impliedFuture() {
            Row atm = rows.stream()
                    .min(Comparator.comparingDouble(r -> Math.abs(r.call() - r.put()))).orElseThrow();
            return atm.strike() + atm.call() - atm.put();
        }

        /**
         * Mese dell'opzione: primo anno con quella cifra dalla data del settlement.
         */
        YearMonth optionMonth() {
            Matcher m = MONTHLY_SERIES.matcher(series);
            if (!m.matches()) {
                throw new IllegalArgumentException("Series " + series
                        + " is not a monthly option (e.g. FVH7): weekly options are not supported");
            }
            int year = date.getYear();
            while (year % 10 != Integer.parseInt(m.group(2))) {
                year++;
            }
            return YearMonth.of(year, MONTH_CODES.indexOf(m.group(1)) + 1);
        }

        /**
         * Mese e anno del future sottostante, il trimestrale del mese
         * dell'opzione o il successivo: H7 per le serie F7, G7 e H7.
         */
        String underlyingMonth() {
            YearMonth month = optionMonth();
            int quarterly = (month.getMonthValue() + 2) / 3 * 3;
            return "" + MONTH_CODES.charAt(quarterly - 1) + month.getYear() % 10;
        }

        /**
         * Volatilita' per la superficie: strike la cui opzione fuori dal
         * denaro ha almeno minPremium, entro minMoneyness-maxMoneyness del
         * future implicito, con volatilita' valida; gli altri contati in
         * skipped.
         */
        List<Row> usableRows(double minPremium, double minMoneyness, double maxMoneyness,
                java.util.Map<String, Integer> skipped) {
            double future = impliedFuture();
            List<Row> usable = new ArrayList<>();
            for (Row r : rows) {
                double premium = r.strike() < future ? r.put() : r.call();
                double moneyness = r.strike() / future;
                if (premium < minPremium - 1e-9) {
                    skipped.merge("premium below minimum", 1, Integer::sum);
                } else if (moneyness < minMoneyness || moneyness > maxMoneyness) {
                    skipped.merge("strike outside range", 1, Integer::sum);
                } else if (r.volatility() <= 0 || r.volatility() >= 5) {
                    skipped.merge("no volatility", 1, Integer::sum);
                } else {
                    usable.add(r);
                }
            }
            return usable;
        }
    }

    static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8).replace("﻿", "");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    /**
     * File delle griglie della superficie nella cartella
     * (codice_serie_aaaammgg.txt), ordinati per nome.
     */
    static List<Path> files(Path directory, String surfaceCode) {
        Pattern name = Pattern.compile(Pattern.quote(surfaceCode) + "_[A-Z0-9]+_\\d{8}\\.txt", Pattern.CASE_INSENSITIVE);
        try (var files = Files.list(directory)) {
            return files.filter(p -> Files.isRegularFile(p) && name.matcher(p.getFileName().toString()).matches())
                    .sorted().toList();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + directory + ": " + e.getMessage(), e);
        }
    }

    /**
     * Data del settlement nel nome del file, null se il nome non e' quello di una griglia.
     */
    static LocalDate fileDate(Path file) {
        Matcher m = FILE.matcher(file.getFileName().toString());
        if (!m.find()) {
            return null;
        }
        try {
            return LocalDate.parse(m.group(2), DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * Griglia dei settlement: almeno una riga con tutte le colonne numeriche.
     */
    static boolean isGrid(String text) {
        return text.lines().anyMatch(l -> cells(l) != null);
    }

    /**
     * Celle di una riga della griglia, null per le intestazioni e le altre righe.
     */
    private static String[] cells(String line) {
        String[] cells = line.strip().split("\\s*\\t\\s*");
        if (cells.length != 14 && cells.length != 17) {
            return null;
        }
        for (String c : cells) {
            if (!c.matches("-?[\\d.,]+")) {
                return null;
            }
        }
        return cells;
    }

    /**
     * @param premium conversione del premio del prodotto (decimal, sixtyFourths)
     */
    static Grid parse(Path file, String text, ToDoubleFunction<String> premium) {
        String name = file.getFileName().toString();
        Matcher m = FILE.matcher(name);
        LocalDate date = fileDate(file);
        if (!m.find() || date == null) {
            throw new IllegalArgumentException(name + ": put series and date of the settlements in the file name,"
                    + " e.g. FV-VOL_FVH7_20261216.txt");
        }
        TreeMap<Double, Row> rows = new TreeMap<>();
        try {
            for (String line : text.lines().toList()) {
                String[] c = cells(line);
                if (c != null) {
                    double strike = decimal(c[STRIKE]);
                    rows.put(strike, new Row(strike, premium.applyAsDouble(c[CALL]), premium.applyAsDouble(c[PUT]),
                            decimal(c[VOLATILITY]) / 100.));
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(name + ": " + e.getMessage(), e);
        }
        return new Grid(m.group(1).toUpperCase(), date, List.copyOf(rows.values()));
    }

    static double decimal(String text) {
        return Double.parseDouble(text.replace(',', '.'));
    }

    /**
     * Premio in 64esimi: due cifre di 64esimi e una di decimi, senza gli zeri
     * finali (9,215 = 9 + 21,5/64; 0,4 = 40/64; 0,005 = 0,5/64).
     */
    static double sixtyFourths(String text) {
        Matcher m = Pattern.compile("(\\d+)(?:[.,](\\d{1,3}))?").matcher(text);
        if (!m.matches()) {
            throw new IllegalArgumentException("invalid premium in 64ths '" + text + "'");
        }
        String fraction = m.group(2) == null ? "" : m.group(2);
        double parts = Integer.parseInt((fraction + "000").substring(0, 3)) / 10.;
        if (parts >= 64) {
            throw new IllegalArgumentException("invalid premium in 64ths '" + text + "', use the Prices view");
        }
        return Integer.parseInt(m.group(1)) + parts / 64.;
    }

    /**
     * Prezzo del future nel DB, se della data dei settlement: deve essere un
     * multiplo del tick (altrimenti e' una frazione letta male, es. 26,7
     * invece di 26,75 trentaduesimi) e coincidere con quello implicito nei
     * premi, a meno dell'arrotondamento dei due premi.
     *
     * @return avvisi, vuoto se il prezzo va bene o non e' della data
     */
    static List<String> quoteWarnings(String futureCode, InstrumentQuote quote, Double tick, Grid grid,
            double implied, double tolerance) {
        List<String> warnings = new ArrayList<>();
        if (quote == null || quote.getBid() == null || !grid.date().equals(quote.getPriceDate())) {
            return warnings;
        }
        double price = quote.getBid();
        if (tick != null && tick > 0) {
            double nearest = Math.round(price / tick) * tick;
            if (Math.abs(price - nearest) > 1e-6) {
                warnings.add(futureCode + " quote " + price + " is not a multiple of the tick " + tick
                        + " (nearest price " + nearest + ")");
            }
        }
        if (Math.abs(price - implied) > tolerance) {
            warnings.add(futureCode + " quote of " + grid.date() + " is " + price + ", the " + grid.series()
                    + " settlements imply " + implied);
        }
        return warnings;
    }
}
