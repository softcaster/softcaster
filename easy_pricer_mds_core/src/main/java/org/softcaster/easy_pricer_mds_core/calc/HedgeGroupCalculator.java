package org.softcaster.easy_pricer_mds_core.calc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.hibernate.Hibernate;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.FltLoanMasterData;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.core.data.LoanMasterData;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.dto.HedgeGroupPricingResponse;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.NotionalPlan;
import org.softcaster.engine.dto.LoanResult;
import org.softcaster.engine.dto.SwapResult;
import org.softcaster.engine.enums.LegType;

/**
 * Gruppo di copertura: piu' mutui coperti da uno swap. Somma le valutazioni di
 * LoanCalculator e IrsCalculator, ognuna con il segno e la dimensione della
 * posizione, e segnala dove la copertura non torna. Non corregge e non genera
 * nulla.
 *
 * Creato come @Bean in MdsCoreAutoConfiguration.
 */
public class HedgeGroupCalculator {

    /**
     * Residuo oltre il quale si avvisa: DV01 rispetto a quello senza swap,
     * capitale a tasso variabile rispetto al nozionale dello swap.
     */
    public static final double RESIDUAL_LIMIT = 0.10;

    /**
     * Scarto fra il piano dei contratti e quello dello swap oltre il quale si
     * avvisa, rispetto al nozionale dello swap.
     */
    public static final double PLAN_LIMIT = 0.01;

    private final LoanCalculator loanCalculator;
    private final IrsCalculator irsCalculator;
    private final MarketDataService marketDataService;

    public HedgeGroupCalculator(LoanCalculator loanCalculator, IrsCalculator irsCalculator, MarketDataService marketDataService) {
        this.loanCalculator = Objects.requireNonNull(loanCalculator);
        this.irsCalculator = Objects.requireNonNull(irsCalculator);
        this.marketDataService = Objects.requireNonNull(marketDataService);
    }

    /**
     * Mutuo coperto.
     *
     * @param quantity quantita' netta in posizione (debito residuo): > 0 la banca
     *                 presta, < 0 prende a prestito, 0 nessuna posizione
     * @param share    quota coperta, punti percentuali
     */
    public record HedgedLoan(LoanMasterData loan, double quantity, double share) {
    }

    /**
     * Capitale nel tempo, con il segno della posizione: principals ha quello di
     * ogni periodo (in outstandingBalance).
     */
    private record Exposure(boolean floating, double factor, List<CashFlow> principals) {

        double at(LocalDate date) {
            return principals.stream().filter(cf -> !cf.accrualStart().isAfter(date) && cf.accrualEnd().isAfter(date))
                    .mapToDouble(cf -> factor * cf.outstandingBalance()).sum();
        }
    }

