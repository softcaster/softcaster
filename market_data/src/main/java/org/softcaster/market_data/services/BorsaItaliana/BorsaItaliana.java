/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.BorsaItaliana;

import java.util.ArrayList;
import java.util.List;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

/**
 *
 * @author ep
 */
public class BorsaItaliana implements MarketDataManager {

    private BorsaItalianaApiClient client = null;
    private BorsaItalianaSettlApiClient settlClient = null;

    public BorsaItaliana() {
        client = new BorsaItalianaApiClient();
        settlClient = new BorsaItalianaSettlApiClient();
    }

    @Override
    public Node getQuote(String ticker, Market market) {
        return settlClient.getQuote(ticker, market);
    }

    @Override
    public List<Node> getRates(String curveId) {
        return null;
    }

    @Override
    public String getMarketDataServiceId() {
        return "BorsaItaliana";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.BONDS);
        markets.add(Market.FUTURES);
        // covered warrant sul SeDeX (mercato SEDX), per ISIN
        markets.add(Market.OPTIONS);
        return markets;
    }
}
