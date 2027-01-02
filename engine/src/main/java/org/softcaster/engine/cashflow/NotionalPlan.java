package org.softcaster.engine.cashflow;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Nozionale per periodo di uno swap che si ammortizza. Il nozionale non si
 * scambia: nei flussi di una gamba principal e' 0 e outstandingBalance e' il
 * nozionale su cui matura l'interesse del periodo. Flussi in ordine di data.
 */
public final class NotionalPlan {

    private NotionalPlan() {
    }

    /**
     * Nozionali dal piano di un mutuo (LoanScheduleBuilder): il debito residuo
     * durante ogni periodo, cioe' prima della sua quota capitale.
     */
    public static List<CashFlow> fromLoan(List<CashFlow> installments) {
        return installments.stream().map(cf -> new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), 0.,
                cf.interest(), cf.outstandingBalance() + cf.principal(), cf.cashFlowStatus())).toList();
    }

    /**
     * Piano francese ricalcolato al tasso appena fissato per il periodo k: la
     * rata costante su nozionale e periodi che restano, come fa un mutuo
     * variabile. I periodi fino a k non cambiano; quelli iniziali senza quota
     * capitale (preammortamento) restano tali. L'interesse dei successivi segue
     * in proporzione il nuovo nozionale.
     *
     * @param rate tasso annuo in decimale
     */
    public static List<CashFlow> replan(List<CashFlow> flows, int k, double rate) {
        double balance = flows.get(k).outstandingBalance();
        int first = k;
        while (first + 1 < flows.size() && Math.abs(flows.get(first + 1).outstandingBalance() - balance) <= 1e-9 * balance) {
            first++;
        }
        List<PaymentPeriod> periods = flows.subList(first, flows.size()).stream()
                .map(cf -> new PaymentPeriod(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), 0.)).toList();
        List<CashFlow> plan = new FrenchAmortizationStrategy().generateCashFlows(balance, rate, periods, null);
        List<CashFlow> out = new ArrayList<>(flows.subList(0, first + 1));
        for (int j = first + 1; j < flows.size(); j++) {
            out.add(withNotional(flows.get(j), plan.get(j - first - 1).outstandingBalance()));
        }
        return out;
    }

    /**
     * Flussi dell'altra gamba sugli stessi nozionali: ogni periodo prende
     * quello in vigore al suo inizio.
     */
    public static List<CashFlow> follow(List<CashFlow> flows, List<CashFlow> plan) {
        return flows.stream().map(cf -> withNotional(cf, notionalAt(plan, cf.accrualStart()))).toList();
    }

    /**
     * Nozionale in vigore a una data: quello dell'ultimo periodo gia' iniziato
     * (il primo, prima della decorrenza).
     */
    public static double notionalAt(List<CashFlow> plan, LocalDate date) {
        double notional = plan.get(0).outstandingBalance();
        for (CashFlow cf : plan) {
            if (cf.accrualStart().isAfter(date)) {
                break;
            }
            notional = cf.outstandingBalance();
        }
        return notional;
    }

    private static CashFlow withNotional(CashFlow cf, double notional) {
        double old = cf.outstandingBalance();
        double interest = old == notional || old == 0. ? cf.interest() : cf.interest() * notional / old;
        return new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), cf.principal(), interest, notional,
                cf.cashFlowStatus());
    }
}