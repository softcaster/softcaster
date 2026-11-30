/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.JPX;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.ParseException;
import java.time.Duration;
import org.softcaster.commons.utils.Converter;
import org.softcaster.market_data.core.enums.Market;
import static org.softcaster.market_data.core.enums.Market.FUTURES;

public class JPXClient {

    private static final String FUTURE_ENDPOINT
            = "https://port.jpx.co.jp/jpxhp/jcgi/wrap/qjsonp.aspx?F=ctl/future&DISPTYPE=day_through";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static Root execute(String url) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "Mozilla/5.0 (compatible; CCT-pricing-bot/1.0)")
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " fetching " + url);
        }
        return MAPPER.readValue(response.body(), Root.class);
    }

    public double getQuote(String ticker, Market market) throws IOException, InterruptedException, ParseException {
        double quote = 0;
        switch (market) {
            case FUTURES ->
                quote = getFutureQuote(ticker);
            case OPTIONS ->
                quote = getOptionQuote(ticker);
            default -> {
            }
        }
        return quote;
    }

    private double getFutureQuote(String ticker) throws IOException, InterruptedException, ParseException {
        Root root = execute(FUTURE_ENDPOINT);
        if (root != null) {
            for (Datum datum : root.section1.data) {
                if (datum != null && ticker.equals(datum.qcode)) {
                    if (datum.future != null && !datum.future.isEmpty()) {
                        Future future = datum.future.get(0);
                        if (future != null && future.sT != null) {
                            String quoteStr = future.sT.replace(",", "");
                            return Converter.toDouble(quoteStr, false);
                        }
                    }
                }
            }
        }
        return 0.;
    }

    private double getOptionQuote(String ticker) {
        return 0.;
    }
}
