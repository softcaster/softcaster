package org.softcaster.engine.analytics;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

class FRBPricerTest {

    private static final double INDEX = 0.0319;
    private static final double SPREAD = 0.0075;
    private static final Frequency FREQ = Frequency.SEMI_ANNUAL;
    private static final LocalDate START = LocalDate.of(2026, 10, 15);

    private final FRBPricer pricer = new FRBPricer();

    /** 8 cedole semestrali; la prima al tasso indicato, le altre a indice + spread. */
    private static List<CashFlow> flows(DaycountBasis daycount, double firstRate) {
        List<CashFlow> flows = new ArrayList<>();
        for (int k = 0; k < 8; k++) {
            LocalDate from = START.plusMonths(6L * k);
            LocalDate to = START.plusMonths(6L * (k + 1));
            double rate = k == 0 ? firstRate : INDEX + SPREAD;
            flows.add(new CashFlow(from, to, to, k == 7 ? 100. : 0.,
                    100. * rate * daycount.calculate(from, to, FREQ), k == 7 ? 0. : 100., CashFlowStatus.ESTIMATED));
        }
        return flows;
    }

    @Test
    void atParOnACouponDateTheMarginIsTheSpread() {
        for (DaycountBasis daycount : List.of(DaycountBasis.ACT_360, DaycountBasis.ACT_ACT_ICMA)) {
            double margin = pricer.calculateDiscountMargin(flows(daycount, INDEX + SPREAD), 100., START, daycount,
                    FREQ, INDEX, SPREAD);
            assertEquals(SPREAD, margin, 1e-9, daycount.getCode());
        }
    }

    /** CCT-eu ott 2030 a 100,88 il 31/12/2026: 47,70 bp, valore calcolato a parte con la formula di mercato. */
    @Test
    void marginBetweenCouponDates() {
        double margin = pricer.calculateDiscountMargin(flows(DaycountBasis.ACT_360, 0.03655), 100.88,
                LocalDate.of(2026, 12, 31), DaycountBasis.ACT_360, FREQ, 0.0319063551704, SPREAD);
        assertEquals(47.70e-4, margin, 0.01e-4);
    }

    @Test
    void cheaperBondHasHigherMargin() {
        List<CashFlow> flows = flows(DaycountBasis.ACT_360, INDEX + SPREAD);
        double rich = pricer.calculateDiscountMargin(flows, 101., START, DaycountBasis.ACT_360, FREQ, INDEX, SPREAD);
        double cheap = pricer.calculateDiscountMargin(flows, 99., START, DaycountBasis.ACT_360, FREQ, INDEX, SPREAD);
        assertEquals(true, rich < SPREAD && cheap > SPREAD);
    }
}