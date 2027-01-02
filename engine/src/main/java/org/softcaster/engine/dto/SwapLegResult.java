package org.softcaster.engine.dto;

import java.util.List;
import org.softcaster.engine.cashflow.CashFlow;

/**
 * Una gamba valutata, con importi positivi per chi la riceve.
 *
 * @param presentValue    valore attuale dei flussi futuri, rateo compreso
 * @param accruedInterest rateo maturato nei periodi non ancora pagati
 * @param annuity         valore attuale di un tasso del 100% sui flussi futuri
 *                        (nozionale x frazione d'anno x fattore di sconto)
 * @param parValue        tasso (gamba fissa) o spread (gamba variabile) in
 *                        decimale che, applicato a tutti i flussi futuri della
 *                        gamba a parita' di nozionali, azzera il valore dello swap; NaN se la gamba
 *                        non ha piu' flussi
 * @param projectionDv01  variazione del valore dello swap per +1 punto base
 *                        della sola curva di proiezione della gamba, con segno
 * @param flows           flussi futuri, con gli interessi proiettati
 * @param details         gli stessi flussi con fattore di sconto e valore attuale
 */
public record SwapLegResult(
        double presentValue,
        double accruedInterest,
        double annuity,
        double parValue,
        double projectionDv01,
        List<CashFlow> flows,
        List<CashFlowDetail> details) {

    public SwapLegResult {
        flows = List.copyOf(flows);
        details = List.copyOf(details);
    }
}
