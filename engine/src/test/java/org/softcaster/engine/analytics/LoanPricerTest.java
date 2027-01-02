package org.softcaster.engine.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.HolidayCalendar;
import org.softcaster.engine.cashflow.LoanScheduleBuilder;
import org.softcaster.engine.cashflow.PaymentPeriod;
import org.softcaster.engine.curve.CurveNode;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.FloatingCouponProjector;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.LoanInput;
import org.softcaster.engine.dto.LoanResult;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

/**
 * Mutuo di 200.000 al 3,2% in 20 anni, rate mensili, 30/360: piano francese
 * confrontato con la formula della rata costante, piano italiano, bullet,
 * preammortamento, primo periodo spezzato e TAEG.
 */
class LoanPricerTest {

    private static final LocalDate DISBURSEMENT = LocalDate.of(2026, 11, 2);
    private static final LocalDate MATURITY = LocalDate.of(2046, 11, 2);
    private static final double P = 200_000.;
    private static final double RATE = 0.032;
    private static final double I = RATE / 12;
    private static final HolidayCalendar NO_HOLIDAYS = d -> false;

    private final LoanScheduleBuilder builder = new LoanScheduleBuilder();
    private final LoanPricer pricer = new LoanPricer();

    private List<CashFlow> flows(AmortizationSchedule type, LocalDate firstPayment, int preAmortization) {
        List<PaymentPeriod> periods = builder.periods(DISBURSEMENT, firstPayment, MATURITY, Frequency.MONTHLY,
                BusinessDayConvention.UNADJUSTED, DaycountBasis.EUR_30_360, NO_HOLIDAYS);
        return builder.cashFlows(P, RATE, type, periods, Frequency.MONTHLY, preAmortization, DaycountBasis.EUR_30_360);
    }

    private LoanInput input(List<CashFlow> flows, double upfrontFees, double feePerInstallment, LocalDate valuation, double discountRate) {
        return new LoanInput("TEST", valuation, P, DISBURSEMENT, RATE,
                new CashFlowSchedule(flows, DaycountBasis.EUR_30_360, Frequency.MONTHLY, Compounding.COMPOUNDED),
                upfrontFees, Collections.nCopies(flows.size(), feePerInstallment), null, discountRate, 0.);
    }

    @Test
    void frenchInstallmentMatchesAnnuityFormula() {
        List<CashFlow> f = flows(AmortizationSchedule.SAS, null, 0);
        double expected = P * I / (1 - Math.pow(1 + I, -240));      // 1.129,62
        assertEquals(240, f.size());
        assertEquals(P * I, f.get(0).interest(), 1e-6);              // 533,33
        for (CashFlow cf : f.subList(0, 239)) {
            assertEquals(expected, cf.getTotalAmount(), 1e-6);
        }
        assertEquals(P, f.stream().mapToDouble(CashFlow::principal).sum(), 1e-6);
        assertEquals(0., f.get(239).outstandingBalance(), 1e-6);
    }

    @Test
    void straightLineHasConstantPrincipal() {
        List<CashFlow> f = flows(AmortizationSchedule.SLP, null, 0);
        assertEquals(P / 240, f.get(0).principal(), 1e-9);
        assertEquals(P * I, f.get(0).interest(), 1e-6);
        assertEquals(P / 240 * I, f.get(239).interest(), 1e-6);      // ultima: interessi sull'ultima quota
    }

    @Test
    void preAmortizationPaysInterestOnly() {
        List<CashFlow> f = flows(AmortizationSchedule.SAS, null, 2);
        assertEquals(240, f.size());
        assertEquals(0., f.get(0).principal(), 0.);
        assertEquals(P * I, f.get(1).interest(), 1e-6);
        double expected = P * I / (1 - Math.pow(1 + I, -238));       // ammortamento sulle 238 restanti
        assertEquals(expected, f.get(2).getTotalAmount(), 1e-6);
    }

    @Test
    void shortFirstPeriodIsTechnicalPreAmortization() {
        // erogazione 2/11, prima rata 30/11: 28 giorni (30/360) di soli interessi, poi 240 rate piene
        List<CashFlow> f = flows(AmortizationSchedule.SAS, LocalDate.of(2026, 11, 30), 0);
        assertEquals(0., f.get(0).principal(), 0.);
        assertEquals(P * RATE * 28 / 360, f.get(0).interest(), 1e-6);
        assertTrue(f.get(1).principal() > 0);
    }

