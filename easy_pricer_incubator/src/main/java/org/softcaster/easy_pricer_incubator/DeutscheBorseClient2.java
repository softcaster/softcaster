/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_incubator;


import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class DeutscheBorseClient2 {

    private static final String BASE_URL =
            "https://api.live.deutsche-boerse.com";

    private static final String SALT =
            "af5a8d16eb5dc49f8a72b26fd9185475c7a";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/159.0.0.0 Safari/537.36";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public DeutscheBorseClient2() {
        this.httpClient = HttpClient.newHttpClient();
        this.objectMapper = new ObjectMapper();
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

    public JsonNode getPriceInformation(String isin, String mic)
            throws Exception {

        String url = BASE_URL
                + "/v1/data/price_information/single"
                + "?isin=" + isin
                + "&mic=" + mic;

        HttpRequest request = createRequest(url).build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString());

        System.out.println("HTTP Status: " + response.statusCode());
        System.out.println("Response body:");
        System.out.println(response.body());

        if (response.statusCode() != 200) {
            throw new RuntimeException(
                    "Errore API Deutsche Börse: HTTP "
                    + response.statusCode());
        }

        return objectMapper.readTree(response.body());
    }

    public static void main(String[] args) {

        try {
            DeutscheBorseClient2 client = new DeutscheBorseClient2();

            String isin = "IT0001444378";
            String mic = "XFRA";

            JsonNode result =
                    client.getPriceInformation(isin, mic);

            System.out.println("\n--- DATI PREZZO ---");

            System.out.println("ISIN: "
                    + result.path("isin").asText());

            System.out.println("MIC: "
                    + result.path("mic").asText());

            System.out.println("Last Price: "
                    + result.path("lastPrice").asText());

            System.out.println("Currency: "
                    + result.path("currency")
                            .path("originalValue").asText());

            System.out.println("Timestamp: "
                    + result.path("timestampLastPrice").asText());

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
