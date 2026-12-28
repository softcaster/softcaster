package org.softcaster.engine.dto;

import java.time.LocalDate;

/**
 * Risultato di SwapPricer nella valuta dello swap, per chi riceve la gamba 2 e
 * paga la gamba 1; per l'altra controparte tutto cambia segno.
 *
 * @param npv             valore gamba 2 - valore gamba 1, rateo compreso
 * @param accruedInterest rateo gamba 2 - rateo gamba 1 (gia' dentro npv)
 * @param dv01            variazione di npv per +1 punto base di tutte le curve
 * @param discountDv01    variazione per +1 punto base della sola curva di sconto
 */
public record SwapResult(
        String instrumentId,
        LocalDate valuationDate,
        SwapLegResult leg1,
        SwapLegResult leg2,
        double npv,
        double accruedInterest,
        double dv01,
        double discountDv01) implements PricingResult {
}
