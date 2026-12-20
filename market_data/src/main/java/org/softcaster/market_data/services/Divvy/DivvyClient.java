package org.softcaster.market_data.services.Divvy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

/**
 * Prezzi dei bond da DivvyDiary (quotazioni di borsa, es. XFRA).
 * Il JSON e' camelCase; il prezzo e' una frazione del nominale
 * da moltiplicare per quoteFactor (100 per i bond quotati in %).
 *
 * @author softc
 */
public class DivvyClient {

    private static final String SECUTITY_HISTORICAL_URL="https://api.divvydiary.com/symbols/IT0005611741/quotes?from=2026-12-17&currency=EUR";
    private static final String SECURITY_URL = "https://api.divvydiary.com/symbols/";
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public Node getQuote(String ticker, Market market) {
        Double price = market == Market.BONDS ? getBondQuote(ticker) : null;
        if (price == null) {
            LoggerMgr.logError("DivvyClient: no price for " + ticker);
            return null;
        }
        return new Node(ticker,
                null,
                null, // DaycountBasis
                null, // Compounding
                null, // CurveNodeType
                new Data(price, price));
    }

    private Double getBondQuote(String ticker) {
        if (ticker == null || ticker.isBlank()) {
            return null;
        }
        String isin = ticker.trim().toUpperCase();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(SECURITY_URL + isin))
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                LoggerMgr.logError("DivvyClient " + isin + ": HTTP " + response.statusCode());
                return null;
            }
            JsonNode root = mapper.readTree(response.body());
            if (!isin.equalsIgnoreCase(root.path("isin").asText())) {
                LoggerMgr.logError("DivvyClient " + isin + ": not found");
                return null;
            }
            JsonNode priceNode = root.path("price");
            if (!priceNode.isNumber() || priceNode.asDouble() <= 0) {
                LoggerMgr.logError("DivvyClient " + isin + ": invalid price '" + priceNode.asText() + "'");
                return null;
            }
            // prezzo in frazione del nominale: x quoteFactor (100 per i bond in %)
            double factor = root.path("quoteFactor").asDouble(1.0);
            if (factor <= 0) {
                factor = 1.0;
            }
            // arrotonda il rumore floating (0.9733 * 100 = 97.33000000000001)
            return Math.round(priceNode.asDouble() * factor * 1e6) / 1e6;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LoggerMgr.logError("DivvyClient " + isin + ": interrupted");
            return null;
        } catch (Exception e) {
            LoggerMgr.logError("DivvyClient " + isin + ": " + e);
            return null;
        }
    }

}
