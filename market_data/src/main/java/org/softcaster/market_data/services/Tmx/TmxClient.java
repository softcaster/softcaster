/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Tmx;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;
import static org.softcaster.market_data.core.enums.Market.FUTURES;

public class TmxClient {

    private static final String ENDPOINT
            = "https://www.m-x.ca/en/trading/data/quotes?symbol=";

    public Node getQuote(String ticker, Market market) throws IOException {
        return switch (market) {
            case FUTURES ->
                getFutureQuote(ticker);
            case OPTIONS ->
                getOptionQuote(ticker);
            default ->
                null;
        };
    }

    public Node getFutureQuote(String ticker) throws IOException {

        String[] parsedSymbol = ticker.split("@");

        Document doc = Jsoup.connect(ENDPOINT + parsedSymbol[0])
                .userAgent("Mozilla/5.0")
                .timeout(15000)
                .get();

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

        List<FutureMarketQuote> quotes = new ArrayList<>();
        for (Element row : doc.select("tr.parent")) {
            String id = row.attr("id");
            String dataRow = row.attr("data-row");
            if (dataRow.isBlank()) {
                continue;
            }

            FutureMarketQuote quote = mapper.readValue(dataRow, FutureMarketQuote.class);
            quote.setSymbol(id);
            quotes.add(quote);
        }

        return getFutureNode(parsedSymbol[1], quotes);
    }

    private Node getFutureNode(String ticker, List<FutureMarketQuote> quotes) {
        for (FutureMarketQuote quote : quotes) {
            if (quote.getSymbol().equals(ticker)) {
                return new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        new Data(quote.getBidPrice().doubleValue(), quote.getAskPrice().doubleValue()));
            }
        }
        return null;
    }

    private Node getOptionNode(String ticker, String type, List<OptionMarketQuote> quotes) {
        for (OptionMarketQuote quote : quotes) {
            if (quote.call.symbol.equals(ticker)) {
                if (type.equals("C")) {
                    return new Node(ticker,
                            null,
                            null, // DaycountBasis
                            null, // Compounding
                            null, // CurveNodeType
                            new Data(quote.call.bid_price, quote.call.ask_price));
                } else if (type.equals("P")) {
                    return new Node(ticker,
                            null,
                            null, // DaycountBasis
                            null, // Compounding
                            null, // CurveNodeType
                            new Data(quote.put.bid_price, quote.put.ask_price));
                } else {
                    return null;
                }
            }
        }
        return null;
    }

    private Node getOptionQuote(String ticker) throws JsonProcessingException, IOException {
        String[] parsedSymbol = ticker.split("@");

        Document doc = Jsoup.connect(ENDPOINT + parsedSymbol[0])
                .userAgent("Mozilla/5.0")
                .timeout(15000)
                .get();

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

        List<OptionMarketQuote> quotes = new ArrayList<>();
        for (Element row : doc.select("tr.parent")) {
            String id = row.attr("id");
            String dataRow = row.attr("data-row");
            if (dataRow.isBlank()) {
                continue;
            }

            OptionMarketQuote quote = mapper.readValue(dataRow, OptionMarketQuote.class);
            quote.call.symbol = id;
            quotes.add(quote);
        }

        return getOptionNode(parsedSymbol[1], parsedSymbol[2], quotes);
    }
}
