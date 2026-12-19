/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Twelvedata;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class Twelvedata implements MarketDataManager {

    private TwelvedataApiClient client = null;

    public Twelvedata() {
        client = new TwelvedataApiClient();
    }

    @Override
    public Node getQuote(String ticker, Market market) {
        return getQuote(ticker, market, null);
    }

    /**
     * Cambio del giorno indicato (es. data ufficiale) all'ora del settlement
     * CME, coerente con future e volatilita' CME; mai di un altro giorno.
     * referenceDate null = cambio corrente.
     */
    @Override
    public Node getQuote(String ticker, Market market, LocalDate referenceDate) {
        if (market != Market.CURRENCIES || ticker == null || ticker.length() != 6) {
            return null;
        }
        String symbol = ticker.substring(0, 3) + "/" + ticker.substring(3);
        return referenceDate == null ? client.getRate(symbol) : client.getRate(symbol, referenceDate);
    }

    @Override
    public List<Node> getRates(String curveId) {
        return null;
    }

    @Override
    public String getMarketDataServiceId() {
        return "Twelvedata";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.CURRENCIES);
        return markets;
    }

}
