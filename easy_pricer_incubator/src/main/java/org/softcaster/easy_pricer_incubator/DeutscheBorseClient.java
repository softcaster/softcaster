/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_incubator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

import java.util.HexFormat;

public class DeutscheBorseClient {

    private static final String BASE_URL
            = "https://api.live.deutsche-boerse.com";

    private static final String SALT
            = "af5a8d16eb5dc49f8a72b26fd9185475c7a";

    private static final DateTimeFormatter CLIENT_DATE_FORMAT
            = DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd'T'HH:mm:ssXXX"
            );

    private static final DateTimeFormatter SECURITY_DATE_FORMAT
            = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private final HttpClient httpClient;

    public DeutscheBorseClient() {

        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Calcola l'hash MD5, equivalente alla funzione hashStr del frontend,
     * secondo la verifica effettuata.
     */
    private String hashStr(String value) throws Exception {

        MessageDigest md = MessageDigest.getInstance("MD5");

        byte[] digest = md.digest(
                value.getBytes(StandardCharsets.UTF_8)
        );

        return HexFormat.of().formatHex(digest);
    }

    /**
     * Genera gli header dinamici utilizzati da Deutsche Börse.
     */
    private void addSecurityHeaders(
            HttpRequest.Builder request,
            String url
    ) throws Exception {

        // Un unico riferimento temporale per tutti gli header
        ZonedDateTime now = ZonedDateTime.now();

        // Client-Date
        String clientDate
                = CLIENT_DATE_FORMAT.format(now);

        // X-Client-TraceId
        String traceInput
                = clientDate + url + SALT;

        String traceId = hashStr(traceInput);

        // X-Security
        String securityInput
                = SECURITY_DATE_FORMAT.format(now);

        String security = hashStr(securityInput);

        request.header("Client-Date", clientDate);
        request.header("X-Client-TraceId", traceId);
        request.header("X-Security", security);
    }

    /**
     * Ricerca uno strumento tramite ISIN.
     */
    public String searchByIsin(String isin) throws Exception {

        String url = BASE_URL
                + "/v1/global_search/limitedsearch/en"
                + "?searchTerms=" + isin;

        HttpRequest.Builder requestBuilder
                = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .GET();

        // Header standard
        requestBuilder
                .header("Accept",
                        "application/json, text/plain, */*")
                .header("Accept-Language",
                        "it-IT,it;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Origin",
                        "https://live.deutsche-boerse.com")
                .header("Referer",
                        "https://live.deutsche-boerse.com/")
                .header("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/159.0.0.0 Safari/537.36");

        // Header dinamici
        addSecurityHeaders(requestBuilder, url);

        HttpRequest request = requestBuilder.build();

        // Invio richiesta
        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        System.out.println("HTTP Status: "
                + response.statusCode());

        System.out.println("Response headers:");

        response.headers().map().forEach((key, value)
                -> System.out.println(key + ": " + value)
        );

        System.out.println("\nResponse body:");

        return response.body();
    }

    public static void main(String[] args) {

        try {

            DeutscheBorseClient client
                    = new DeutscheBorseClient();

            String response
                    = client.searchByIsin("US91282CEN74");

            System.out.println(response);

            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(response);

            String slug = root
                    .path(0)
                    .path(0)
                    .path("slug")
                    .asText();

            System.out.println("Slug: " + slug);
        } catch (Exception e) {

            e.printStackTrace();
        }
    }
}
