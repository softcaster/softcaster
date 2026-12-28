package org.softcaster.engine.dto;

import java.util.Objects;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.FloatingCouponProjector;

/**
 * Una gamba dello swap per SwapPricer.
 *
 * @param notional        nozionale (non si scambia)
 * @param schedule        flussi della gamba: solo interessi, principal = 0. Per
 *                        una gamba variabile gli ESTIMATED si ricalcolano
 *                        sulla curva di proiezione
 * @param fixedRate       tasso in decimale di una gamba fissa (ignorato se
 *                        variabile)
 * @param floatingTerms   spread e durata dell'indice; null = gamba fissa
 * @param projectionCurve curva di proiezione dell'indice; null = gamba fissa
 */
public record SwapLegInput(
        double notional,
        CashFlowSchedule schedule,
        double fixedRate,
        FloatingCouponProjector.Terms floatingTerms,
        DiscountCurve projectionCurve) {

    public SwapLegInput {
        Objects.requireNonNull(schedule, "schedule");
        if (notional <= 0) {
            throw new IllegalArgumentException("notional must be > 0");
        }
        if ((floatingTerms == null) != (projectionCurve == null)) {
            throw new IllegalArgumentException("A floating leg needs both its terms and a projection curve");
        }
    }

    public static SwapLegInput fixed(double notional, CashFlowSchedule schedule, double rate) {
        return new SwapLegInput(notional, schedule, rate, null, null);
    }

    public static SwapLegInput floating(double notional, CashFlowSchedule schedule,
            FloatingCouponProjector.Terms terms, DiscountCurve projectionCurve) {
        return new SwapLegInput(notional, schedule, 0.,
                Objects.requireNonNull(terms, "terms"), Objects.requireNonNull(projectionCurve, "projectionCurve"));
    }

    public boolean isFloating() {
        return floatingTerms != null;
    }
}
