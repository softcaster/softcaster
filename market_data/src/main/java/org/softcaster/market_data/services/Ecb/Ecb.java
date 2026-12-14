/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Ecb;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.softcaster.commons.utils.Converter;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

public class Ecb implements MarketDataManager {

    private EcbYieldClient client = null;
    private final List<Node> rates = new ArrayList<>();

    public Ecb() {
        client = new EcbYieldClient();
    }

    @Override
    public Node getQuote(String ticker, Market market) {
        return null;
    }

    @Override
    public List<Node> getRates(String curveId) {
        return getRates(curveId, null);
    }

    /**
     * Curva BCE del giorno indicato (null = ultimo giorno disponibile); ogni
     * nodo ha la data della rilevazione.
     */
    @Override
    public List<Node> getRates(String curveId, java.time.LocalDate referenceDate) {
        rates.clear();
        String rawJson = client.fetchFullCurve(referenceDate);
        if (rawJson == null || rawJson.isBlank()) {
            LoggerMgr.logError("Ecb: no yield curve" + (referenceDate == null ? "" : " for " + referenceDate));
            return rates;
        }
        EcbCurveParser parser = new EcbCurveParser();
        Map<String, EcbCurveParser.EcbPoint> data = parser.parseAndFilterCurve(rawJson);

        data.forEach((maturity, point) -> {
            Node node = getNode(maturity, point.rate(), point.date());
            if (node != null) {
                rates.add(node);
            }
        });

        return rates;
    }

    private Node getNode(String maturity, double rate, java.time.LocalDate date) {
        try {
            long step = Converter.toInt(maturity.split("-")[0]);
            String type = maturity.split("-")[1].split(" ")[0];
            OffsetType offsetType = OffsetType.NONE;
            switch (type) {
                case "year" ->
                    offsetType = OffsetType.YEARS;
                case "month" ->
                    offsetType = OffsetType.MONTHS;
                default -> {
                }
            }
            Offset offset = new Offset(step, offsetType);
            Data data = new Data(rate / 100., rate / 100., date, null);
            return new Node(maturity, offset, DaycountBasis.ACT_365, Compounding.CONTINUOUS, CurveNodeType.ZERO_RATES, data);
        } catch (ParseException ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            return null;
        }
    }

    @Override
    public String getMarketDataServiceId() {
        return "Ecb";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.RATES);
        return markets;
    }

}