    @Test
    void endOfMonthDisbursementKeepsRegularInstallments() {
        // erogazione 31/10: rate 30/11, 31/12, 31/1, 28/2, 31/3 ... sempre a fine mese, rata costante
        LocalDate disbursement = LocalDate.of(2026, 10, 31);
        List<PaymentPeriod> periods = builder.periods(disbursement, null, LocalDate.of(2046, 10, 31), Frequency.MONTHLY,
                BusinessDayConvention.UNADJUSTED, DaycountBasis.EUR_30_360, NO_HOLIDAYS);
        List<CashFlow> f = builder.cashFlows(P, RATE, AmortizationSchedule.SAS, periods, Frequency.MONTHLY, 0, DaycountBasis.EUR_30_360);
        assertEquals(240, f.size());
        assertEquals(LocalDate.of(2027, 2, 28), f.get(3).paymentDate());
        assertEquals(LocalDate.of(2027, 3, 31), f.get(4).paymentDate());
        double expected = P * I / (1 - Math.pow(1 + I, -240));
        assertEquals(expected, f.get(0).getTotalAmount(), 1e-6);
        assertEquals(expected, f.get(100).getTotalAmount(), 1e-6);
    }

    @Test
    void taegWithoutFeesIsEffectiveRateAndFeesRaiseIt() {
        List<CashFlow> f = flows(AmortizationSchedule.SAS, null, 0);
        double effective = Math.pow(1 + I, 12) - 1;                  // 3,2482%
        double noFees = pricer.taeg(input(f, 0., 0., DISBURSEMENT, 0.03));
        assertEquals(effective, noFees, 0.0003);                     // ACT/365 contro mesi: pochi decimi di bp
        double withFees = pricer.taeg(input(f, 2_000., 2.5, DISBURSEMENT, 0.03));
        assertTrue(withFees > noFees + 0.001, withFees + " > " + noFees);
    }

    @Test
    void fairValueAtContractRateIsPrincipal() {
        List<CashFlow> f = flows(AmortizationSchedule.SAS, null, 0);
        // tasso continuo equivalente al 3,2% mensile composto
        double continuous = 12 * Math.log(1 + I);
        LoanResult r = pricer.calculate(input(f, 0., 0., DISBURSEMENT, continuous));
        assertEquals(P, r.analytics().dirtyPrice(), P * 0.002);
        assertTrue(r.analytics().dv01() < 0);
        assertEquals(P, r.outstandingPrincipal(), 1e-6);
        assertEquals(LocalDate.of(2026, 12, 2), r.nextPaymentDate());
    }

    @Test
    void midLifeValuation() {
        List<CashFlow> f = flows(AmortizationSchedule.SAS, null, 0);
        // dopo 12 rate pagate, a meta' del periodo successivo
        LoanResult r = pricer.calculate(input(f, 0., 0., LocalDate.of(2027, 11, 17), 0.03));
        double paid = f.subList(0, 12).stream().mapToDouble(CashFlow::principal).sum();
        assertEquals(P - paid, r.outstandingPrincipal(), 1e-6);
        assertEquals(f.get(12).interest() * 15 / 30, r.analytics().accruedInterest(), 1e-6);
        assertEquals(228, r.analytics().flows().size());
    }

    // ------------------------------------------------------------------------
    // -- Tasso variabile
    // ------------------------------------------------------------------------

    /** Curva quotata non piatta alla data di erogazione. */
    private static DiscountCurve curve() {
        return YieldCurve.fromDiscountFactors(DISBURSEMENT, Currency.getInstance("EUR"),
                List.of(new CurveNode(365, Math.exp(-0.022)), new CurveNode(3650, Math.exp(-0.30)),
                        new CurveNode(9000, Math.exp(-0.034 * 9000 / 365.))));
    }

