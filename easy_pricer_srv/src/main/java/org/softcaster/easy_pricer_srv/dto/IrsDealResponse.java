package org.softcaster.easy_pricer_srv.dto;

import org.softcaster.easy_pricer_mds_core.dto.IrsPricingResponse;

/**
 * Swap registrato o modificato.
 *
 * @param side      lato della banca: BUY = paga la gamba 1 e riceve la gamba 2
 * @param upfront   importo iniziale pagato da chi compra
 * @param valuation valore per chi compra (per SELL cambiare segno); null se
 *                  mancano le curve
 */
public record IrsDealResponse(IrsDto swap, String side, double upfront, IrsPricingResponse valuation) {
}
