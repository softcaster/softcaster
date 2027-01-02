package org.softcaster.engine.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.ForwardScheduleGenerator;
import org.softcaster.engine.cashflow.LoanScheduleBuilder;
import org.softcaster.engine.cashflow.NotionalPlan;
import org.softcaster.engine.cashflow.PaymentPeriod;
import org.softcaster.engine.curve.CurveBootstrapper;
import org.softcaster.engine.curve.CurveNode;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.FloatingCouponProjector;
import org.softcaster.engine.curve.MarketQuote;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.SwapInput;
import org.softcaster.engine.dto.SwapLegInput;
import org.softcaster.engine.dto.SwapResult;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;
import org.softcaster.engine.enums.LegType;
import org.softcaster.engine.enums.OffsetType;

/**
 * IRS di 10 milioni: identita' che non dipendono dal codice del pricer (gamba
 * variabile = N x (1 - DF), swap quotato = valore zero), basis con curve
 * piatte calcolato a mano, vita dello swap e DV01.
 */
class SwapPricerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    private static final double N = 10_000_000.;
    private static final Currency EUR = Currency.getInstance("EUR");

    private final SwapPricer pricer = new SwapPricer();

    private static MarketQuote swapQuote(int years, double rate) {
        return new MarketQuote(years + "Y", new Offset(years, OffsetType.YEARS), rate, DaycountBasis.EUR_30_360,
                Compounding.COMPOUNDED, CurveNodeType.SWAP);
    }

    private static DiscountCurve irsCurve() {
        List<MarketQuote> quotes = List.of(
                new MarketQuote("6M", new Offset(6, OffsetType.MONTHS), 0.022, DaycountBasis.ACT_360, Compounding.SIMPLE,
                        CurveNodeType.MONEY_MARKET),
                swapQuote(1, 0.0235), swapQuote(2, 0.0245), swapQuote(3, 0.0252), swapQuote(5, 0.0268), swapQuote(10, 0.0295));
        return YieldCurve.fromDiscountFactors(TODAY, EUR, CurveBootstrapper.bootstrap(TODAY, quotes));
    }

    /** Tasso continuo costante su ACT/365. */
    private static DiscountCurve flat(double rate) {
        int days = 3650;
        return YieldCurve.fromDiscountFactors(TODAY, EUR, List.of(new CurveNode(days, Math.exp(-rate * days / 365.))));
    }

    private static CashFlowSchedule schedule(LocalDate start, int years, Frequency frequency, DaycountBasis daycount,
            double rate, CashFlowStatus status) {
        List<CashFlow> flows = new ArrayList<>();
        for (PaymentPeriod p : new ForwardScheduleGenerator().generate(start, start.plusYears(years), frequency,
                BusinessDayConvention.UNADJUSTED, daycount, d -> false)) {
            flows.add(new CashFlow(p.accrualStart(), p.accrualEnd(), p.paymentDate(), 0., N * rate * p.yearFraction(), N, status));
        }
        return new CashFlowSchedule(flows, daycount, frequency, Compounding.SIMPLE);
    }

    private static SwapLegInput fixed(LocalDate start, int years, double rate) {
        return SwapLegInput.fixed(schedule(start, years, Frequency.ANNUAL, DaycountBasis.EUR_30_360, rate,
                CashFlowStatus.RECORDED), rate);
    }

    private static SwapLegInput floating(CashFlowSchedule schedule, int indexMonths, double spread, DiscountCurve projection) {
        return SwapLegInput.floating(schedule, new FloatingCouponProjector.Terms(spread, null, indexMonths, 2,
                schedule.daycount(), schedule.frequency()), projection);
    }

    private static SwapLegInput floating(LocalDate start, int years, int indexMonths, double spread, DiscountCurve projection) {
        Frequency frequency = indexMonths == 3 ? Frequency.QUARTERLY : Frequency.SEMI_ANNUAL;
        return floating(schedule(start, years, frequency, DaycountBasis.ACT_360, 0., CashFlowStatus.ESTIMATED),
                indexMonths, spread, projection);
    }

    private SwapResult price(LocalDate valuation, SwapLegInput leg1, SwapLegInput leg2, DiscountCurve discount) {
        return pricer.calculate(new SwapInput("TEST", valuation, leg1, leg2, discount));
    }

    @Test
    void quotedSwapsAreWorthZeroOnTheirOwnCurve() {
        DiscountCurve curve = irsCurve();
        double[][] quotes = {{1, 0.0235}, {2, 0.0245}, {3, 0.0252}, {5, 0.0268}, {10, 0.0295}};
        for (double[] q : quotes) {
            int years = (int) q[0];
            SwapResult r = price(TODAY, fixed(TODAY, years, q[1]), floating(TODAY, years, 6, 0., curve), curve);
            assertEquals(0., r.npv(), 0.01, years + "Y npv");
            assertEquals(q[1], r.leg1().parValue(), 1e-9, years + "Y par rate");
            assertEquals(0., r.leg2().parValue(), 1e-9, years + "Y par spread");
        }
    }

    @Test
    void floatingLegOnOneCurveIsNotionalTimesOneMinusDiscountFactor() {
        DiscountCurve curve = irsCurve();
        SwapResult r = price(TODAY, fixed(TODAY, 5, 0.03), floating(TODAY, 5, 6, 0., curve), curve);
        assertEquals(N * (1 - curve.getDiscountFactor(TODAY.plusYears(5))), r.leg2().presentValue(), 1e-4);
        // si paga il 3% contro un par del 2,68%: valore negativo pari allo scarto per l'annuity
        assertEquals((0.0268 - 0.03) * r.leg1().annuity(), r.npv(), 1e-2);
    }

    @Test
    void basisSwapWithTwoProjectionCurvesMatchesHandCalculation() {
        DiscountCurve euribor3m = flat(0.020);
        DiscountCurve euribor6m = flat(0.023);
        DiscountCurve estr = flat(0.018);
        SwapResult r = price(TODAY, floating(TODAY, 2, 6, 0., euribor6m), floating(TODAY, 2, 3, 0.001, euribor3m), estr);

        double leg1 = 0.;
        for (int m = 0; m < 24; m += 6) {
            leg1 += N * (Math.exp(0.023 * days(m, m + 6) / 365.) - 1) * Math.exp(-0.018 * days(0, m + 6) / 365.);
        }
        double leg2 = 0.;
        for (int m = 0; m < 24; m += 3) {
            leg2 += N * (Math.exp(0.020 * days(m, m + 3) / 365.) - 1 + 0.001 * days(m, m + 3) / 360.)
                    * Math.exp(-0.018 * days(0, m + 3) / 365.);
        }
        assertEquals(leg1, r.leg1().presentValue(), 1e-5);
        assertEquals(leg2, r.leg2().presentValue(), 1e-5);
        assertEquals(leg2 - leg1, r.npv(), 1e-5);

        // con lo spread di parita' sulla gamba a 3 mesi il valore e' zero
        SwapResult atPar = price(TODAY, floating(TODAY, 2, 6, 0., euribor6m),
                floating(TODAY, 2, 3, r.leg2().parValue(), euribor3m), estr);
        assertEquals(0., atPar.npv(), 1e-5);
        // e lo stesso mettendo lo spread di parita' sulla gamba 1
        atPar = price(TODAY, floating(TODAY, 2, 6, r.leg1().parValue(), euribor6m),
                floating(TODAY, 2, 3, 0.001, euribor3m), estr);
        assertEquals(0., atPar.npv(), 1e-5);
    }

    private static long days(int fromMonths, int toMonths) {
        return ChronoUnit.DAYS.between(TODAY.plusMonths(fromMonths), TODAY.plusMonths(toMonths));
    }

    @Test
    void swappingTheLegsChangesTheSign() {
        DiscountCurve curve = irsCurve();
        DiscountCurve estr = flat(0.02);
        SwapLegInput fix = fixed(TODAY, 5, 0.03);
        SwapLegInput flt = floating(TODAY, 5, 6, 0.0005, curve);
        SwapResult payer = price(TODAY, fix, flt, estr);
        SwapResult receiver = price(TODAY, flt, fix, estr);
        assertEquals(-payer.npv(), receiver.npv(), 1e-6);
        assertEquals(-payer.dv01(), receiver.dv01(), 1e-6);
        assertEquals(payer.leg1().parValue(), receiver.leg2().parValue(), 1e-12);
    }

    @Test
    void seasonedSwapKeepsTheRecordedFixing() {
        LocalDate start = TODAY.minusMonths(3);
        CashFlowSchedule estimated = schedule(start, 2, Frequency.SEMI_ANNUAL, DaycountBasis.ACT_360, 0.05, CashFlowStatus.ESTIMATED);
        List<CashFlow> flows = new ArrayList<>(estimated.flows());
        CashFlow first = flows.get(0);
        flows.set(0, new CashFlow(first.accrualStart(), first.accrualEnd(), first.paymentDate(), 0., first.interest(), N,
                CashFlowStatus.RECORDED));
        DiscountCurve projection = flat(0.02);
        SwapLegInput flt = floating(new CashFlowSchedule(flows, DaycountBasis.ACT_360, Frequency.SEMI_ANNUAL, Compounding.SIMPLE),
                6, 0., projection);
        SwapResult r = price(TODAY, fixed(start, 2, 0.024), flt, flat(0.018));

        assertEquals(first.interest(), r.leg2().flows().get(0).interest(), 1e-9);          // fissato al 5%
        assertTrue(r.leg2().flows().get(1).interest() < 0.03 * N / 2, "projected near 2%, not the stored 5%");
        long elapsed = ChronoUnit.DAYS.between(start, TODAY);
        assertEquals(N * 0.05 * elapsed / 360., r.leg2().accruedInterest(), 1e-6);
        assertEquals(N * 0.024 * 90 / 360., r.leg1().accruedInterest(), 1e-6);             // 30/360: tre mesi pieni
        assertEquals(r.leg2().accruedInterest() - r.leg1().accruedInterest(), r.accruedInterest(), 1e-9);
    }

    @Test
    void missingFixingOnAStartedPeriodIsAnError() {
        LocalDate start = TODAY.minusMonths(3);
        SwapLegInput flt = floating(start, 2, 6, 0., flat(0.02));
        SwapLegInput fix = fixed(start, 2, 0.024);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> price(TODAY, fix, flt, flat(0.018)));
        assertTrue(e.getMessage().contains("Missing index fixing"), e.getMessage());
    }

    @Test
    void couponPostponedByAHolidayIsStillAccruedAndUnpaid() {
        // periodo finito venerdi' 18/12, pagamento lunedi' 21/12
        CashFlow late = new CashFlow(TODAY.minusYears(1), TODAY, TODAY.plusDays(3), 0., 240_000., N, CashFlowStatus.RECORDED);
        SwapLegInput fix = SwapLegInput.fixed(new CashFlowSchedule(List.of(late), DaycountBasis.EUR_30_360, Frequency.ANNUAL,
                Compounding.SIMPLE), 0.024);
        SwapResult r = price(TODAY, fix, floating(TODAY, 1, 6, 0., flat(0.02)), flat(0.018));
        assertEquals(240_000., r.leg1().accruedInterest(), 1e-9);
        assertEquals(240_000. * Math.exp(-0.018 * 3 / 365.), r.leg1().presentValue(), 1e-6);
        // pagata: non conta piu'
        SwapResult paid = price(TODAY.plusDays(3), fix,
                floating(TODAY.plusDays(3), 1, 6, 0., flat(0.02)), flat(0.018));
        assertEquals(0., paid.leg1().presentValue(), 0.);
        assertTrue(Double.isNaN(paid.leg1().parValue()));
    }

    private static CashFlowSchedule amortizing(LocalDate start, int years, Frequency frequency, DaycountBasis daycount,
            double rate, AmortizationSchedule type, CashFlowStatus status) {
        List<PaymentPeriod> periods = new ForwardScheduleGenerator().generate(start, start.plusYears(years), frequency,
                BusinessDayConvention.UNADJUSTED, daycount, d -> false);
        List<CashFlow> plan = NotionalPlan.fromLoan(new LoanScheduleBuilder().cashFlows(N, rate, type, periods, frequency, 0, daycount));
        return new CashFlowSchedule(plan.stream().map(cf -> new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(),
                0., cf.interest(), cf.outstandingBalance(), status)).toList(), daycount, frequency, Compounding.SIMPLE);
    }

    @Test
    void fixedLegOnAFrenchPlanPaysTheInterestOfTheLoan() {
        LocalDate start = TODAY;
        CashFlowSchedule plan = amortizing(start, 5, Frequency.SEMI_ANNUAL, DaycountBasis.EUR_30_360, 0.03,
                AmortizationSchedule.SAS, CashFlowStatus.RECORDED);
        // rata costante: interesse + calo del nozionale
        double installment = N * 0.015 / (1 - Math.pow(1.015, -10));
        List<CashFlow> flows = plan.flows();
        for (int k = 0; k < flows.size(); k++) {
            double next = k + 1 < flows.size() ? flows.get(k + 1).outstandingBalance() : 0.;
            assertEquals(installment, flows.get(k).interest() + flows.get(k).outstandingBalance() - next, 1e-6, "period " + k);
        }
        // gamba variabile sulla stessa curva con lo stesso nozionale: somma di N(k) x (DF inizio - DF fine)
        DiscountCurve curve = flat(0.02);
        CashFlowSchedule estimated = new CashFlowSchedule(NotionalPlan.follow(
                schedule(start, 5, Frequency.SEMI_ANNUAL, DaycountBasis.ACT_360, 0., CashFlowStatus.ESTIMATED).flows(), flows),
                DaycountBasis.ACT_360, Frequency.SEMI_ANNUAL, Compounding.SIMPLE);
        SwapResult r = price(TODAY, SwapLegInput.fixed(plan, 0.03), floating(estimated, 6, 0., curve), curve);
        double expected = 0.;
        for (CashFlow cf : flows) {
            expected += cf.outstandingBalance()
                    * (curve.getDiscountFactor(cf.accrualStart()) - curve.getDiscountFactor(cf.accrualEnd()));
        }
        assertEquals(expected, r.leg2().presentValue(), 1e-4);
        SwapResult atPar = price(TODAY, SwapLegInput.fixed(new CashFlowSchedule(flows.stream().map(cf -> new CashFlow(
                cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), 0., cf.interest() * r.leg1().parValue() / 0.03,
                cf.outstandingBalance(), cf.cashFlowStatus())).toList(), DaycountBasis.EUR_30_360, Frequency.SEMI_ANNUAL,
                Compounding.SIMPLE), r.leg1().parValue()), floating(estimated, 6, 0., curve), curve);
        assertEquals(0., atPar.npv(), 1e-4);
    }

    @Test
    void frenchPlanOnAFloatingLegIsRecomputedAsTheLoanDoes() {
        DiscountCurve projection = flat(0.025);
        double spread = 0.012;
        // 30/360: gli interessi di un mutuo francese contano mesi interi, qualunque sia il suo daycount
        CashFlowSchedule plan = amortizing(TODAY, 5, Frequency.SEMI_ANNUAL, DaycountBasis.EUR_30_360, 0.03,
                AmortizationSchedule.SAS, CashFlowStatus.ESTIMATED);
        CashFlowSchedule fixedPlan = new CashFlowSchedule(NotionalPlan.follow(schedule(TODAY, 5, Frequency.ANNUAL,
                DaycountBasis.EUR_30_360, 0.03, CashFlowStatus.RECORDED).flows(), plan.flows()),
                DaycountBasis.EUR_30_360, Frequency.ANNUAL, Compounding.SIMPLE);
        SwapInput in = new SwapInput("TEST", TODAY, floating(plan, 6, spread, projection), SwapLegInput.fixed(fixedPlan, 0.03),
                flat(0.018), LegType.LEG_1);
        SwapResult r = pricer.calculate(in);

        // mutuo variabile equivalente, proiettato dal motore dei mutui
        List<CashFlow> loan = new LoanScheduleBuilder().cashFlows(N, 0.03, AmortizationSchedule.SAS,
                new ForwardScheduleGenerator().generate(TODAY, TODAY.plusYears(5), Frequency.SEMI_ANNUAL,
                        BusinessDayConvention.UNADJUSTED, DaycountBasis.ACT_360, d -> false),
                Frequency.SEMI_ANNUAL, 0, DaycountBasis.ACT_360).stream().map(cf -> new CashFlow(cf.accrualStart(),
                        cf.accrualEnd(), cf.paymentDate(), cf.principal(), cf.interest(), cf.outstandingBalance(),
                        CashFlowStatus.ESTIMATED)).toList();
        List<CashFlow> projected = FloatingCouponProjector.projectLoan(loan, projection, TODAY, new FloatingCouponProjector.Terms(
                spread, null, 6, 2, DaycountBasis.ACT_360, Frequency.SEMI_ANNUAL), N, true);
        for (int k = 0; k < projected.size(); k++) {
            assertEquals(projected.get(k).interest(), r.leg1().flows().get(k).interest(), 1e-4, "interest " + k);
            assertEquals(projected.get(k).outstandingBalance() + projected.get(k).principal(),
                    r.leg1().flows().get(k).outstandingBalance(), 1e-4, "notional " + k);
        }
        // la gamba fissa annuale segue il nozionale di inizio periodo
        for (int y = 0; y < 5; y++) {
            assertEquals(r.leg1().flows().get(2 * y).outstandingBalance(), r.leg2().flows().get(y).outstandingBalance(), 1e-6);
            assertEquals(0.03 * r.leg2().flows().get(y).outstandingBalance(), r.leg2().flows().get(y).interest(), 1e-4);
        }
        // tassi piu' alti: il francese rimborsa piu' tardi, il DV01 ne tiene conto
        double bp = 0.0001;
        SwapResult up = pricer.calculate(new SwapInput("TEST", TODAY, floating(plan, 6, spread, flat(0.025 + bp)),
                SwapLegInput.fixed(fixedPlan, 0.03), flat(0.018), LegType.LEG_1));
        assertTrue(up.leg1().flows().get(9).outstandingBalance() > r.leg1().flows().get(9).outstandingBalance());
        assertEquals(up.npv() - r.npv(), r.leg1().projectionDv01(), 1e-4);
    }

    @Test
    void replanKeepsPreAmortizationAndHandlesZeroRates() {
        List<PaymentPeriod> periods = new ForwardScheduleGenerator().generate(TODAY, TODAY.plusYears(5), Frequency.SEMI_ANNUAL,
                BusinessDayConvention.UNADJUSTED, DaycountBasis.EUR_30_360, d -> false);
        List<CashFlow> plan = NotionalPlan.fromLoan(new LoanScheduleBuilder().cashFlows(N, 0.03, AmortizationSchedule.SAS, periods,
                Frequency.SEMI_ANNUAL, 2, DaycountBasis.EUR_30_360));
        // stesso tasso: il piano non cambia
        List<CashFlow> same = NotionalPlan.replan(plan, 0, 0.03);
        List<CashFlow> zero = NotionalPlan.replan(plan, 0, 0.);
        for (int k = 0; k < plan.size(); k++) {
            assertEquals(plan.get(k).outstandingBalance(), same.get(k).outstandingBalance(), 1e-6, "period " + k);
            assertEquals(k < 3 ? N : N * (10 - k) / 8., zero.get(k).outstandingBalance(), 1e-6, "zero rate, period " + k);
        }
    }

    @Test
    void dv01MatchesRepricingOnShiftedCurves() {
        double bp = 0.0001;
        SwapLegInput fix = fixed(TODAY, 5, 0.03);
        SwapResult r = price(TODAY, fix, floating(TODAY, 5, 6, 0., flat(0.023)), flat(0.018));
        double projectionUp = price(TODAY, fix, floating(TODAY, 5, 6, 0., flat(0.023 + bp)), flat(0.018)).npv();
        double discountUp = price(TODAY, fix, floating(TODAY, 5, 6, 0., flat(0.023)), flat(0.018 + bp)).npv();
        double allUp = price(TODAY, fix, floating(TODAY, 5, 6, 0., flat(0.023 + bp)), flat(0.018 + bp)).npv();
        assertEquals(projectionUp - r.npv(), r.leg2().projectionDv01(), 1e-4);
        assertEquals(discountUp - r.npv(), r.discountDv01(), 1e-4);
        assertEquals(allUp - r.npv(), r.dv01(), 1e-4);
        assertEquals(0., r.leg1().projectionDv01(), 0.);
        // chi paga il fisso guadagna se i tassi salgono: circa N x 5 anni x 1 punto base
        assertTrue(r.dv01() > 4_000 && r.dv01() < 5_500, "dv01 " + r.dv01());
    }
}
