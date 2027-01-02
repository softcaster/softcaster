package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.IrsMasterData;

/**
 * Flusso salvato di uno swap (cash_flow_item). Per i periodi stimati
 * l'interesse e' quello all'ultimo tasso fissato (0 se nessuno): la proiezione
 * sulla curva e' nella valutazione.
 */
public record IrsCashFlowDto(
        String leg,
        LocalDate startDate,
        LocalDate endDate,
        LocalDate paymentDate,
        double notional,
        double interest,
        String status) {

    public static IrsCashFlowDto of(IrsMasterData irs, CashFlowItem item) {
        return new IrsCashFlowDto(item.getLegType().getCode(), item.getStartDate().toLocalDate(),
                item.getEnddate().toLocalDate(), item.getPaymentDate().toLocalDate(), irs.notional(item), item.getInterest(),
                item.getCashFlowStatus().getDescription());
    }
}
