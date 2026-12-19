/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_incubator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

record FxHistoricalRate(
        LocalDate referenceDate,
        BigDecimal rate
        ) {

}

public class InvestingFxHistorical {

    private static final String URL
            = "https://www.investing.com/currencies/eur-usd-historical-data";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public InvestingFxHistorical() {

        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        this.objectMapper = new ObjectMapper();
    }

    public List<FxHistoricalRate> download() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(URL))
                .header("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,"
                        + "application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Referer", "https://www.investing.com/")
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                    "HTTP Error: " + response.statusCode()
            );
        }

        Document document = Jsoup.parse(response.body());

        List<FxHistoricalRate> result = new ArrayList<>();

        for (Element script
                : document.select("script[type=application/json]")) {

            String json = script.data();

            if (json == null || json.isBlank()) {
                json = script.html();
            }

            try {
                JsonNode root = objectMapper.readTree(json);

                extractRates(root, result);

            } catch (Exception ex) {
                // Il tag potrebbe contenere JSON non pertinente.
            }
        }

        return result;
    }

    private void extractRates(
            JsonNode node,
            List<FxHistoricalRate> result) {

        if (node == null) {
            return;
        }

        if (node.isObject()) {

            if (node.has("rowDateTimestamp")
                    && node.has("last_close")) {

                BigDecimal close = new BigDecimal(
                        node.get("last_close").asText()
                );

                // Gestione timestamp in secondi o millisecondi.
                String timestamp = node.get("rowDateTimestamp").asText();

                LocalDate date = Instant.parse(timestamp)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate();
                result.add(new FxHistoricalRate(date, close));
            }

            node.elements().forEachRemaining(
                    child -> extractRates(child, result)
            );

        } else if (node.isArray()) {

            node.elements().forEachRemaining(
                    child -> extractRates(child, result)
            );
        }
    }

    public static void main(String[] args) throws Exception {

        InvestingFxHistorical investing
                = new InvestingFxHistorical();

        List<FxHistoricalRate> rates = investing.download();

        rates.forEach(rate
                -> System.out.println(
                        rate.referenceDate() + " -> " + rate.rate()
                )
        );
    }
}
