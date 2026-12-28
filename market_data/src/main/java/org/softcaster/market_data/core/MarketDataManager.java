package org.softcaster.market_data.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.softcaster.engine.enums.Tenor;
import org.softcaster.market_data.core.enums.Market;

public interface MarketDataManager {

    Node getQuote(String ticker, Market market);

    /**
     * Prezzo di un giorno preciso, per i provider con prezzi storici; gli
     * altri danno l'ultimo prezzo (la data del prezzo e' in Data.priceDate).
     */
    default Node getQuote(String ticker, Market market, LocalDate referenceDate) {
        return getQuote(ticker, market);
    }

    /**
     * Tassi di una curva, alla data piu' recente disponibile.
     *
     * @param curveId chiave della curva per il provider (yield_curve.provider_code,
     *                o il codice della curva)
     * @return 
     */
    List<Node> getRates(String curveId);

    /**
     * Tassi riferiti a una data (es. la data ufficiale). I provider che non
     * gestiscono la data restituiscono quelli di getRates(curveId).
     * @param curveId
     * @param referenceDate
     * @return 
     */
    default List<Node> getRates(String curveId, LocalDate referenceDate) {
        return getRates(curveId);
    }

    /**
     * Il provider ha i fixing di questo indice.
     *
     * @param indexCode codice dell'indice (ref_rate_index.code), es. EURIBOR
     * @param tenor     scadenza dell'indice
     */
    default boolean hasFixings(String indexCode, Tenor tenor) {
        return false;
    }

    /**
     * Ultimi fixing pubblicati di un indice, per giorno, in decimale (0.0317 =
     * 3.17%); vuoto se il provider non li ha.
     */
    default Map<LocalDate, BigDecimal> getFixings(String indexCode, Tenor tenor) {
        return Map.of();
    }

    String getMarketDataServiceId();

    List<Market> getMarkets();
}
