/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.BusinessInsider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class BusinessInsider  implements MarketDataManager {

    private BusinessInsiderClient client;
    
    public BusinessInsider() {
        client = new BusinessInsiderClient();
    }
    
    @Override
    public Node getQuote(String ticker, Market market) {
        try {
            return client.getQuote(ticker,market);
        } catch (IOException | InterruptedException ex) {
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
        return "BusinessInsider";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.BONDS);
        markets.add(Market.CURRENCIES);
        markets.add(Market.INDEXES);
        return markets;
    }
    
}
