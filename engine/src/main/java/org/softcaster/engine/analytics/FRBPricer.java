/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.engine.analytics;

import java.time.LocalDate;
import java.util.List;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.dto.CashFlowAnalytics;
import org.softcaster.engine.dto.FRBInput;
import org.softcaster.engine.dto.FRBResult;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

public class FRBPricer extends AbstractFixedIncomePricer<FRBInput, FRBResult> {

    @Override
    public FRBResult calculate(FRBInput input) {
        // ytm su anni di 365 giorni, confrontabile con i titoli a tasso fisso
        DaycountBasis yieldDaycount = yieldDaycount(input.schedule().daycount());
        double ytm = calculateYtm(input.schedule().flows(), input.cleanPrice(), input.valuationDate(),
                yieldDaycount, input.schedule().compounding(), input.schedule().frequency());

        // accruals 
        double accruedInterest = calculateAccruedInterest(input.schedule().flows(), input.valuationDate(),
                input.schedule().daycount(), input.schedule().frequency());

        // mod duration
        double modifiedDuration = calculateModifiedDuration(input.schedule().flows(), ytm, input.valuationDate(),
                yieldDaycount, input.schedule().compounding(), input.schedule().frequency());

        // dv01
        double dv01 = (input.cleanPrice() + accruedInterest) * modifiedDuration * 0.0001;

        // discountMargin
        double discountMargin = calculateDiscountMargin(input.schedule().flows(), input.cleanPrice(), input.valuationDate(),
                input.schedule().daycount(), input.schedule().frequency(), input.floating().referenceRate(), input.floating().spread());

        // marginDuration
        double marginDuration = calculateMarginDuration(
                input.schedule().flows(),
                input.cleanPrice() + accruedInterest,
                input.valuationDate(),
                input.schedule().daycount(),
                input.schedule().frequency(),
                input.floating().referenceRate(),//L'Euribor 6M corrente
                input.floating().spread(),
                discountMargin);//Il Discount Margin calcolato dal solutore

        // realMarginDuration
        double realMarginDuration = calculateRealMarginDuration(
                input.schedule().flows(),
                input.cleanPrice() + accruedInterest,
                input.valuationDate(),
                input.schedule().daycount(),
                input.schedule().frequency(),
                input.floating().referenceRate(),//L'Euribor 6M corrente
                input.floating().spread(),
                discountMargin);//Il Discount Margin calcolato dal solutore

        // Prepara result
        CashFlowAnalytics analytics = new CashFlowAnalytics(
                input.cleanPrice() + accruedInterest, accruedInterest,
                ytm, modifiedDuration, 0., dv01, null);

        FRBResult result = new FRBResult(input.code(), input.valuationDate(), analytics,
                discountMargin,
                marginDuration,
                realMarginDuration, null);
        return result;
    }

    /**
     * Base dei tempi di rendimento e duration. ACT/360 e' la regola delle
     * cedole: usata anche per lo sconto accorcerebbe l'anno a 360 giorni e
     * abbasserebbe il rendimento. Il discount margin resta sulla base delle
     * cedole, come la formula di mercato.
     */
    private static DaycountBasis yieldDaycount(DaycountBasis couponDaycount) {
        return couponDaycount == DaycountBasis.ACT_360 ? DaycountBasis.ACT_365 : couponDaycount;
    }

    public double calculateDiscountMargin(List<CashFlow> flows, double cleanPrice, LocalDate valuationDate, DaycountBasis dcb, Frequency frequency, double currentRate, double spread) {
        double accrued = calculateAccruedInterest(flows, valuationDate, dcb, frequency);
        double dirtyPrice = cleanPrice + accrued;

        // Filtriamo solo i flussi futuri per l'attualizzazione
        List<CashFlow> futureFlows = flows.stream()
                .filter(cf -> cf.paymentDate().isAfter(valuationDate))
                .toList();

        return solveDiscountMargin(futureFlows, dirtyPrice, valuationDate, dcb, frequency, currentRate, spread);
    }

    /**
     * Margin (spread) duration: sensitivity to the discount margin, coupons
     * fixed. Close to the residual life.
     *
     * @param flows
     * @param dirtyPrice
     * @param valuationDate
     * @param dcb
     * @param frequency
     * @param currentRate
     * @param spread
     * @param calculatedDm
     * @return
     */
    public double calculateMarginDuration(List<CashFlow> flows, double dirtyPrice, LocalDate valuationDate,
            DaycountBasis dcb, Frequency frequency,
            double currentRate, double spread, double calculatedDm) {
        double h = 0.0001;
        double up = pvFlatModel(flows, valuationDate, dcb, frequency, currentRate, spread, calculatedDm, 0.0, h);
        double down = pvFlatModel(flows, valuationDate, dcb, frequency, currentRate, spread, calculatedDm, 0.0, -h);
        return (down - up) / (2.0 * dirtyPrice * h);
    }

    /**
     * "Real" margin duration: Euribor shocked, coupons and discounting move
     * together. Short, about the time to the next reset.
     *
     * @param flows
     * @param dirtyPrice
     * @param valuationDate
     * @param dcb
     * @param frequency
     * @param currentRate
     * @param spread
     * @param calculatedDm
     * @return
     */
    public double calculateRealMarginDuration(List<CashFlow> flows, double dirtyPrice, LocalDate valuationDate,
            DaycountBasis dcb, Frequency frequency,
            double currentRate, double spread, double calculatedDm) {
        double h = 0.0001;
        double up = pvFlatModel(flows, valuationDate, dcb, frequency, currentRate, spread, calculatedDm, h, 0.0);
        double down = pvFlatModel(flows, valuationDate, dcb, frequency, currentRate, spread, calculatedDm, -h, 0.0);
        return (down - up) / (2.0 * dirtyPrice * h);
    }
}
