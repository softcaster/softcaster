/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.DeutscheBorse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;
import static org.softcaster.market_data.core.enums.Market.BONDS;
import static org.softcaster.market_data.core.enums.Market.CURRENCIES;
import static org.softcaster.market_data.core.enums.Market.EQUITIES;

/**
 *
 * @author softc
 */
public class DeutscheBorseClient {

    private static final String BASE_URL
            = "https://api.live.deutsche-boerse.com";

    private static final String SALT
            = "af5a8d16eb5dc49f8a72b26fd9185475c7a";

    private static final String USER_AGENT
            = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/159.0.0.0 Safari/537.36";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public DeutscheBorseClient() {
        this.httpClient = HttpClient.newHttpClient();
        this.objectMapper = new ObjectMapper();
    }

    Node getQuote(String ticker, Market market) {
        switch (market) {
            case BONDS:
                return getBondQuote(ticker);
            case EQUITIES:
            case CURRENCIES:
            default:
                return null;
        }
    }

    private static String md5(String value) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] digest = md.digest(value.getBytes("UTF-8"));
        return HexFormat.of().formatHex(digest);
    }

    private HttpRequest.Builder createRequest(String url)
            throws Exception {

        ZonedDateTime now = ZonedDateTime.now();

        String clientDate = now.format(
                DateTimeFormatter.ofPattern(
                        "yyyy-MM-dd'T'HH:mm:ssXXX"));

        String securityDate = now.format(
                DateTimeFormatter.ofPattern("yyyyMMddHHmm"));

        String traceId = md5(clientDate + url + SALT);
        String security = md5(securityDate);

        return HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language",
                        "it-IT,it;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Origin", "https://live.deutsche-boerse.com")
                .header("Referer", "https://live.deutsche-boerse.com/")
                .header("User-Agent", USER_AGENT)
                .header("Client-Date", clientDate)
                .header("X-Client-TraceId", traceId)
                .header("X-Security", security)
                .GET();
    }

    public String getToken() throws Exception {
        String url = BASE_URL
                + "/v1/mdstokenservice/token";
        HttpRequest request = createRequest(url).build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException(
                    "Errore API Deutsche Börse: HTTP "
                    + response.statusCode());
        }

        return response.body();
    }
    
    private JsonNode getPriceInformation(String isin, String mic)
            throws Exception {

        String url = BASE_URL
                + "/v1/data/price_information/single"
                + "?isin=" + isin
                + "&mic=" + mic;

        HttpRequest request = createRequest(url).build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException(
                    "Errore API Deutsche Börse: HTTP "
                    + response.statusCode());
        }

        return objectMapper.readTree(response.body());
    }

    private Node getBondQuote(String ticker) {
        String mic = getMic(Market.BONDS);
        try {
            JsonNode result = getPriceInformation(ticker, mic);
            JsonNode last = result.path("lastPrice");
            if (!last.isNumber() || last.asDouble() <= 0) {
                return null;
            }
            double price = last.asDouble();
            // ora dell'ultimo prezzo (fixing di Francoforte, ora locale della borsa)
            OffsetDateTime timestamp = timestamp(result.path("timestampLastPrice").asText(""));
            return new Node(ticker,
                    null,
                    null, // DaycountBasis
                    null, // Compounding
                    null, // CurveNodeType
                    new Data(price, price,
                            timestamp == null ? null : timestamp.toLocalDate(),
                            timestamp == null ? null : timestamp.toLocalTime()));
        } catch (Exception ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            return null;
        }
    }

    /**
     * timestampLastPrice, es. 2026-12-14T17:00:12+01:00; null se manca o non
     * e' leggibile.
     */
    private static OffsetDateTime timestamp(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private String getMic(Market market) {
        switch (market) {
            case BONDS:
                return "XFRA";
            case EQUITIES:
            case CURRENCIES:
            default:
                return null;
        }
    }
}
