/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Eurext;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;
import org.softcaster.market_data.core.MarketDataManager;
import static org.softcaster.market_data.core.enums.Market.FUTURES;

public class Eurex implements MarketDataManager {

    // tre anni di scadenze trimestrali: oltre non ci sono quasi posizioni aperte
    private static final int RATE_FUTURES = 12;

    private EurexApiClient client = null;

    public Eurex() {
        client = new EurexApiClient(/*"OESX"*/);
    }

    @Override
    public Node getQuote(String ticker, Market market) {

        // ticker = PRODOTTO@ISIN, es. OESX@DE000F0N5VS5
        String[] parsedSymbol = ticker.split("@");
        if (parsedSymbol.length != 2) {
            return null;
        }
        if (client != null) {
            client.setProduct(parsedSymbol[0]);
            return switch (market) {
                case FUTURES -> client.getFutureQuote(parsedSymbol[1]);
                case OPTIONS -> client.getOptionQuote(parsedSymbol[1]);
                default -> null;
            };
        } else {
            return null;
        }
    }

    @Override
    public List<Node> getRates(String curveId) {
        return getRates(curveId, null);
    }

    /**
     * Tassi dai future a tre mesi (FEU3, Euribor 3M): le prime scadenze
     * trimestrali non ancora scadute, con l'ultimo settlement. Offset = giorni
     * dalla data dei prezzi all'inizio del periodo (terzo mercoledi' del mese
     * di scadenza), tasso = 100 - prezzo, in decimale.
     *
     * @param curveId       prodotto Eurex (yield_curve.provider_code), es. FEU3
     * @param referenceDate null = data del settlement
     * @return null se manca qualche prezzo: la curva non si costruisce a meta'
     */
    @Override
    public List<Node> getRates(String curveId, LocalDate referenceDate) {
        try {
            return rateNodes(curveId, EurexApiClient.findFutures(curveId), referenceDate);
        } catch (Exception ex) {
            LoggerMgr.logError("Eurex " + curveId + ": " + ex.getLocalizedMessage());
            return null;
        }
    }

    static List<Node> rateNodes(String product, List<FutureContract> contracts, LocalDate referenceDate) {
        List<Node> nodes = new ArrayList<>();
        for (FutureContract c : contracts) {
            LocalDate expiration = LocalDate.parse(c.expirationDate().substring(0, 10));
            LocalDate settlement = EurexApiClient.settlementDate(c.settlementDate());
            LocalDate from = referenceDate != null ? referenceDate : settlement;
            // solo mar, giu, set, dic; le scadenze passate possono restare in elenco
            if (expiration.getMonthValue() % 3 != 0 || (from != null && expiration.isBefore(from))) {
                continue;
            }
            if (settlement == null || c.settlementPrice() == null) {
                throw new IllegalStateException("no settlement price for " + c.contract());
            }
            LocalDate start = expiration.with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.WEDNESDAY));
            double rate = Math.round((100. - c.settlementPrice()) * 1e6) / 1e8;
            nodes.add(new Node(product + " " + start.toString().substring(0, 7),
                    new Offset(ChronoUnit.DAYS.between(settlement, start), OffsetType.DAYS),
                    DaycountBasis.ACT_360, Compounding.SIMPLE, CurveNodeType.FUTURE,
                    new Data(rate, rate, settlement, null)));
            if (nodes.size() == RATE_FUTURES) {
                return nodes;
            }
        }
        throw new IllegalStateException("only " + nodes.size() + " quarterly futures of " + RATE_FUTURES);
    }

    @Override
    public String getMarketDataServiceId() {
        return "Eurex";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.FUTURES);
        markets.add(Market.OPTIONS);
        markets.add(Market.RATES);
        return markets;
    }
}
