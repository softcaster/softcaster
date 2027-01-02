package org.softcaster.engine.dto;

import java.time.LocalDate;
import java.util.Objects;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.enums.LegType;

/**
 * Interest rate swap per SwapPricer: due gambe nella stessa valuta, fisse o
 * variabili (ognuna con la sua curva di proiezione), e la curva di sconto.
 * Chi valuta riceve la gamba 2 e paga la gamba 1.
 *
 * @param replannedLeg gamba variabile il cui piano francese del nozionale si
 *                     ricalcola a ogni fixing (l'altra gamba la segue); null =
 *                     nozionali gia' noti, quelli dei flussi
 */
public record SwapInput(
        String instrumentId,
        LocalDate valuationDate,
        SwapLegInput leg1,
        SwapLegInput leg2,
        DiscountCurve discountCurve,
        LegType replannedLeg) implements PricingInput {

    public SwapInput {
        Objects.requireNonNull(valuationDate, "valuationDate");
        Objects.requireNonNull(leg1, "leg1");
        Objects.requireNonNull(leg2, "leg2");
        Objects.requireNonNull(discountCurve, "discountCurve");
        if (replannedLeg != null && !(replannedLeg == LegType.LEG_1 ? leg1 : leg2).isFloating()) {
            throw new IllegalArgumentException("Only a floating leg can have its notional plan recomputed");
        }
    }

    /**
     * Nozionali noti.
     */
    public SwapInput(String instrumentId, LocalDate valuationDate, SwapLegInput leg1, SwapLegInput leg2,
            DiscountCurve discountCurve) {
        this(instrumentId, valuationDate, leg1, leg2, discountCurve, null);
    }
}
