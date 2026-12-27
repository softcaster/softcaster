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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;
import static org.softcaster.market_data.core.enums.Market.FUTURES;
import static org.softcaster.market_data.core.enums.Market.OPTIONS;

public class TmxClient {

    private static final String ENDPOINT
            = "https://www.m-x.ca/en/trading/data/quotes?symbol=";
    // http://m-x.ca/en/trading/data/historical?symbol=CGB&from=2026-12-22&to=2026-12-22#CGBH27-20261222
    private static final String OFFICIAL_ENDPOINT
            = "https://www.m-x.ca/en/trading/data/historical?symbol=%s&from=%s&to=%s#%s";

    public Node getQuote(String ticker, Market market, LocalDate referenceDate) throws IOException {
        return switch (market) {
            case FUTURES ->
                getOfficialFutureQuote(ticker, referenceDate);
            default ->
                null;
        };
    }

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

    private Node getGenericFutureQuote(String symbol, String url, LocalDate referenceDate) throws IOException {

        Document doc = Jsoup.connect(url)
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

        return getFutureNode(symbol, quotes, referenceDate);
    }

    private Node getOfficialFutureQuote(String ticker, LocalDate referenceDate) throws IOException {
        String[] parsedSymbol = ticker.split("@");

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        String formattedDate1 = referenceDate.format(formatter);

        formatter = DateTimeFormatter.ofPattern("yyyyMMdd");
        String formattedDate2 = referenceDate.format(formatter);
        String monthCode = parsedSymbol[1] + "-" + formattedDate2;

        String url = String.format(OFFICIAL_ENDPOINT, parsedSymbol[0], formattedDate1, formattedDate1, monthCode);

        return getGenericFutureQuote(monthCode, url, referenceDate);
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

        return getFutureNode(parsedSymbol[1], quotes, null);
    }

    private Node getFutureNode(String ticker, List<FutureMarketQuote> quotes, LocalDate referenceDate) {
        for (FutureMarketQuote quote : quotes) {
            if (quote.getSymbol().equals(ticker)) {
                Data data = null;
                if (referenceDate != null) {
                    data = new Data(quote.getSettlementPrice().doubleValue(),
                            quote.getSettlementPrice().doubleValue(), referenceDate, null);
                } else {
                    data = new Data(quote.getBidPrice().doubleValue(), quote.getAskPrice().doubleValue());
                }
                return new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        data);
            }
        }
        return null;
    }

    private Node getOptionNode(String ticker, String type, List<OptionMarketQuote> quotes) {
        for (OptionMarketQuote quote : quotes) {
            if (quote.call.symbol.equals(ticker)) {
                return switch (type) {
                    case "C" ->
                        new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        new Data(quote.call.bid_price, quote.call.ask_price));
                    case "P" ->
                        new Node(ticker,
                        null,
                        null, // DaycountBasis
                        null, // Compounding
                        null, // CurveNodeType
                        new Data(quote.put.bid_price, quote.put.ask_price));
                    default ->
                        null;
                };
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
