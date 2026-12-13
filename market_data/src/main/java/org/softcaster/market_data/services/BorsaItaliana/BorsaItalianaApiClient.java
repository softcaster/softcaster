/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.BorsaItaliana;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

/**
 *
 * @author ep
 */
public class BorsaItalianaApiClient {

    private final HttpClient client;
    private final String endpointTemplate = "https://grafici.borsaitaliana.it/api/instruments/%s,%s,ISIN/intraday?resolution=1MN";
    private final String refererTemplate = "https://grafici.borsaitaliana.it/summary-chart/%s-%s?lang=it";
    private final String bearerToken = "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9.eyJzdWIiOiItMSIsImV4cCI6NDkwNTU4MzU3MiwiaWF0IjoxNzUxOTgzNTcyLCJhdXRob3JpdGllcyI6W119.d7Eh_LOGqA44BH58HIiPrPIz1SLskVOPj4BRsae05cI";

    // mercato SeDeX di Borsa Italiana (covered warrant e certificati)
    private static final String SEDEX = "SEDX";

    public BorsaItalianaApiClient() {
        client = HttpClient.newHttpClient();
    }

    public Node getQuote(String symbol, Market market) {
        String endPoint = getEndpointUrl(symbol, market);
        String referer = getReferer(symbol, market);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endPoint))
                .header("Accept", "application/json")
                // Inserimento del token di autenticazione Bearer obbligatorio
                .header("Authorization", "Bearer " + bearerToken)
                .header("Referer", referer)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .GET()
                .build();

        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            ObjectMapper om = new ObjectMapper();
            Root root = om.readValue(response.body(), Root.class);
            double quote = 0.;
            java.time.LocalDate priceDate = null;
            java.time.LocalTime priceTime = null;
            if (root.intradayPoint != null && !root.intradayPoint.isEmpty()) {
                IntradayPoint last = root.intradayPoint.get(root.intradayPoint.size() - 1);
                quote = last.endPx;
                // momento dell'ultimo contratto: time = "20261211-17:03:00", endTime = "17:03:52"
                priceDate = pointDate(last.time);
                priceTime = pointTime(last.endTime);
            }
            Node node = new Node(symbol,
                    null,
                    null, // DaycountBasis
                    null, // Compounding
                    null, // CurveNodeType
                    new Data(quote, quote, priceDate, priceTime));

            return node;

        } catch (IOException | InterruptedException e) {
            LoggerMgr.logError(e.getLocalizedMessage());
            return null;
        }
    }

    // data del punto intraday: "20261211-17:03:00"
    private static java.time.LocalDate pointDate(String time) {
        if (time == null || time.length() < 8) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(time.substring(0, 8), java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        } catch (java.time.format.DateTimeParseException ex) {
            return null;
        }
    }

    // ora dell'ultimo contratto del punto: "17:03:52"
    private static java.time.LocalTime pointTime(String time) {
        if (time == null || time.isBlank()) {
            return null;
        }
        try {
            return java.time.LocalTime.parse(time.trim());
        } catch (java.time.format.DateTimeParseException ex) {
            return null;
        }
    }

    private String getEndpointUrl(String symbol, Market market) {
        String endpointUrl = "";

        switch (market) {
            case BONDS -> {
                String code = "XMIL";
                String state = symbol.substring(0, 2);
                if (state.equals("US")) {
                    code = "ETLX";
                }
                endpointUrl = String.format(endpointTemplate, symbol, code);
            }
            case FUTURES ->
                endpointUrl = String.format(endpointTemplate, symbol, "DMIL");
            // covered warrant e certificati del SeDeX (es. NLBNPIT3V7A9)
            case OPTIONS ->
                endpointUrl = String.format(endpointTemplate, symbol, SEDEX);
            default -> {
            }
        }

        return endpointUrl;
    }

    private String getReferer(String symbol, Market market) {
        String referer = "";
        switch (market) {
            case BONDS ->
                referer = String.format(refererTemplate, symbol, "MOTX");
            case FUTURES ->
                referer = String.format(refererTemplate, symbol, "XDMI");
            case OPTIONS ->
                referer = String.format(refererTemplate, symbol, SEDEX);
            default -> {
            }
        }

        return referer;
    }
}
