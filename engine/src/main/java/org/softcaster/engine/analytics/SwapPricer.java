package org.softcaster.engine.analytics;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.cashflow.NotionalPlan;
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
import org.softcaster.engine.enums.LegType;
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
 * Nozionale: quello di ogni periodo. Con un piano francese legato a una gamba
 * variabile (SwapInput.replannedLeg) dipende dai tassi proiettati, quindi cambia
 * anche spostando la curva.
 *
 * DV01: +1 punto base continuo su ACT/365 (come LoanPricer), con segno.
 */
public class SwapPricer implements Pricer<SwapInput, SwapResult> {

    private static final double ONE_BP = 0.0001;

    @Override
    public SwapResult calculate(SwapInput in) {
        Flows flows = projectedFlows(in, 0., 0.);
        List<CashFlow> flows1 = flows.leg1();
        List<CashFlow> flows2 = flows.leg2();
        double pv1 = presentValue(in, flows1, 0.);
        double pv2 = presentValue(in, flows2, 0.);
        double npv = pv2 - pv1;

        // curva di una sola gamba: con un piano ricalcolato si muove anche l'altra gamba
        double projectionDv01Leg1 = in.leg1().isFloating() ? npv(in, projectedFlows(in, ONE_BP, 0.), 0.) - npv : 0.;
        double projectionDv01Leg2 = in.leg2().isFloating() ? npv(in, projectedFlows(in, 0., ONE_BP), 0.) - npv : 0.;
        double discountDv01 = presentValue(in, flows2, ONE_BP) - presentValue(in, flows1, ONE_BP) - npv;
        double dv01 = npv(in, projectedFlows(in, ONE_BP, ONE_BP), ONE_BP) - npv;

        // la gamba 1 si paga: per azzerare il valore il suo tasso sale di npv / annuity
        SwapLegResult leg1 = legResult(in, in.leg1(), flows1, pv1, npv, projectionDv01Leg1);
        SwapLegResult leg2 = legResult(in, in.leg2(), flows2, pv2, -npv, projectionDv01Leg2);
        return new SwapResult(in.instrumentId(), in.valuationDate(), leg1, leg2, npv,
                leg2.accruedInterest() - leg1.accruedInterest(), dv01, discountDv01);
    }

    private record Flows(List<CashFlow> leg1, List<CashFlow> leg2) {
    }

    /**
     * Flussi non ancora pagati; quelli variabili da fissare con il tasso a
     * termine della curva di proiezione, spostata per ogni gamba del suo shift
     * (continuo).
     */
    private static Flows projectedFlows(SwapInput in, double shift1, double shift2) {
        List<CashFlow> flows1 = in.leg1().schedule().flows();
        List<CashFlow> flows2 = in.leg2().schedule().flows();
        if (in.replannedLeg() == LegType.LEG_1) {
            flows1 = projectedNotionals(in.leg1(), in.valuationDate(), shift1);
            flows2 = NotionalPlan.follow(flows2, flows1);
        } else if (in.replannedLeg() == LegType.LEG_2) {
            flows2 = projectedNotionals(in.leg2(), in.valuationDate(), shift2);
            flows1 = NotionalPlan.follow(flows1, flows2);
        }
        return new Flows(projectedFlows(in.leg1(), flows1, in.valuationDate(), shift1),
                projectedFlows(in.leg2(), flows2, in.valuationDate(), shift2));
    }

    private static List<CashFlow> projectedNotionals(SwapLegInput leg, LocalDate valuationDate, double shift) {
        return FloatingCouponProjector.projectNotionals(leg.schedule().flows(), projectionCurve(leg, shift), valuationDate,
                leg.floatingTerms());
    }

    private static List<CashFlow> projectedFlows(SwapLegInput leg, List<CashFlow> flows, LocalDate valuationDate, double shift) {
        List<CashFlow> future = CashFlowHelper.futureFlows(flows, valuationDate);
        return leg.isFloating()
                ? FloatingCouponProjector.projectUnfixed(future, projectionCurve(leg, shift), valuationDate, leg.floatingTerms())
                : future;
    }

    private static DiscountCurve projectionCurve(SwapLegInput leg, double shift) {
        return shift == 0. ? leg.projectionCurve() : shifted(leg.projectionCurve(), shift);
    }

    static DiscountCurve shifted(DiscountCurve curve, double shift) {
        // un solo bucket a un giorno: spread costante da li' in poi
        return new SpreadedCurve(curve, SpreadProfile.of(curve.getValuationDate(),
                Map.of(new Offset(1, OffsetType.DAYS), shift)));
    }

    private static double npv(SwapInput in, Flows flows, double shift) {
        return presentValue(in, flows.leg2(), shift) - presentValue(in, flows.leg1(), shift);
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
            annuity += cf.outstandingBalance() * df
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
