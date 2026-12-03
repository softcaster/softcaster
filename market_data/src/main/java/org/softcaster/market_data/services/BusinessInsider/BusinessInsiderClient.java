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
import org.softcaster.commons.utils.LoggerMgr;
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
        // la ricerca puo' restituire altre categorie (stocks, funds...) oltre ai bond
        mapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /**
     * Quotazione dalla pagina del titolo, della coppia o dell'indice.
     *
     * @return null se la pagina non si trova o non ha un prezzo valido: chi
     * salva le quotazioni lascia allora quella precedente (un prezzo 0
     * sovrascriverebbe quella buona)
     */
    public Node getQuote(String ticker, Market market) throws IOException, InterruptedException {
        String url = switch (market) {
            case BONDS -> getUrl(ticker);
            case CURRENCIES -> CURRENCIES_SEARCH + getCurrencyPair(ticker);
            case INDEXES -> INDEXES_SEARCH + ticker;
            default -> null;
        };
        if (url == null) {
            return null;
        }
        Double price = getPrice(url);
        if (price == null) {
            LoggerMgr.logError("BusinessInsider: no price for " + ticker + " at " + url);
            return null;
        }
        return new Node(ticker,
                null,
                null, // DaycountBasis
                null, // Compounding
                null, // CurveNodeType
                new Data(price, price));
    }

    /**
     * Pagina del bond dalla ricerca per ISIN: il primo risultato che riporta
     * l'ISIN cercato (keywords o ids), null se non ce ne sono. Il primo
     * risultato della ricerca non basta: potrebbe essere un altro titolo.
     */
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
        if (response.statusCode() != 200) {
            LoggerMgr.logError("BusinessInsider: search of " + ticker + " returned HTTP " + response.statusCode());
            return null;
        }

        BondRoot root = mapper.readValue(response.body(), BondRoot.class);
        if (root == null || root.bonds == null) {
            LoggerMgr.logError("BusinessInsider: " + ticker + " not found");
            return null;
        }
        String isin = ticker.trim().toUpperCase();
        for (Bond bond : root.bonds) {
            if (bond != null && bond.url != null && (contains(bond.keywords, isin) || contains(bond.ids, isin))) {
                return bond.url;
            }
        }
        LoggerMgr.logError("BusinessInsider: no result of the search reports " + ticker);
        return null;
    }

    private static boolean contains(String field, String isin) {
        return field != null && field.toUpperCase().contains(isin);
    }

    /**
     * Prezzo corrente della pagina, null se manca, non e' un numero o non e'
     * positivo.
     */
    private Double getPrice(String url) {
        try {
            // 1. Scarica e analizza la pagina HTML (impostando uno User-Agent per evitare blocchi)
            Document doc = Jsoup.connect(url)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .timeout(10000)
                    .get();

            // 2. Seleziona lo span del prezzo corrente all'interno del div
            Element priceElement = doc.selectFirst("div.price-section__values span.price-section__current-value");

            if (priceElement == null) {
                return null;
            }
            String strPrice = priceElement.text(); // Es. "92.74" o "92.93"
            double price = Double.parseDouble(strPrice.replace(",", ""));
            return Double.isFinite(price) && price > 0. ? price : null;

        } catch (IOException | NumberFormatException e) {
            LoggerMgr.logError("BusinessInsider: " + url + ": " + e.getMessage());
            return null;
        }
    }

    private String getCurrencyPair(String ticker) {
        String bcy = ticker.substring(0, 3);
        String ccy = ticker.substring(3, 6);
        return bcy.toLowerCase() + "-" + ccy.toLowerCase();
    }
}