    /**
     * @param swapQuantity contratti netti in posizione: > 0 la banca paga la gamba
     *                     1 e riceve la gamba 2, 0 nessuna posizione
     */
    public HedgeGroupPricingResponse valuation(List<HedgedLoan> loans, IrsMasterData irs, double swapQuantity) {
        LocalDate date = marketDataService.getOfficialDate();
        HedgeGroupPricingResponse response = new HedgeGroupPricingResponse();
        response.valuationDate = date;
        response.currency = irs.getCurrency().getIsoCode();
        Map<LocalDate, double[]> flows = new TreeMap<>(); // capitale, interessi, swap

        List<Exposure> exposures = new ArrayList<>();
        for (HedgedLoan hedged : loans) {
            exposures.add(addLoan(response, flows, hedged, date));
            checkTerms(response.warnings, hedged, irs, date);
        }

        SwapResult swap = irsCalculator.valuation(irsCalculator.getSwapInput(irs, date, null, null, null));
        List<CashFlow> swapPlan = swap.leg1().flows();
        double notional = swapPlan.isEmpty() ? irs.getNotional() : swapPlan.get(0).outstandingBalance();
        response.swapNotional = swapQuantity * notional;
        // uno swap che deve ancora partire copre il capitale da quel giorno: fino ad allora il tasso e' gia' noto
        if (swapQuantity != 0. && !swapPlan.isEmpty() && swapPlan.get(0).accrualStart().isAfter(date)) {
            LocalDate start = swapPlan.get(0).accrualStart();
            response.floatingBefore = exposures.stream().filter(Exposure::floating).mapToDouble(e -> e.at(start)).sum();
        }
        double swapValue = swapQuantity * swap.npv();
        double swapDv01 = swapQuantity * swap.dv01();
        response.swap = new HedgeGroupPricingResponse.Contract(irs.getCode(), irs.getDescription(), "SWAP",
                response.swapNotional, 100., swapValue, swapDv01);
        response.valueAfter = response.valueBefore + swapValue;
        response.dv01After = response.dv01Before + swapDv01;
        response.floatingAfter = response.floatingBefore + response.swapNotional
                * ((irs.isFloating(LegType.LEG_2) ? 1 : 0) - (irs.isFloating(LegType.LEG_1) ? 1 : 0));
        if (Math.abs(swap.dv01()) > 1e-9) {
            response.neutralNotional = -response.dv01Before / swap.dv01() * notional;
        }
        addSwapFlows(flows, swap.leg1().flows(), -swapQuantity);
        addSwapFlows(flows, swap.leg2().flows(), swapQuantity);

        LocalDate nextYear = date.plusYears(1);
        flows.forEach((payment, f) -> {
            response.flows.add(new HedgeGroupPricingResponse.Flow(payment, f[0], f[1], f[2], f[0] + f[1] + f[2]));
            response.marginToMaturity += f[1] + f[2];
            if (!payment.isAfter(nextYear)) {
                response.marginNextYear += f[1] + f[2];
            }
        });
        checkSwap(response, irs, swapQuantity, date);
        checkPlans(response, exposures, irs, swap, swapQuantity, date);
        return response;
    }

    private Exposure addLoan(HedgeGroupPricingResponse response, Map<LocalDate, double[]> flows, HedgedLoan hedged, LocalDate date) {
        LoanMasterData loan = hedged.loan();
        LoanResult r = loanCalculator.valuation(loanCalculator.getLoanInput(loan, LoanCalculator.fromItems(loan), date,
                null, null, null));
        // il mutuo si valuta per intero: la posizione ne detiene quantita' / residuo
        double factor = r.outstandingPrincipal() > 0.
                ? hedged.quantity() / LoanCalculator.outstandingInPosition(loan) * hedged.share() / 100. : 0.;
        double principal = factor * r.outstandingPrincipal();
        double value = factor * r.analytics().dirtyPrice();
        double dv01 = factor * r.analytics().dv01();
        boolean floating = floating(loan) != null;
        response.contracts.add(new HedgeGroupPricingResponse.Contract(loan.getCode(), loan.getDescription(),
                floating ? "FLOATING" : "FIXED", principal, hedged.share(), value, dv01));
        response.valueBefore += value;
        response.dv01Before += dv01;
        if (floating) {
            response.floatingBefore += principal;
        }
        if (factor != 0.) {
            for (CashFlow cf : r.futureFlows()) {
                double[] f = flows.computeIfAbsent(cf.paymentDate(), d -> new double[3]);
                f[0] += factor * cf.principal();
                f[1] += factor * cf.interest();
            }
        }
        return new Exposure(floating, factor, NotionalPlan.fromLoan(r.futureFlows()));
    }

    private static void addSwapFlows(Map<LocalDate, double[]> flows, List<CashFlow> legFlows, double quantity) {
        if (quantity != 0.) {
            legFlows.forEach(cf -> flows.computeIfAbsent(cf.paymentDate(), d -> new double[3])[2] += quantity * cf.interest());
        }
    }

    // ------------------------------------------------------------------------
    // -- Avvisi
    // ------------------------------------------------------------------------

    private static FltLoanMasterData floating(LoanMasterData loan) {
        return Hibernate.unproxy(loan) instanceof FltLoanMasterData flt ? flt : null;
    }

