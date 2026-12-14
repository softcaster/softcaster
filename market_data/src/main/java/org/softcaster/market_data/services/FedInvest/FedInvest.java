package org.softcaster.market_data.services.FedInvest;

import java.time.LocalDate;
import java.util.List;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

/**
 * Titoli del Tesoro USA: prezzo di chiusura FedInvest (End of Day)
 * dell'ultimo giorno disponibile. Codice della quotazione: ISIN o CUSIP.
 */
public class FedInvest implements MarketDataManager {

    private final FedInvestClient client = new FedInvestClient();

    /**
     * Chiusura dell'ultimo giorno che ce l'ha.
     */
    @Override
    public Node getQuote(String ticker, Market market) {
        return getQuote(ticker, market, null);
    }

    /**
     * Chiusura del giorno indicato (es. data ufficiale), mai di un altro
     * giorno: null finche' FedInvest non l'ha pubblicata (il giorno lavorativo
     * dopo). referenceDate null = ultimo giorno con la chiusura.
     */
    @Override
    public Node getQuote(String ticker, Market market, LocalDate referenceDate) {
        if (market != Market.BONDS || ticker == null || ticker.isBlank()) {
            return null;
        }
        Data data = client.getQuote(ticker, referenceDate);
        return data == null ? null : new Node(ticker, null, null, null, null, data);
    }

    @Override
    public List<Node> getRates(String curveId) {
        return null;
    }

    @Override
    public String getMarketDataServiceId() {
        return "FedInvest";
    }

    @Override
    public List<Market> getMarkets() {
        return List.of(Market.BONDS);
    }
}
