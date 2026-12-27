/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Tmx;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class Tmx implements MarketDataManager {

    TmxClient client;

    public Tmx() {
        client = new TmxClient();
    }

    @Override
    public Node getQuote(String ticker, Market market) {
        try {
            return client.getQuote(ticker, market);
        } catch (IOException ex) {
            return null;
        }
    }

    @Override
    public Node getQuote(String ticker, Market market, LocalDate referenceDate) {
        try {
            return client.getQuote(ticker, market, referenceDate);
        } catch (IOException ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            return null;
        }
    }

    @Override
    public List<Node> getRates(String curveId) {
        return null;
    }

    @Override
    public String getMarketDataServiceId() {
        return "JapanExchangeGroup";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.FUTURES);
        markets.add(Market.OPTIONS);
        return markets;
    }
}
