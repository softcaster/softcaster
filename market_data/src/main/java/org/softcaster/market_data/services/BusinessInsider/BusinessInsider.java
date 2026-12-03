/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.BusinessInsider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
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
        // nessuna eccezione verso chi scarica: un titolo che fallisce non deve
        // fermare lo scarico degli altri (MarketDataProviderService.getSpotPrices)
        try {
            return client.getQuote(ticker, market);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            LoggerMgr.logError("BusinessInsider " + ticker + ": interrupted");
            return null;
        } catch (IOException | RuntimeException ex) {
            LoggerMgr.logError("BusinessInsider " + ticker + ": " + ex);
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