    private static void checkTerms(List<String> warnings, HedgedLoan hedged, IrsMasterData irs, LocalDate date) {
        LoanMasterData loan = hedged.loan();
        String code = loan.getCode();
        LocalDate maturity = loan.getMaturityDate().toLocalDate();
        if (hedged.quantity() == 0.) {
            warnings.add(code + (maturity.isAfter(date) ? " has no open position (not executed yet, cancelled or repaid)"
                    : " matured on " + maturity) + ": it counts as zero");
            return;
        }
        LocalDate swapMaturity = irs.getMaturityDate().toLocalDate();
        if (!maturity.equals(swapMaturity)) {
            warnings.add(code + " matures on " + maturity + ", the swap on " + swapMaturity);
        }
        FltLoanMasterData flt = floating(loan);
        if (flt != null) {
            checkFloatingTerms(warnings, flt, irs, date);
        }
    }

    private static void checkFloatingTerms(List<String> warnings, FltLoanMasterData loan, IrsMasterData irs, LocalDate date) {
        FloatingRateTerms terms = loan.getFloatingTerms();
        if (terms.getFloor() != null || terms.getCap() != null) {
            warnings.add(loan.getCode() + " has a " + (terms.getFloor() == null ? "cap" : terms.getCap() == null ? "floor" : "floor and a cap")
                    + " that the swap does not have: when it applies the swap no longer offsets the loan");
        }
        LegType leg = null;
        for (LegType l : LegType.values()) {
            if (irs.isFloating(l) && sameIndex(terms, irs.floatingTerms(l))) {
                leg = l;
            }
        }
        if (leg == null) {
            warnings.add(loan.getCode() + " pays " + indexName(terms) + ", which no leg of the swap pays");
            return;
        }
        LocalDate end = loan.getMaturityDate().before(irs.getMaturityDate())
                ? loan.getMaturityDate().toLocalDate() : irs.getMaturityDate().toLocalDate();
        boolean sameDates = resets(loan.getCashFlows(), date, end).equals(resets(irs.cashFlows(leg), date, end));
        if (!sameDates || lag(terms) != lag(irs.floatingTerms(leg))) {
            warnings.add(loan.getCode() + " and the swap fix " + indexName(terms) + " on different dates");
        }
    }

    /**
     * Inizio dei periodi non ancora cominciati, fino a end escluso.
     */
    private static Set<LocalDate> resets(java.util.Collection<org.softcaster.core.data.CashFlowItem> items, LocalDate date, LocalDate end) {
        return items.stream().map(i -> i.getStartDate().toLocalDate())
                .filter(d -> d.isAfter(date) && d.isBefore(end)).collect(Collectors.toSet());
    }

    private static int lag(FloatingRateTerms terms) {
        return terms.getFixingLagDays() == null ? 0 : terms.getFixingLagDays();
    }

    private static boolean sameIndex(FloatingRateTerms a, FloatingRateTerms b) {
        return indexName(a).equals(indexName(b));
    }

    private static String indexName(FloatingRateTerms terms) {
        RefRateIndex index = terms.getProjectionIndex();
        return index.getCode() + " " + index.getTenor().getCode();
    }

