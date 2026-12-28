package org.softcaster.engine.dto;

import java.time.LocalDate;
import java.util.Objects;
import org.softcaster.engine.curve.DiscountCurve;

/**
 * Interest rate swap per SwapPricer: due gambe nella stessa valuta, fisse o
 * variabili (ognuna con la sua curva di proiezione), e la curva di sconto.
 * Chi valuta riceve la gamba 2 e paga la gamba 1.
 */
public record SwapInput(
        String instrumentId,
        LocalDate valuationDate,
        SwapLegInput leg1,
        SwapLegInput leg2,
        DiscountCurve discountCurve) implements PricingInput {

    public SwapInput {
        Objects.requireNonNull(valuationDate, "valuationDate");
        Objects.requireNonNull(leg1, "leg1");
        Objects.requireNonNull(leg2, "leg2");
        Objects.requireNonNull(discountCurve, "discountCurve");
    }
}
