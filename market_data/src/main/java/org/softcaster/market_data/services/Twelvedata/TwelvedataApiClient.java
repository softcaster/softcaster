/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Twelvedata;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.commons.xml.ParamsMgr;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Cambi da api.twelvedata.com. La chiave e' il parametro TWELVEDATA_API_KEY di
 * conf/params.xml; viaggia nell'header, cosi' non finisce negli URL dei log.
 */
public class TwelvedataApiClient {

    private static final String API_KEY_PARAM = "TWELVEDATA_API_KEY";

    /**
     * Ora del settlement CME dei future e delle opzioni sui cambi: 14:00 di
     * Chicago, 15:00 di New York.
     */
    private static final LocalTime SETTLEMENT_TIME = LocalTime.of(15, 0);
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /**
     * Minuti prima del settlement in cui si accetta l'ultimo prezzo.
     */
    private static final int WINDOW_MINUTES = 10;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ObjectMapper mapper = new ObjectMapper();
    private final RestClient restClient;

    public TwelvedataApiClient() {
        this.restClient = RestClient.builder()
                .baseUrl("https://api.twelvedata.com/")
                .build();
    }

    /**
     * Cambio corrente.
     */
    public Node getRate(String symbol) {
        JsonNode root = fetch(symbol, "exchange_rate?symbol={symbol}", symbol);
        if (root == null) {
            return null;
        }
        double rate = root.path("rate").asDouble(0.);
        if (!(rate > 0.)) {
            LoggerMgr.logError("Twelvedata " + symbol + ": no rate");
            return null;
        }
        return node(symbol, new Data(rate, rate));
    }

    /**
     * Cambio del giorno indicato all'ora del settlement CME: chiusura
     * dell'ultimo minuto prima delle 15:00 di New York. Data e' quella
     * richiesta, l'ora e' quella italiana.
     *
     * @return null se per quel giorno non c'e' (fine settimana, o settlement non
     * ancora avvenuto): mai il cambio di un altro giorno
     */
    public Node getRate(String symbol, LocalDate referenceDate) {
        // a mercato chiuso il servizio ripete un prezzo fermo
        if (referenceDate.getDayOfWeek().getValue() > 5) {
            LoggerMgr.logError("Twelvedata " + symbol + ": " + referenceDate + " is not a business day");
            return null;
        }
        ZonedDateTime settlement =ZonedDateTime.of(referenceDate, SETTLEMENT_TIME, NEW_YORK);
        if (settlement.isAfter(ZonedDateTime.now(NEW_YORK))) {
            LoggerMgr.logError("Twelvedata " + symbol + ": no rate of " + referenceDate
                    + " yet, available after " + settlement.withZoneSameInstant(ROME).toLocalTime() + " Italian time");
            return null;
        }
        LocalDateTime end = settlement.toLocalDateTime().minusMinutes(1);
        LocalDateTime start = settlement.toLocalDateTime().minusMinutes(WINDOW_MINUTES);
        JsonNode root = fetch(symbol, "time_series?symbol={symbol}&interval=1min&timezone={zone}"
                + "&start_date={start}&end_date={end}",
                symbol, NEW_YORK.getId(), start.format(DATE_TIME), end.format(DATE_TIME));
        if (root == null) {
            return null;
        }
        LocalDateTime last = null;
        double rate = 0.;
        for (JsonNode bar : root.path("values")) {
            LocalDateTime time = LocalDateTime.parse(bar.path("datetime").asText(), DATE_TIME);
            double close = bar.path("close").asDouble(0.);
            if (close > 0. && !time.isBefore(start) && !time.isAfter(end) && (last == null || time.isAfter(last))) {
                last = time;
                rate = close;
            }
        }
        if (last == null) {
            LoggerMgr.logError("Twelvedata " + symbol + ": no rate of " + referenceDate + " at 15:00 New York");
            return null;
        }
        // la barra HH:mm chiude al minuto dopo
        LocalTime time = last.plusMinutes(1).atZone(NEW_YORK).withZoneSameInstant(ROME).toLocalTime();
        return node(symbol, new Data(rate, rate, referenceDate, time));
    }

    private static Node node(String symbol, Data data) {
        return new Node(symbol,
                null,
                null, // DaycountBasis
                null, // Compounding
                null, // CurveNodeType
                data);
    }

    /**
     * Risposta JSON, null (con il motivo nel log) se la chiave manca, la
     * chiamata fallisce o il servizio risponde con un errore, es. limite di
     * richieste al minuto.
     */
    private JsonNode fetch(String symbol, String uri, Object... variables) {
        String apiKey = ParamsMgr.getInstance().getParamValue(API_KEY_PARAM);
        if (apiKey == null || apiKey.isBlank()) {
            LoggerMgr.logError("Twelvedata " + symbol + ": " + API_KEY_PARAM + " missing in conf/params.xml");
            return null;
        }
        try {
            String json = restClient.get()
                    .uri(uri, variables)
                    .header("Authorization", "apikey " + apiKey.trim())
                    .header("Accept", "application/json")
                    .retrieve()
                    .body(String.class);
            JsonNode root = json == null ? null : mapper.readTree(json);
            if (root == null || "error".equals(root.path("status").asText())) {
                LoggerMgr.logError("Twelvedata " + symbol + ": "
                        + (root == null ? "empty response" : root.path("message").asText()));
                return null;
            }
            return root;
        } catch (RestClientException | JsonProcessingException ex) {
            LoggerMgr.logError("Twelvedata " + symbol + ": " + ex.getMessage());
            return null;
        }
    }
}