    /**
     * Capitale dei contratti e nozionale dello swap periodo per periodo, dalla
     * decorrenza dello swap. Si confrontano i contratti variabili con le gambe
     * variabili; se i contratti sono tutti a tasso fisso, con la gamba fissa.
     * Un basis swap non copre capitale: niente confronto.
     */
    private static void checkPlans(HedgeGroupPricingResponse r, List<Exposure> loans, IrsMasterData irs, SwapResult swap,
            double swapQuantity, LocalDate date) {
        List<Exposure> held = loans.stream().filter(e -> e.factor() != 0.).toList();
        List<CashFlow> leg1 = swap.leg1().flows();
        if (held.isEmpty() || swapQuantity == 0. || leg1.isEmpty()
                || irs.isFloating(LegType.LEG_1) == irs.isFloating(LegType.LEG_2)) {
            return;
        }
        boolean floating = held.stream().anyMatch(Exposure::floating);
        List<Exposure> exposures = new ArrayList<>(held.stream().filter(e -> e.floating() == floating).toList());
        exposures.add(irs.isFloating(LegType.LEG_2) == floating
                ? new Exposure(floating, swapQuantity, swap.leg2().flows()) : new Exposure(floating, -swapQuantity, leg1));

        LocalDate first = leg1.get(0).accrualStart().isAfter(date) ? leg1.get(0).accrualStart() : date;
        TreeSet<LocalDate> dates = exposures.stream().flatMap(e -> e.principals().stream()).map(CashFlow::accrualStart)
                .filter(first::isBefore).collect(Collectors.toCollection(TreeSet::new));
        dates.add(first);
        for (LocalDate d : dates) {
            double uncovered = exposures.stream().mapToDouble(e -> e.at(d)).sum();
            if (Math.abs(uncovered) >= 0.01 && Math.abs(uncovered) > Math.abs(r.uncoveredPrincipal) + 0.01) {
                r.uncoveredPrincipal = uncovered;
                r.uncoveredDate = d;
            }
        }
        double atStart = exposures.stream().mapToDouble(e -> e.at(first)).sum();
        if (Math.abs(r.uncoveredPrincipal) - Math.abs(atStart) > PLAN_LIMIT * Math.abs(r.swapNotional)) {
            LocalDate worst = r.uncoveredDate;
            double contracts = exposures.subList(0, exposures.size() - 1).stream().mapToDouble(e -> e.at(worst)).sum();
            r.warnings.add(String.format(Locale.US, "The contracts and %s do not repay in the same way: on %s the contracts have "
                    + "%,.0f of principal, the swap %,.0f", irs.getCode(), worst, Math.abs(contracts),
                    Math.abs(r.uncoveredPrincipal - contracts)));
        }
    }

    /**
     * Lo swap puo' proteggere il valore (DV01 residuo) e il margine di interesse
     * (capitale variabile residuo): si guardano tutti e due, perche' con capitali
     * sbilanciati o soli contratti variabili uno dei due non si annulla.
     */
    private static void checkSwap(HedgeGroupPricingResponse r, IrsMasterData irs, double swapQuantity, LocalDate date) {
        if (swapQuantity == 0.) {
            r.warnings.add(irs.getCode() + (irs.getMaturityDate().toLocalDate().isAfter(date)
                    ? " has no open position (not executed yet or cancelled)" : " matured on " + irs.getMaturityDate())
                    + ": the contracts are not hedged");
            return;
        }
        boolean valueHedged = Math.abs(r.dv01After) <= RESIDUAL_LIMIT * Math.abs(r.dv01Before);
        boolean marginHedged = Math.abs(r.floatingAfter) <= RESIDUAL_LIMIT * Math.abs(r.swapNotional);
        if (valueHedged && marginHedged) {
            return;
        }
        String dv01 = String.format(Locale.US, "DV01 %.2f without the swap, %.2f with it", r.dv01Before, r.dv01After);
        String floating = String.format(Locale.US, "floating principal %,.0f without the swap, %,.0f with it",
                r.floatingBefore, r.floatingAfter);
        boolean valueOffset = r.dv01Before * r.swap.dv01() < 0.;
        boolean marginOffset = r.floatingBefore * (r.floatingAfter - r.floatingBefore) < 0.;
        if (valueHedged) {
            r.warnings.add("The value is hedged, the interest margin still depends on the index: " + floating);
        } else if (marginHedged) {
            r.warnings.add("The interest margin is hedged, the value still depends on rates: " + dv01);
        } else if (!valueOffset && !marginOffset) {
            r.warnings.add(irs.getCode() + " is in the wrong direction, it adds to the risk: " + dv01 + "; " + floating);
        } else {
            boolean under = valueOffset ? r.dv01Before * r.dv01After > 0. : r.floatingBefore * r.floatingAfter > 0.;
            r.warnings.add((under ? "Under-hedged: " : "Over-hedged: ") + dv01 + "; " + floating);
        }
    }
}