    private static List<CashFlow> estimated(List<CashFlow> flows, int fixed) {
        return IntStream.range(0, flows.size()).mapToObj(k -> {
            CashFlow cf = flows.get(k);
            return new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), cf.principal(), cf.interest(),
                    cf.outstandingBalance(), k < fixed ? CashFlowStatus.RECORDED : CashFlowStatus.ESTIMATED);
        }).toList();
    }

    private static FloatingCouponProjector.Terms terms(double spread, Double floor, Double cap) {
        return new FloatingCouponProjector.Terms(spread, floor, cap, 1, 2, DaycountBasis.EUR_30_360, Frequency.MONTHLY);
    }

    @Test
    void projectionAtTheContractRateGivesBackThePlan() {
        // floor = cap = tasso del piano: ogni rata si rifissa allo stesso tasso
        for (AmortizationSchedule type : List.of(AmortizationSchedule.SAS, AmortizationSchedule.SLP, AmortizationSchedule.IOL)) {
            List<CashFlow> plan = flows(type, null, 3);
            List<CashFlow> projected = FloatingCouponProjector.projectLoan(estimated(plan, 1), curve(), DISBURSEMENT,
                    terms(0.01, RATE, RATE), P, type == AmortizationSchedule.SAS);
            for (int k = 0; k < plan.size(); k++) {
                assertEquals(plan.get(k).principal(), projected.get(k).principal(), 1e-5, type + " " + k);
                assertEquals(plan.get(k).interest(), projected.get(k).interest(), 1e-5, type + " " + k);
                assertEquals(plan.get(k).outstandingBalance(), projected.get(k).outstandingBalance(), 1e-5, type + " " + k);
            }
        }
    }

    @Test
    void frenchPlanRecomputesTheInstallmentAtEveryReset() {
        List<CashFlow> plan = estimated(flows(AmortizationSchedule.SAS, null, 2), 5);
        List<CashFlow> projected = FloatingCouponProjector.projectLoan(plan, curve(), DISBURSEMENT, terms(0.01, null, null), P, true);
        assertEquals(plan.subList(0, 5), projected.subList(0, 5));   // gia' fissate: come sono
        assertEquals(P, projected.stream().mapToDouble(CashFlow::principal).sum(), 1e-6);
        assertEquals(0., projected.get(239).outstandingBalance(), 1e-6);
        // rata 100: annualita' sul residuo e sulle rate che restano, al suo tasso
        CashFlow cf = projected.get(100);
        double balance = projected.get(99).outstandingBalance();
        double i = cf.interest() / balance;
        assertEquals(balance * i / (1 - Math.pow(1 + i, -140)), cf.getTotalAmount(), 1e-6);
        assertTrue(Math.abs(projected.get(150).interest() / projected.get(149).outstandingBalance() - i) > 1e-6);
    }

    @Test
    void floatingLoanOnItsOwnCurveIsAtParWithoutRateRisk() {
        // act/360 come l'indice, spread zero, sconto sulla stessa curva
        List<PaymentPeriod> periods = builder.periods(DISBURSEMENT, null, MATURITY, Frequency.MONTHLY,
                BusinessDayConvention.UNADJUSTED, DaycountBasis.ACT_360, NO_HOLIDAYS);
        for (AmortizationSchedule type : List.of(AmortizationSchedule.SLP, AmortizationSchedule.IOL)) {
            List<CashFlow> plan = estimated(builder.cashFlows(P, RATE, type, periods, Frequency.MONTHLY, 0, DaycountBasis.ACT_360), 0);
            LoanInput atPlanRate = new LoanInput("TEST", DISBURSEMENT, P, DISBURSEMENT, RATE,
                    new CashFlowSchedule(plan, DaycountBasis.ACT_360, Frequency.MONTHLY, Compounding.COMPOUNDED),
                    0., Collections.nCopies(plan.size(), 0.), curve(), 0., 0.);
            LoanResult r = pricer.calculate(atPlanRate.projectedOn(
                    new FloatingCouponProjector.Terms(0., null, 1, 2, DaycountBasis.ACT_360, Frequency.MONTHLY), curve(), false));
            assertEquals(P, r.analytics().dirtyPrice(), 1e-6, type.toString());
            assertEquals(0., r.analytics().dv01(), 1e-3, type.toString());
            assertTrue(pricer.calculate(atPlanRate).analytics().dv01() < -100.);   // a tasso fermo: come un fisso
            assertEquals(pricer.taeg(atPlanRate), r.taeg(), 1e-12);
        }
    }

    @Test
    void startedPeriodWithoutFixingIsAnError() {
        List<CashFlow> plan = estimated(flows(AmortizationSchedule.IOL, null, 0), 0);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> FloatingCouponProjector.projectLoan(plan, curve(),
                DISBURSEMENT.plusDays(1), terms(0.01, null, null), P, false));
        assertTrue(e.getMessage().startsWith("Missing index fixing"), e.getMessage());
    }
}
