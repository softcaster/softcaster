/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Tmx;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class TmxClient {

    private static final String FUTURE_ENDPOINT
            = "https://www.m-x.ca/en/trading/data/quotes?symbol=CRA*";

    public Node getQuote(String ticker, Market market) throws IOException {

        Document doc = Jsoup.connect(FUTURE_ENDPOINT)
                .userAgent("Mozilla/5.0")
                .timeout(15000)
                .get();

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

        List<MarketQuote> quotes = new ArrayList<>();

        for (Element row : doc.select("tr.parent")) {

            String id = row.attr("id");
            String dataRow = row.attr("data-row");

            if (dataRow.isBlank()) {
                continue;
            }

            MarketQuote quote = mapper.readValue(dataRow, MarketQuote.class);
            quote.setSymbol(id);
            quotes.add(quote);
        }

        return getNode(ticker, quotes);
    }

    private Node getNode(String ticker, List<MarketQuote> quotes) {
        return null;
    }
}
