package org.softcaster.engine.curve;

import java.time.LocalDate;
import java.util.List;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

class FloatingCouponProjectorTest {

    private static final FloatingCouponProjector.Terms TERMS = new FloatingCouponProjector.Terms(0.0075, null, 6, 2,
            DaycountBasis.ACT_360, Frequency.SEMI_ANNUAL);
    private static final BiFunction<LocalDate, Integer, LocalDate> DAYS = (d, n) -> d.plusDays(n);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);

    private static CashFlow flow(String start, String end, double interest, CashFlowStatus status) {
        return new CashFlow(LocalDate.parse(start), LocalDate.parse(end), LocalDate.parse(end), 0., interest, 100., status);
    }

    @Test
    void lastCouponRepeatsTheRateNotTheAmount() {
        CashFlow paid = flow("2026-04-15", "2026-10-15", 1.5935, CashFlowStatus.PAID);
        CashFlow running = flow("2026-10-15", "2027-04-15", 3.655 * 182 / 360, CashFlowStatus.RECORDED);
        CashFlow next = flow("2027-04-15", "2027-10-15", 9., CashFlowStatus.ESTIMATED);
        List<CashFlow> out = FloatingCouponProjector.repeatLastCoupon(List.of(next, running, paid), TODAY, TERMS, 100., DAYS);
        assertEquals(3.655 * 183 / 360, out.get(0).interest(), 1e-12);
        assertSame(running, out.get(1));
        assertSame(paid, out.get(2));
        assertEquals(0.03655, FloatingCouponProjector.lastCouponRate(List.of(next, running, paid), TODAY, TERMS, 100., DAYS), 1e-12);
    }

    @Test
    void currentIndexMovesOnlyTheCouponsNotFixedYet() {
        CashFlow running = flow("2026-10-15", "2027-04-15", 3.655 * 182 / 360, CashFlowStatus.RECORDED);
        CashFlow next = flow("2027-04-15", "2027-10-15", 9., CashFlowStatus.ESTIMATED);
        List<CashFlow> out = FloatingCouponProjector.atIndexRate(List.of(running, next), 0.03162, TODAY, TERMS, 100., DAYS);
        assertSame(running, out.get(0));
        assertEquals(3.912 * 183 / 360, out.get(1).interest(), 1e-12);

        FloatingCouponProjector.Terms floored = new FloatingCouponProjector.Terms(0.0075, 0., 6, 2, DaycountBasis.ACT_360, Frequency.SEMI_ANNUAL);
        assertEquals(0., FloatingCouponProjector.atIndexRate(List.of(next), -0.02, TODAY, floored, 100., DAYS).get(0).interest(), 0.);
    }

    @Test
    void withoutFixedCouponsThereIsNothingToRepeat() {
        CashFlow next = flow("2027-04-15", "2027-10-15", 9., CashFlowStatus.ESTIMATED);
        assertThrows(IllegalArgumentException.class,
                () -> FloatingCouponProjector.repeatLastCoupon(List.of(next), TODAY, TERMS, 100., DAYS));
    }
}