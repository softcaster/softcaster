package org.softcaster.engine.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.dto.BondFutureHedge;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.DeliverableAnalysis;
import org.softcaster.engine.dto.XRBForwardResult;
import org.softcaster.engine.dto.XRBInput;
import org.softcaster.engine.dto.XRBResult;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;
import org.softcaster.engine.enums.YieldConvention;

/**
 * YieldConvention di XRBPricer e copertura DV01 con un bond future.
 */
class BondFutureHedgeTest {

    private static final LocalDate VALUATION = LocalDate.of(2026, 12, 9);
    private static final double BP = 0.0001;

    /** BTP 3,5% semestrale, scadenza 1/6/2036. */
    private static CashFlowSchedule btp() {
        List<CashFlow> flows = new ArrayList<>();
        LocalDate start = LocalDate.of(2026, 6, 1);
        while (start.isBefore(LocalDate.of(2036, 6, 1))) {
            LocalDate end = start.plusMonths(6);
            double principal = end.equals(LocalDate.of(2036, 6, 1)) ? 100. : 0.;
            flows.add(new CashFlow(start, end, end, principal, 1.75, 100., null));
            start = end;
        }
        return new CashFlowSchedule(flows, DaycountBasis.ACT_ACT_ICMA, Frequency.SEMI_ANNUAL, Compounding.COMPOUNDED);
    }

    @Test
    void annualIsDefaultAndUnchanged() {
        XRBPricer pricer = new XRBPricer();
        XRBResult legacy = pricer.calculate(new XRBInput("BTP", VALUATION, 101.5, btp()));
        XRBResult annual = pricer.calculate(new XRBInput("BTP", VALUATION, 101.5, btp(), YieldConvention.ANNUAL));
        assertEquals(legacy.analytics().yield(), annual.analytics().yield(), 0.0);
        assertEquals(legacy.analytics().dv01(), annual.analytics().dv01(), 0.0);
    }

    @Test
    void couponFrequencyIsSemiAnnualAndDv01IsPriceSensitivity() {
        XRBPricer pricer = new XRBPricer();
        CashFlowSchedule s = btp();
        XRBResult annual = pricer.calculate(new XRBInput("BTP", VALUATION, 101.5, s, YieldConvention.ANNUAL));
        XRBResult semi = pricer.calculate(new XRBInput("BTP", VALUATION, 101.5, s, YieldConvention.COUPON_FREQUENCY));

        double ya = annual.analytics().yield();
        double ys = semi.analytics().yield();
        assertEquals(1 + ya, Math.pow(1 + ys / 2, 2), 1e-12);
        assertEquals((1 + ya) / (1 + ys / 2),
                semi.analytics().modifiedDuration() / annual.analytics().modifiedDuration(), 1e-9);

        // DV01 semestrale = -dP/dy_s per 1 bp, riprezzando con il yield semestrale spostato
        double up = CashFlowHelper.calculatePrice(s.flows(), CashFlowHelper.toAnnualYield(ys + BP, 2),
                VALUATION, s.daycount(), s.compounding(), s.frequency());
        double down = CashFlowHelper.calculatePrice(s.flows(), CashFlowHelper.toAnnualYield(ys - BP, 2),
                VALUATION, s.daycount(), s.compounding(), s.frequency());
        assertEquals((down - up) / 2, semi.analytics().dv01(), 1e-6);
    }

    @Test
    void hedgeMontrealConvention() {
        // CTD: DV01 0.08, CF 0.8 -> DV01 del future 0.10 per 100
        DeliverableAnalysis ctd = new DeliverableAnalysis("CTD", 0.8, 100., 0.03, 8., 0.08,
                0., 0., 0., 100., 125., null, null, null);
        XRBForwardResult fut = new XRBForwardResult("MBTP", VALUATION, VALUATION.plusMonths(3),
                125., 0.02, "CTD", List.of(ctd));

        BondFutureHedge h = fut.hedge(0.09, 10_000_000., 25_000.);
        assertEquals(0.10, h.futureDv01(), 1e-12);
        assertEquals(0.9, h.hedgeRatio(), 1e-12);
        assertEquals(9_000., h.positionDv01(), 1e-9);
        assertEquals(25., h.contractDv01(), 1e-9);
        assertEquals(360., h.exactContracts(), 1e-9);
        assertEquals(360L, h.contracts());
        assertEquals(0., h.residualDv01(), 1e-9);

        // posizione corta: contratti da comprare, residuo dall'arrotondamento
        BondFutureHedge s = fut.hedge(0.09, -1_010_000., 25_000.);
        assertEquals(-36.36, s.exactContracts(), 1e-9);
        assertEquals(-36L, s.contracts());
        assertEquals(-909. + 36 * 25., s.residualDv01(), 1e-9);
    }
}
