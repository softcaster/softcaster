package org.softcaster.engine.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.cashflow.BackwardScheduleGenerator;
import org.softcaster.engine.cashflow.BulletAmortizationStrategy;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.cashflow.PaymentPeriod;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.DeliverableAnalysis;
import org.softcaster.engine.dto.DeliverableBond;
import org.softcaster.engine.dto.DeliveryOptionResult;
import org.softcaster.engine.dto.XRBForwardInput;
import org.softcaster.engine.dto.XRBForwardResult;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

/**
 * Opzione di qualita' di un bond future a consegna fisica (paniere tipo ZF, marzo 2027).
 */
class DeliveryOptionTest {

    private static final LocalDate VALUATION = LocalDate.of(2026, 12, 14);
    private static final LocalDate DELIVERY = LocalDate.of(2027, 4, 5);
    private static final double BP = 0.0001;

    private final XRBForwardPricer pricer = new XRBForwardPricer();

    /** Treasury note semestrale con cedole a fine mese. */
    private static CashFlowSchedule note(double coupon, LocalDate issue, LocalDate maturity) {
        List<PaymentPeriod> periods = new BackwardScheduleGenerator().generate(issue, maturity, Frequency.SEMI_ANNUAL,
                BusinessDayConvention.FORWARD, DaycountBasis.ACT_ACT_ICMA, null, true);
        return new CashFlowSchedule(new BulletAmortizationStrategy().generateCashFlows(100, coupon, periods,
                DaycountBasis.ACT_ACT_ICMA), DaycountBasis.ACT_ACT_ICMA, Frequency.SEMI_ANNUAL, Compounding.COMPOUNDED);
    }

    /** CTD 4,125% mag-2031 (durata minore) e 5% set-2031 (durata maggiore). */
    private static DeliverableBond may31(double cf) {
        return new DeliverableBond("MAY31", note(0.04125, LocalDate.of(2026, 5, 31), LocalDate.of(2031, 5, 31)), 97.63, cf);
    }

    private static DeliverableBond sep31(double cf) {
        return new DeliverableBond("SEP31", note(0.05, LocalDate.of(2026, 9, 30), LocalDate.of(2031, 9, 30)), 101.16, cf);
    }

    private static XRBForwardInput input(Double quoted, DeliverableBond... bonds) {
        return new XRBForwardInput("ZFH7", VALUATION, DELIVERY, flat(0.043), DaycountBasis.ACT_360, List.of(bonds), quoted);
    }

    private DeliveryOptionResult option(XRBForwardInput in, double vol) {
        return pricer.deliveryOption(in, pricer.calculate(in), vol);
    }

    @Test
    void zeroVolatilityHasNoOptionValue() {
        XRBForwardInput in = input(104.73, may31(0.9317), sep31(0.9611));
        XRBForwardResult base = pricer.calculate(in);
        DeliveryOptionResult r = pricer.deliveryOption(in, base, 0.0);
        assertEquals(0.0, r.optionValue(), 1e-12);
        assertEquals(r.theoreticalNoOption(), r.optionAdjustedPrice(), 1e-12);
        assertEquals(104.73 - r.optionAdjustedPrice(), r.optionAdjustedBasis(), 1e-12);
        assertEquals(1.0, probability(r, base.ctdIsin()), 1e-12);
        assertEquals(1.0, r.dv01Ratio(), 1e-9);
    }

    @Test
    void singleBondBasketHasNoOptionValue() {
        DeliveryOptionResult r = option(input(null, may31(0.9317)), 0.009);
        assertEquals(0.0, r.optionValue(), 1e-9);
        assertEquals(1.0, probability(r, "MAY31"), 1e-12);
        assertEquals(1.0, r.dv01Ratio(), 1e-3);
    }

