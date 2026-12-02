/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.BusinessInsider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;
import static org.softcaster.market_data.core.enums.Market.CURRENCIES;

public class BusinessInsiderClient {

    private static final String MARKETS_INSIDER_SEARCH = "https://markets.businessinsider.com/ajax/markets-insider/search/";
    private static final String CURRENCIES_SEARCH = "https://markets.businessinsider.com/currencies/";
    private static final String INDEXES_SEARCH = "https://markets.businessinsider.com/index/";
    private final ObjectMapper mapper;

    public BusinessInsiderClient() {
        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    }

    public Node getQuote(String ticker, Market market) throws IOException, InterruptedException {
        switch (market) {
            case BONDS -> {
                String url = getUrl(ticker);
                double price = getPrice(url);
                return new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        new Data(price, price));
            }
            case CURRENCIES -> {
                String pairs = getCurrencyPair(ticker);
                double price = getPrice(CURRENCIES_SEARCH + pairs);
                return new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        new Data(price, price));
            }
            case INDEXES -> {
                double price = getPrice(INDEXES_SEARCH + ticker);
                return new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        new Data(price, price));
            }
            default -> {
                return null;
            }
        }
    }

    private String getUrl(String ticker) throws IOException, InterruptedException {

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(MARKETS_INSIDER_SEARCH + ticker))
                .header("User-Agent", "Mozilla/5.0 (compatible; CCT-pricing-bot/1.0)")
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        BondRoot root = mapper.readValue(response.body(), BondRoot.class);
        if (root != null) {
            return root.bonds.get(0).url;
        } else {
            return null;
        }
    }

    private double getPrice(String url) {
        try {
            // 1. Scarica e analizza la pagina HTML (impostando uno User-Agent per evitare blocchi)
            Document doc = Jsoup.connect(url)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .timeout(10000)
                    .get();

            // 2. Seleziona lo span del prezzo corrente all'interno del div
            Element priceElement = doc.selectFirst("div.price-section__values span.price-section__current-value");

            if (priceElement != null) {
                String strPrice = priceElement.text(); // Es. "92.74" o "92.93"
                return Double.parseDouble(strPrice.replace(",", ""));

            } else {
                return 0.;
            }

        } catch (IOException | NumberFormatException e) {
            System.err.println("Errore durante la connessione: " + e.getMessage());
            return 0.;
        }
    }

    private String getCurrencyPair(String ticker) {
        String bcy = ticker.substring(0, 3);
        String ccy = ticker.substring(3, 6);
        return bcy.toLowerCase() + "-" + ccy.toLowerCase();
    }
}
