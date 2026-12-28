/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Euribor;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;
import org.softcaster.engine.enums.Tenor;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;

public class EuriborScraper {

    enum REQUEST_TYPE {
        REQUEST_TYPE_1WEEK
    }

    private static final String URL = "https://www.euribor-rates.eu/en/current-euribor-rates/";
    private static final String ONE_MONTH = "1/euribor-rate-1-month/";
    private static final String THREE_MONTHS = "2/euribor-rate-3-months/";
    private static final String SIX_MONTH = "3/euribor-rate-6-months/";
    private static final String ONE_WEEK = "5/euribor-rate-1-week/";
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static Map<LocalDate, BigDecimal> fetchCurrentRates(String request) throws IOException {
        Document doc = Jsoup.connect(URL + request
        )
                .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .header("Accept-Language", "en-US,en;q=0.9")
                .timeout(10_000)
                .get();

        // Isola esclusivamente la card "By day / Current rate"
        Element currentRateCard = doc.selectFirst(".card:has(.card-header:contains(Current rate))");
        if (currentRateCard == null) {
            throw new IllegalStateException("Sezione 'Current rate' non trovata nella pagina");
        }

        // LinkedHashMap mantiene l'ordine cronologico inverso della tabella
        Map<LocalDate, BigDecimal> rates = new LinkedHashMap<>();

        Elements rows = currentRateCard.select(".card-body table tbody tr");
        for (Element row : rows) {
            Elements cols = row.select("td");
            if (cols.size() < 2) {
                continue;
            }

            LocalDate date = LocalDate.parse(cols.get(0).text().trim(), DATE_FORMATTER);

            String rawRate = cols.get(1).text()
                    .replace("%", "")
                    .replace(",", ".")
                    .replace("\u00A0", "") // rimuove eventuali spazi non-breaking (&nbsp;)
                    .trim();

            rates.put(date, new BigDecimal(rawRate));
        }

        return rates;
    }

    /**
     * Pagina della scadenza, null se non gestita.
     */
    static String getRequest(Tenor tenor) {
        if (tenor == null) {
            return null;
        }
        return switch (tenor) {
            case W1 ->
                ONE_WEEK;
            case M1 ->
                ONE_MONTH;
            case M3 ->
                THREE_MONTHS;
            case M6 ->
                SIX_MONTH;
            default ->
                null;
        };
    }

    /**
     * Ultimi fixing della scadenza, in decimale.
     */
    public Map<LocalDate, BigDecimal> getFixings(Tenor tenor) throws IOException {
        Map<LocalDate, BigDecimal> fixings = new LinkedHashMap<>();
        fetchCurrentRates(getRequest(tenor)).forEach((date, rate) -> fixings.put(date, rate.movePointLeft(2)));
        return fixings;
    }

    private String getSymbol(String request) {
        return switch (request) {
            case ONE_WEEK ->
                "1 Week";
            case ONE_MONTH ->
                "1 Month";
            case THREE_MONTHS ->
                "3 Months";
            case SIX_MONTH ->
                "6 Months";
            default ->
                "";
        };
    }

    private Offset getOffset(String request) {
        Offset offset = null;
        switch (request) {
            case ONE_WEEK ->
                offset = new Offset(7, OffsetType.DAYS);
            case ONE_MONTH ->
                offset = new Offset(1, OffsetType.MONTHS);
            case THREE_MONTHS ->
                offset = new Offset(3, OffsetType.MONTHS);
            case SIX_MONTH ->
                offset = new Offset(6, OffsetType.MONTHS);
            default -> {
            }
        }
        return offset;
    }

    private Node getRate(String request, LocalDate referenceDate) throws IOException {
        Map<LocalDate, BigDecimal> rates = fetchCurrentRates(request);
        BigDecimal rate = rates.get(referenceDate);

        if (rate != null) {
            return new Node(
                    getSymbol(request),
                    getOffset(request),
                    // deposito: tasso semplice ACT/360, come lo vuole CurveBootstrapper
                    DaycountBasis.ACT_360,
                    Compounding.SIMPLE,
                    CurveNodeType.MONEY_MARKET,
                    new Data(rate.doubleValue() / 100., rate.doubleValue() / 100., referenceDate, null));
        }

        return null;
    }

    /**
     * Tassi del giorno per tutte le scadenze. Lista vuota se ne manca anche
     * una sola (il fixing si pubblica il giorno lavorativo dopo): con una curva
     * parziale MDS cancellerebbe gli altri nodi.
     */
    public List<Node> getRates(LocalDate referenceDate) throws IOException {
        List<Node> rates = new ArrayList<>();
        for (String request : List.of(ONE_WEEK, ONE_MONTH, THREE_MONTHS, SIX_MONTH)) {
            Node rate = getRate(request, referenceDate);
            if (rate == null) {
                LoggerMgr.logError("Euribor " + getSymbol(request) + " of " + referenceDate + " not available");
                return List.of();
            }
            rates.add(rate);
        }
        return rates;
    }
    
    public static void main(String[] args) {
        try {
            Map<LocalDate, BigDecimal> rates = fetchCurrentRates(ONE_MONTH);
            rates.forEach((date, rate) -> System.out.println(date + " -> " + rate));
        } catch (IOException e) {
            System.err.println("Errore di connessione: " + e.getMessage());
        }
    }
}
