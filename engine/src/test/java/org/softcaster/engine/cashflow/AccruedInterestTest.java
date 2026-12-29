package org.softcaster.engine.cashflow;

import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

class AccruedInterestTest {

    private static final LocalDate START = LocalDate.of(2026, 10, 15);
    private static final LocalDate END = LocalDate.of(2027, 4, 15);

    private static double accrued(double coupon, DaycountBasis daycount, LocalDate date) {
        List<CashFlow> flows = List.of(new CashFlow(START, END, END, 100., coupon, 0., CashFlowStatus.RECORDED));
        return CashFlowHelper.calculateAccruedInterest(flows, date, daycount, Frequency.SEMI_ANNUAL);
    }

    @Test
    void cctAccruesRateOnActualDaysOver360() {
        double coupon = 3.655 * DaycountBasis.ACT_360.calculate(START, END, Frequency.SEMI_ANNUAL);
        assertEquals(3.655 * 182 / 360, coupon, 1e-12);
        assertEquals(3.655 * 77 / 360, accrued(coupon, DaycountBasis.ACT_360, LocalDate.of(2026, 12, 31)), 1e-12);
        // il giorno prima dello stacco il rateo non supera mai la cedola
        assertEquals(coupon * 181 / 182, accrued(coupon, DaycountBasis.ACT_360, END.minusDays(1)), 1e-12);
    }

    @Test
    void btpAccruesShareOfTheCoupon() {
        assertEquals(1.85 * 77 / 182, accrued(1.85, DaycountBasis.ACT_ACT_ICMA, LocalDate.of(2026, 12, 31)), 1e-12);
    }

    @Test
    void noAccrualOutsideThePeriod() {
        assertEquals(0., accrued(1.85, DaycountBasis.ACT_360, START), 0.);
        assertEquals(0., accrued(1.85, DaycountBasis.ACT_360, END), 0.);
    }
}