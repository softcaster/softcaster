/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 */
package org.softcaster.easy_pricer_incubator;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

/**
 *
 * @author ep
 */
public class Easy_pricer_incubator {

    private static final String SALT
            = "w4icATTGtnjAZMbkL3kJwxMfEAKDa3MN";

    private static String md5(String value) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] digest = md.digest(
                value.getBytes(StandardCharsets.UTF_8)
        );
        return HexFormat.of().formatHex(digest);
    }

    public static void main(String[] args) throws Exception {

        String url
                = "https://api.live.deutsche-boerse.com/v1/global_search/limitedsearch/en"
                + "?searchTerms=IT0001444378";

        Instant now = Instant.now();

        String clientDate = DateTimeFormatter
                .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                .withZone(ZoneOffset.UTC)
                .format(now);

        String traceId = md5(
                clientDate + url + SALT
        );

        String security = md5(
                LocalDateTime.now().format(
                        DateTimeFormatter.ofPattern("yyyyMMddHHmm")
                )
        );

        HttpClient client = HttpClient.newHttpClient();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "it-IT,it;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Origin", "https://live.deutsche-boerse.com")
                .header("Referer", "https://live.deutsche-boerse.com/")
                .header("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/159.0.0.0 Safari/537.36")
                .header("Client-Date", clientDate)
                .header("X-Client-TraceId", traceId)
                .header("X-Security", security)
                .GET()
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        System.out.println("HTTP: " + response.statusCode());
        System.out.println(response.body());
    }
}
