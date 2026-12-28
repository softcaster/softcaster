/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.softcaster.engine.curve.MarketQuote;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.enums.OffsetType;
import org.softcaster.market_data.core.enums.Market;
import org.springframework.beans.factory.annotation.Autowired;

public class MarketDataProviderService {

    @Autowired
    MarketDataManagerFactory factory;

    public Map<String, Node> getSpotPrices(List<TokenItem> tokens, Market market) {
        return getSpotPrices(tokens, market, null);
    }

    /**
     * Prezzi dai provider.
     *
     * @param tokens titoli e provider
     * @param market mercato
     * @param referenceDate giorno dei prezzi (es. data ufficiale) per i provider
     * che danno prezzi storici (FedInvest, Twelvedata); null = gli ultimi disponibili
     * @return nodi per simbolo
     */
    public Map<String, Node> getSpotPrices(List<TokenItem> tokens, Market market, java.time.LocalDate referenceDate) {
        MarketDataManager mdm = null;
        Node node = null;
        Map<String, Node> nodes = new HashMap<>();
        // una sola richiesta per simbolo: USDJPY e l'inversa JPYUSD chiedono la stessa coppia
        for (TokenItem token : new java.util.LinkedHashSet<>(tokens)) {
            mdm = factory.getInstance(token.provider());
            if (mdm != null) {
                // un titolo che fallisce resta senza quotazione, gli altri si scaricano
                try {
                    node = referenceDate == null ? mdm.getQuote(token.symbol(), market)
                            : mdm.getQuote(token.symbol(), market, referenceDate);
                } catch (RuntimeException ex) {
                    org.softcaster.commons.utils.LoggerMgr.logError(token.provider() + " " + token.symbol() + ": " + ex);
                    node = null;
                }
                if (node != null) {
                    nodes.put(token.symbol(), node);
                }
            }
        }
        return nodes;
    }

    public List<MarketQuote> getNewInput(String provider, String curveId) {
        return getNewInput(provider, curveId, null);
    }

    /**
     * Nodi della curva dal provider.
     *
     * @param provider
     * @param curveId       chiave della curva per il provider (provider_code o codice)
     * @param referenceDate data dei tassi (es. data ufficiale); null = la piu' recente
     * @return 
     */
    public List<MarketQuote> getNewInput(String provider, String curveId, java.time.LocalDate referenceDate) {
        RatesInput input = getRatesInput(provider, curveId, referenceDate);
        return input == null ? null : input.quotes();
    }

    /**
     * Nodi di una curva con il giorno a cui si riferiscono.
     *
     * @param priceDate giorno dei tassi, null se il provider non lo indica per
     * tutti i nodi
     */
    public record RatesInput(List<MarketQuote> quotes, java.time.LocalDate priceDate) {
    }

    /**
     * Come getNewInput, con il giorno dei tassi; null se non ci sono tassi.
     */
    public RatesInput getRatesInput(String provider, String curveId, java.time.LocalDate referenceDate) {

        if (provider == null || provider.isBlank()) {
            return null;
        }

        MarketDataManager mdm = factory.getInstance(provider);
        List<Market> markets = mdm.getMarkets();
        boolean hasMarket = false;
        for (Market market : markets) {
            if (market == Market.RATES) {
                hasMarket = true;
                break;
            }
        }
        if (!hasMarket) {
            return null;
        }

        List<MarketQuote> newInput = null;
        List<Node> nodes = referenceDate == null ? mdm.getRates(curveId) : mdm.getRates(curveId, referenceDate);
        if (nodes != null && !nodes.isEmpty() && referenceDate != null) {
            String wrong = wrongDates(nodes, referenceDate);
            if (wrong != null) {
                org.softcaster.commons.utils.LoggerMgr.logError(provider + " " + curveId + " not loaded, rates not of "
                        + referenceDate + ": " + wrong);
                return null;
            }
        }
        if (nodes != null && !nodes.isEmpty()) {
            newInput = new ArrayList<>();
            MarketQuote marketQuote;
            for (Node n : nodes) {
                marketQuote = getMarketQuote(n);
                if (marketQuote != null) {
                    newInput.add(marketQuote);
                }
            }
        }
        return newInput == null ? null : new RatesInput(newInput, priceDate(nodes));
    }

