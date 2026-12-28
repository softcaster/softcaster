package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;
import org.softcaster.core.data.CashFlowItem;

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
        double interest,
        String status) {

    public static IrsCashFlowDto of(CashFlowItem item) {
        return new IrsCashFlowDto(item.getLegType().getCode(), item.getStartDate().toLocalDate(),
                item.getEnddate().toLocalDate(), item.getPaymentDate().toLocalDate(), item.getInterest(),
                item.getCashFlowStatus().getDescription());
    }
}
