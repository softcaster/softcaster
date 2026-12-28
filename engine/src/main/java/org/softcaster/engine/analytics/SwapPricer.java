package org.softcaster.engine.analytics;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.FloatingCouponProjector;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.curve.SpreadProfile;
import org.softcaster.engine.curve.SpreadedCurve;
import org.softcaster.engine.dto.CashFlowDetail;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.SwapInput;
import org.softcaster.engine.dto.SwapLegInput;
import org.softcaster.engine.dto.SwapLegResult;
import org.softcaster.engine.dto.SwapResult;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;

/**
 * Interest rate swap, fisso/variabile o variabile/variabile (basis), con curve
 * di proiezione e di sconto separate.
 *
 * Valore = valore attuale della gamba 2 - valore attuale della gamba 1: solo
 * interessi, perche' il nozionale non si scambia. I flussi variabili non ancora
 * fissati si stimano con il tasso a termine della curva di proiezione della
 * gamba (FloatingCouponProjector); lo sconto e' quello comune agli strumenti a
 * flussi (CashFlowHelper).
 *
 * DV01: +1 punto base continuo su ACT/365 (come LoanPricer), con segno.
 */
public class SwapPricer implements Pricer<SwapInput, SwapResult> {

    private static final double ONE_BP = 0.0001;

    @Override
    public SwapResult calculate(SwapInput in) {
        List<CashFlow> flows1 = projectedFlows(in.leg1(), in.valuationDate(), 0.);
        List<CashFlow> flows2 = projectedFlows(in.leg2(), in.valuationDate(), 0.);
        double pv1 = presentValue(in, flows1, 0.);
        double pv2 = presentValue(in, flows2, 0.);
        double npv = pv2 - pv1;

        List<CashFlow> bumped1 = projectedFlows(in.leg1(), in.valuationDate(), ONE_BP);
        List<CashFlow> bumped2 = projectedFlows(in.leg2(), in.valuationDate(), ONE_BP);
        double projectionDv01Leg1 = -(presentValue(in, bumped1, 0.) - pv1);
        double projectionDv01Leg2 = presentValue(in, bumped2, 0.) - pv2;
        double discountDv01 = presentValue(in, flows2, ONE_BP) - presentValue(in, flows1, ONE_BP) - npv;
        double dv01 = presentValue(in, bumped2, ONE_BP) - presentValue(in, bumped1, ONE_BP) - npv;

        // la gamba 1 si paga: per azzerare il valore il suo tasso sale di npv / annuity
        SwapLegResult leg1 = legResult(in, in.leg1(), flows1, pv1, npv, projectionDv01Leg1);
        SwapLegResult leg2 = legResult(in, in.leg2(), flows2, pv2, -npv, projectionDv01Leg2);
        return new SwapResult(in.instrumentId(), in.valuationDate(), leg1, leg2, npv,
                leg2.accruedInterest() - leg1.accruedInterest(), dv01, discountDv01);
    }

    /**
     * Flussi non ancora pagati; quelli variabili da fissare con il tasso a
     * termine della curva di proiezione, spostata di shift (continuo).
     */
    private static List<CashFlow> projectedFlows(SwapLegInput leg, LocalDate valuationDate, double shift) {
        List<CashFlow> future = CashFlowHelper.futureFlows(leg.schedule().flows(), valuationDate);
        if (!leg.isFloating()) {
            return future;
        }
        DiscountCurve curve = shift == 0. ? leg.projectionCurve() : shifted(leg.projectionCurve(), shift);
        return FloatingCouponProjector.projectUnfixed(future, curve, valuationDate, leg.floatingTerms(), leg.notional());
    }

    private static DiscountCurve shifted(DiscountCurve curve, double shift) {
        // un solo bucket a un giorno: spread costante da li' in poi
        return new SpreadedCurve(curve, SpreadProfile.of(curve.getValuationDate(),
                Map.of(new Offset(1, OffsetType.DAYS), shift)));
    }

    private static double presentValue(SwapInput in, List<CashFlow> flows, double shift) {
        return CashFlowHelper.presentValue(flows, in.discountCurve(), in.valuationDate(), shift);
    }

    /**
     * @param gap quanto deve crescere il valore della gamba per azzerare lo swap
     */
    private static SwapLegResult legResult(SwapInput in, SwapLegInput leg, List<CashFlow> flows, double pv, double gap,
            double projectionDv01) {
        CashFlowSchedule schedule = leg.schedule();
        double dfValuation = in.discountCurve().getDiscountFactor(in.valuationDate());
        double annuity = 0.;
        double accrued = 0.;
        List<CashFlowDetail> details = new ArrayList<>();
        for (CashFlow cf : flows) {
            double df = in.discountCurve().getDiscountFactor(cf.paymentDate()) / dfValuation;
            annuity += leg.notional() * df
                    * schedule.daycount().calculate(cf.accrualStart(), cf.accrualEnd(), schedule.frequency());
            accrued += accrued(cf, in.valuationDate(), schedule);
            details.add(new CashFlowDetail(cf.paymentDate(), cf.getTotalAmount(), df, cf.getTotalAmount() * df));
        }
        double current = leg.isFloating() ? leg.floatingTerms().spread() : leg.fixedRate();
        double parValue = annuity > 0. ? current + gap / annuity : Double.NaN;
        return new SwapLegResult(pv, accrued, annuity, parValue, projectionDv01, flows, details);
    }

    /**
     * Rateo di un flusso non ancora pagato: la quota del periodo trascorsa,
     * misurata con il daycount della gamba (giorni effettivi per ACT/ACT ICMA);
     * tutto l'interesse se il periodo e' finito e il pagamento slitta per
     * festivita'.
     */
    private static double accrued(CashFlow cf, LocalDate valuationDate, CashFlowSchedule schedule) {
        if (!valuationDate.isAfter(cf.accrualStart())) {
            return 0.;
        }
        if (!valuationDate.isBefore(cf.accrualEnd())) {
            return cf.interest();
        }
        DaycountBasis daycount = schedule.daycount();
        double elapsed;
        double period;
        if (daycount == DaycountBasis.ACT_ACT_ICMA) {
            elapsed = ChronoUnit.DAYS.between(cf.accrualStart(), valuationDate);
            period = ChronoUnit.DAYS.between(cf.accrualStart(), cf.accrualEnd());
        } else {
            elapsed = daycount.calculate(cf.accrualStart(), valuationDate, schedule.frequency());
            period = daycount.calculate(cf.accrualStart(), cf.accrualEnd(), schedule.frequency());
        }
        return cf.interest() * elapsed / period;
    }
}