    /**
     * Giorno comune dei tassi: gli overnight (1 giorno) possono avere il fixing
     * di un giorno prima e non contano; null se un altro nodo non ha data o le
     * date sono diverse.
     */
    static java.time.LocalDate priceDate(List<Node> nodes) {
        java.util.Set<java.time.LocalDate> dates = new java.util.HashSet<>();
        for (Node n : nodes) {
            if (!isOvernight(n)) {
                dates.add(n.data() == null ? null : n.data().priceDate());
            }
        }
        return dates.size() == 1 ? dates.iterator().next() : null;
    }

    private static boolean isOvernight(Node n) {
        return n.offset() != null && n.offset().step() == 1
                && n.offset().offsetType() == org.softcaster.engine.enums.OffsetType.DAYS;
    }

    /**
     * Provider con i fixing di un indice (ref_rate_index), null se nessuno.
     */
    public String getFixingProvider(String indexCode, org.softcaster.engine.enums.Tenor tenor) {
        for (String provider : factory.gerProviders()) {
            if (factory.getInstance(provider).hasFixings(indexCode, tenor)) {
                return provider;
            }
        }
        return null;
    }

    /**
     * Ultimi fixing di un indice dal suo provider, per giorno, in decimale;
     * vuoto se nessun provider ha l'indice.
     */
    public Map<java.time.LocalDate, java.math.BigDecimal> getFixings(String indexCode, org.softcaster.engine.enums.Tenor tenor) {
        String provider = getFixingProvider(indexCode, tenor);
        return provider == null ? Map.of() : factory.getInstance(provider).getFixings(indexCode, tenor);
    }

    public List<String> getProviders() {
        return factory.gerProviders();
    }

    public List<String> getProviders(Market market) {
        List<String> providers = new ArrayList<>();
        for (String provider : factory.gerProviders()) {
            MarketDataManager mdm = factory.getInstance(provider);
            if (mdm != null) {
                List<Market> markets = mdm.getMarkets();
                for (Market m : markets) {
                    if (m == market) {
                        providers.add(provider);
                        break;
                    }
                }
            }
        }
        return providers;
    }

    // fixing overnight (SOFR, €STR): quello di D si pubblica il giorno lavorativo dopo, la curva di D usa
    // l'ultimo noto; ammesso fino a OVERNIGHT_MAX_DAYS giorni prima (fine settimana e festivi)
    private static final int OVERNIGHT_MAX_DAYS = 5;

    /**
     * Nodi con una data diversa da referenceDate (descrizione per il log),
     * null se tutti coerenti. I nodi senza data (provider che non la danno)
     * non si controllano; un overnight (1 giorno) puo' essere dei giorni
     * prima, mai dopo.
     */
    static String wrongDates(List<Node> nodes, java.time.LocalDate referenceDate) {
        List<String> wrong = new ArrayList<>();
        for (Node n : nodes) {
            java.time.LocalDate d = n.data() == null ? null : n.data().priceDate();
            if (d == null || d.equals(referenceDate)) {
                continue;
            }
            if (isOvernight(n) && d.isBefore(referenceDate) && !d.isBefore(referenceDate.minusDays(OVERNIGHT_MAX_DAYS))) {
                continue;
            }
            wrong.add(n.symbol() + " " + d);
        }
        return wrong.isEmpty() ? null : String.join(", ", wrong);
    }

    private MarketQuote getMarketQuote(Node node) {
        MarketQuote marketQuote = null;
        OffsetType offsetType = OffsetType.fromCode(node.offset().offsetType().getCode());
        long step = node.offset().step();
        marketQuote = new MarketQuote(node.symbol(),
                new Offset(step, offsetType),
                node.data().bid(),
                node.daycount(),
                node.compounding(),
                node.nodeType());
        return marketQuote;
    }

}
