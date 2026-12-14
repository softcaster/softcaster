/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.DeutscheBorse;

import java.util.ArrayList;
import java.util.List;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class DeutscheBorse implements MarketDataManager {

    private DeutscheBorseClient client = null;
    
    public DeutscheBorse() {
        client = new DeutscheBorseClient();
    }
    
    @Override
    public Node getQuote(String ticker, Market market) {
        return client.getQuote(ticker, market);
    }

    @Override
    public List<Node> getRates(String curveId) {
        return null;
    }

    @Override
    public String getMarketDataServiceId() {
        return "DeutscheBorse";
    }

    @Override
    public List<Market> getMarkets() {
        // solo obbligazioni (Borsa di Francoforte, XFRA): azioni e cambi non ancora implementati
        List<Market> markets = new ArrayList<>();
        markets.add(Market.BONDS);
        return markets;
    }

}