    @Test
    void optionGrowsWithVolatilityAndProbabilitiesSumToOne() {
        XRBForwardInput in = input(null, may31(0.9317), sep31(0.9611));
        DeliveryOptionResult low = option(in, 0.005);
        DeliveryOptionResult high = option(in, 0.012);
        assertTrue(low.optionValue() >= 0);
        assertTrue(high.optionValue() > low.optionValue());
        for (DeliveryOptionResult r : List.of(low, high)) {
            assertEquals(1.0, r.ctdProbabilities().stream().mapToDouble(DeliveryOptionResult.CtdProbability::probability).sum(), 1e-12);
            assertEquals(r.theoreticalNoOption() - r.optionValue(), r.optionAdjustedPrice(), 1e-12);
        }
        assertTrue(probability(high, "SEP31") > probability(low, "SEP31"));
    }

    @Test
    void atTheCrossingMatchesLinearApproximation() {
        // CF del secondo titolo scelto in modo che i due prezzi teorici coincidano: alla consegna
        // il CTD dipende dal segno di D. Con prezzi lineari F_i = a - b_i D (b_2 > b_1):
        // opzione = (b_2 - b_1) * sd / sqrt(2 pi)
        XRBForwardInput first = input(null, may31(0.9317), sep31(0.9611));
        List<DeliverableAnalysis> a = pricer.calculate(first).deliverables();
        double cf2 = 0.9611 * a.get(1).theoreticalPrice() / a.get(0).theoreticalPrice();
        XRBForwardInput in = input(null, may31(0.9317), sep31(cf2));
        XRBForwardResult base = pricer.calculate(in);
        assertEquals(base.deliverables().get(0).theoreticalPrice(), base.deliverables().get(1).theoreticalPrice(), 1e-9);

        double vol = 0.009;
        DeliveryOptionResult r = pricer.deliveryOption(in, base, vol);
        double sd = vol * Math.sqrt(r.horizonYears());
        double b1 = forwardDv01(base.deliverables().get(0), in.deliverables().get(0)) / BP;
        double b2 = forwardDv01(base.deliverables().get(1), in.deliverables().get(1)) / BP;
        double linear = Math.abs(b2 - b1) * sd / Math.sqrt(2 * Math.PI);
        assertEquals(linear, r.optionValue(), linear * 0.05);
        assertEquals(0.5, probability(r, "MAY31"), 0.02);
    }

    /** DV01 a termine / CF, stesso spostamento in convenzione semestrale del modello. */
    private static double forwardDv01(DeliverableAnalysis a, DeliverableBond d) {
        CashFlowSchedule s = d.schedule();
        double annual = CashFlowHelper.calculateYtm(s.flows(), a.forwardCleanPrice(), DELIVERY,
                s.daycount(), s.compounding(), s.frequency());
        double y = CashFlowHelper.toConventionYield(annual, 2);
        double up = CashFlowHelper.calculatePrice(s.flows(), CashFlowHelper.toAnnualYield(y + BP, 2),
                DELIVERY, s.daycount(), s.compounding(), s.frequency());
        double down = CashFlowHelper.calculatePrice(s.flows(), CashFlowHelper.toAnnualYield(y - BP, 2),
                DELIVERY, s.daycount(), s.compounding(), s.frequency());
        return (down - up) / 2 / d.conversionFactor();
    }

    private static double probability(DeliveryOptionResult r, String isin) {
        return r.ctdProbabilities().stream().filter(p -> p.isin().equals(isin)).findFirst().orElseThrow().probability();
    }

    private static DiscountCurve flat(double rate) {
        return new DiscountCurve() {
            @Override
            public LocalDate getValuationDate() {
                return VALUATION;
            }

            @Override
            public Currency getCurrency() {
                return null;
            }

            @Override
            public int[] getBucketYears() {
                return new int[0];
            }

            @Override
            public double getDiscountFactor(LocalDate date) {
                return Math.exp(-rate * ChronoUnit.DAYS.between(VALUATION, date) / 365.0);
            }
        };
    }
}
