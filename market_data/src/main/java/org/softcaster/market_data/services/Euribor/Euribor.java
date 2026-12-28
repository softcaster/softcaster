/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Euribor;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.engine.enums.Tenor;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.MarketDataProviderException;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

/**
 *
 * @author softc
 */
public class Euribor implements MarketDataManager {

    // codice dell'indice in ref_rate_index
    private static final String INDEX_CODE = "EURIBOR";

    private EuriborScraper scraper = null;

    public Euribor() {
        scraper = new EuriborScraper();
    }

    @Override
    public Node getQuote(String ticker, Market market) {
        return null;
    }

    @Override
    public List<Node> getRates(String curveId) {
        return null;
    }

    @Override
    public List<Node> getRates(String curveId, LocalDate referenceDate) {
        try {
            return scraper.getRates(referenceDate);
        } catch (IOException | RuntimeException ex) {
            // pagina non raggiungibile o cambiata: le altre curve si aggiornano lo stesso
            LoggerMgr.logError(ex.getLocalizedMessage());
            return null;
        }
    }

    @Override
    public boolean hasFixings(String indexCode, Tenor tenor) {
        return INDEX_CODE.equals(indexCode) && EuriborScraper.getRequest(tenor) != null;
    }

    @Override
    public Map<LocalDate, BigDecimal> getFixings(String indexCode, Tenor tenor) {
        if (!hasFixings(indexCode, tenor)) {
            return Map.of();
        }
        try {
            return scraper.getFixings(tenor);
        } catch (IOException ex) {
            throw new MarketDataProviderException("Euribor site not available: " + ex.getLocalizedMessage());
        }
    }

    @Override
    public String getMarketDataServiceId() {
        return "Euribor";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.RATES);
        return markets;
    }
}
