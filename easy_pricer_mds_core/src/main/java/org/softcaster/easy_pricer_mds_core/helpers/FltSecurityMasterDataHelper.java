/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core.helpers;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import org.softcaster.core.data.Currency;
import org.softcaster.core.data.CurrencyDAO;
import org.softcaster.core.data.FltSecurityMasterData;
import org.softcaster.core.data.MarketQuote;
import org.softcaster.core.data.MarketQuoteDAO;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.core.data.RefRateIndexDAO;
import org.softcaster.core.data.YieldCurveEntityDAO;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.Utils;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.curve.FloatingCouponProjector;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.enums.CouponProjectionMethod;
import static org.softcaster.engine.enums.CouponProjectionMethod.CURRENT_INDEX;
import static org.softcaster.engine.enums.CouponProjectionMethod.FORWARD_CURVE;
import static org.softcaster.engine.enums.CouponProjectionMethod.LAST_COUPON;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service("fltSecurityMasterDataHelper")
public class FltSecurityMasterDataHelper {

    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    @Autowired
    CurrencyDAO currencyDAO;

    @Autowired
    YieldCurveEntityDAO yieldCurveEntityDAO;

    @Autowired
    RefRateIndexDAO refRateIndexDAO;

    @Autowired
    MarketQuoteDAO marketQuoteDAO;

    public List<CashFlow> completeFltSecurityCashFlow(FltSecurityMasterData fsmd) {
        List<CashFlow> cashFlows = null;
        if (fsmd.getCashFlows() != null && !fsmd.getCashFlows().isEmpty()) {
            cashFlows = switch (projectionMethod(fsmd)) {
                case LAST_COUPON ->
                    repeatLastCoupon(fsmd);
                case CURRENT_INDEX ->
                    atIndexRate(fsmd, currentFixing(fsmd, marketDataService.getOfficialDate()).getPrice().doubleValue());
                default ->
                    completeFromForwardCurve(fsmd);
            };
        }
        return cashFlows;
    }

    /**
     * Metodo di stima delle cedole in anagrafica: LAST_COUPON, CURRENT_INDEX o
     * FORWARD_CURVE.
     * Gli altri non sono realizzati e danno errore, mai un metodo diverso da
     * quello scelto.
     */
    public CouponProjectionMethod projectionMethod(FltSecurityMasterData fsmd) {
        CouponProjectionMethod method = fsmd.getCouponPm();
        if (method == LAST_COUPON || method == CURRENT_INDEX || method == FORWARD_CURVE) {
            return method;
        }
        throw new IllegalArgumentException("Projection method " + (method == null ? "missing" : method.getCode() + " not supported")
                + " for " + fsmd.getCode() + ": set FORWARD_CURVE, LAST_COUPON or CURRENT_INDEX in the master data, or choose a projection curve");
    }

    /**
     * Tasso annuo (decimale, spread compreso) dell'ultima cedola fissata.
     */
    public double lastCouponRate(FltSecurityMasterData fsmd) {
        return FloatingCouponProjector.lastCouponRate(Utils.convertCashFlow(fsmd.getCashFlows()),
                marketDataService.getOfficialDate(), terms(fsmd, 0), fsmd.getRedempionPrice(), businessDays(fsmd));
    }

    /**
     * Flussi del titolo con le cedole non ancora fissate alla data ufficiale al
     * tasso dell'ultima fissata.
     */
    public List<CashFlow> repeatLastCoupon(FltSecurityMasterData fsmd) {
        return FloatingCouponProjector.repeatLastCoupon(Utils.convertCashFlow(fsmd.getCashFlows()),
                marketDataService.getOfficialDate(), terms(fsmd, 0), fsmd.getRedempionPrice(), businessDays(fsmd));
    }

