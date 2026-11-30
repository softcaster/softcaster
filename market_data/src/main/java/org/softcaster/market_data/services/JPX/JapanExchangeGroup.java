/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.JPX;

import java.io.IOException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class JapanExchangeGroup implements MarketDataManager {

    JPXClient client;
    
    public JapanExchangeGroup() {
        client = new JPXClient();
    }
    
    @Override
    public Node getQuote(String ticker, Market market) {
        if(market == Market.FUTURES) {
            try {
                double quote = client.getQuote(ticker, market);
                return new Node(ticker,
                    null,
                    null, // DaycountBasis
                    null, // Compounding
                    null, // CurveNodeType
                    new Data(quote, quote));
            } catch (IOException | InterruptedException | ParseException ex) {
                Logger.getLogger(JapanExchangeGroup.class.getName()).log(Level.SEVERE, null, ex);
                return null;
            }
        } else {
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