    /**
     * Flussi del titolo con le cedole non ancora fissate alla data ufficiale al
     * livello indicato dell'indice (decimale) piu' lo spread.
     */
    public List<CashFlow> atIndexRate(FltSecurityMasterData fsmd, double indexRate) {
        return FloatingCouponProjector.atIndexRate(Utils.convertCashFlow(fsmd.getCashFlows()), indexRate,
                marketDataService.getOfficialDate(), terms(fsmd, 0), fsmd.getRedempionPrice(), businessDays(fsmd));
    }

    /**
     * Ultimo fixing dell'indice del titolo pubblicato fino alla data indicata.
     */
    public MarketQuote currentFixing(FltSecurityMasterData fsmd, LocalDate date) {
        RefRateIndex index = index(fsmd);
        return marketQuoteDAO.findQuotes(index.getMarketQuoteDefinition().getMarketQuoteDefinitionId()).stream()
                .filter(q -> q.getPrice() != null && !q.getBusinessDate().isAfter(date))
                .max(Comparator.comparing(MarketQuote::getBusinessDate))
                .orElseThrow(() -> new IllegalArgumentException("No " + index.getCode() + " " + index.getTenor().getCode()
                + " fixing up to " + date + " for " + fsmd.getCode() + ": load it or type the index rate"));
    }

    /**
     * Durata in mesi dell'indice scelto in anagrafica (6 per EURIBOR 6M).
     */
    public int indexMonths(FltSecurityMasterData fsmd) {
        return index(fsmd).getTenor().months();
    }

    private RefRateIndex index(FltSecurityMasterData fsmd) {
        // riletto dal DAO: l'indice del titolo e' un proxy fuori dalla transazione
        RefRateIndex index = fsmd.getProjectionIndex() == null ? null
                : refRateIndexDAO.findByRefRateIndexId(fsmd.getProjectionIndex().getRefRateIndexId());
        if (index == null || index.getTenor() == null) {
            throw new IllegalArgumentException("Reference index or its tenor missing for " + fsmd.getCode());
        }
        return index;
    }

    private static FloatingCouponProjector.Terms terms(FltSecurityMasterData fsmd, int indexMonths) {
        // indexMonths serve solo alla curva: 0 con gli altri metodi
        return new FloatingCouponProjector.Terms(fsmd.getSpread(), fsmd.getFloor(),
                indexMonths, fsmd.getFixingLagDays(),
                DaycountBasis.ACT_360, Frequency.SEMI_ANNUAL);
    }

    private BiFunction<LocalDate, Integer, LocalDate> businessDays(FltSecurityMasterData fsmd) {
        Currency ccy = currencyDAO.findByIsoCode(fsmd.getCurrency().getIsoCode());
        Calendar calendar = new Calendar(ccy);
        return (date, n) -> calendar.getNextBusinessDate(date, n);
    }

    private List<CashFlow> completeFromForwardCurve(FltSecurityMasterData fsmd) {
        String code = projectionCurveCode(fsmd);
        if (code == null) {
            throw new IllegalArgumentException("Yield Curve is null");
        }
        YieldCurve projectionCurve = marketDataService.getYieldCurve(code);
        if (projectionCurve == null) {
            String message = "No Projection Curve: " + code + " found";
            throw new IllegalArgumentException(message);
        }
        return project(fsmd, projectionCurve);
    }

    /**
     * Curva di proiezione in anagrafica, null se manca.
     */
    public String projectionCurveCode(FltSecurityMasterData fsmd) {
        return fsmd.getProjectionCurveId() == null ? null : yieldCurveEntityDAO.getCodeFromId(fsmd.getProjectionCurveId());
    }

    /**
     * Flussi del titolo con le cedole non ancora fissate alla data ufficiale
     * ricalcolate sulla curva indicata.
     */
    public List<CashFlow> project(FltSecurityMasterData fsmd, YieldCurve projectionCurve) {
        return FloatingCouponProjector.project(Utils.convertCashFlow(fsmd.getCashFlows()), projectionCurve,
                marketDataService.getOfficialDate(), terms(fsmd, indexMonths(fsmd)), fsmd.getRedempionPrice(), businessDays(fsmd));
    }
}
