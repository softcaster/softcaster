package org.softcaster.easy_pricer_srv.services;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import org.hibernate.Hibernate;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.FltLoanMasterData;
import org.softcaster.core.data.LoanMasterData;
import org.softcaster.core.data.LoanMasterDataDAO;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.core.data.RefRateIndexDAO;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.LoanCalculator;
import org.softcaster.easy_pricer_mds_core.dto.IrsPricingResponse;
import org.softcaster.easy_pricer_srv.dto.HedgeGroupRequest;
import org.softcaster.easy_pricer_srv.dto.HedgeProposalDto;
import org.softcaster.easy_pricer_srv.dto.IrsDealRequest;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.LegType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Swap che replica i mutui scelti per una copertura: una gamba ripete i loro
 * interessi, l'altra e' a mercato. Non registra nulla.
 *
 * Mutui variabili: la gamba variabile ha indice e spread dei mutui, il tasso
 * fisso e' quello di parita'. Mutui fissi: la gamba fissa ha il loro tasso
 * (cosi' anche il piano francese e' lo stesso), lo spread sull'indice e' quello
 * di parita'. Mutuo gia' partito: lo swap parte dalla prossima rata, sul
 * capitale che resta.
 */
@Service
public class HedgeProposalService {

    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private LoanMasterDataDAO loanDAO;
    @Autowired
    private RefRateIndexDAO refRateIndexDAO;
    @Autowired
    private HedgeGroupService hedgeGroupService;
    @Autowired
    private IrsDealService irsDealService;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    /**
     * Mutuo visto dallo swap.
     *
     * @param principal       capitale coperto alla partenza, > 0 se la banca presta
     * @param starts          inizio dei periodi coperti
     * @param preAmortization rate coperte di soli interessi
     */
    private record Hedged(LoanMasterData loan, double principal, List<LocalDate> starts, int preAmortization) {

        FloatingRateTerms floatingTerms() {
            return Hibernate.unproxy(loan) instanceof FltLoanMasterData flt ? flt.getFloatingTerms() : null;
        }

        boolean french() {
            return loan.getAmortizationSchedule() == AmortizationSchedule.SAS;
        }
    }

    public HedgeProposalDto propose(HedgeGroupRequest request) {
        return transactionTemplate.execute(status -> {
            status.setRollbackOnly(); // sola lettura, come IrsDealService.price che usa la stessa transazione
            return build(request);
        });
    }

    private HedgeProposalDto build(HedgeGroupRequest request) {
        if (request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException("Add at least one contract");
        }
        LocalDate official = marketDataService.getOfficialDate();
        List<Hedged> loans = request.items().stream().map(i -> hedged(i, official)).toList();
        checkAlike(loans);

        Hedged first = loans.get(0);
        LoanMasterData loan = first.loan();
        FloatingRateTerms terms = first.floatingTerms();
        boolean floating = terms != null;
        double principal = loans.stream().mapToDouble(Hedged::principal).sum();
        boolean amortizing = loan.getAmortizationSchedule() != AmortizationSchedule.IOL;
        List<String> notes = new ArrayList<>();

        IrsDealRequest swap = new IrsDealRequest();
        swap.currency = loan.getCurrency().getIsoCode();
        swap.notional = Math.round(Math.abs(principal) * 100.) / 100.;
        swap.startDate = first.starts().get(0);
        swap.maturityDate = loan.getMaturityDate().toLocalDate();
        swap.side = "BUY";

        // gamba che ripete i mutui e gamba a mercato
        IrsDealRequest.Leg mirror = leg(loan, first.french());
        IrsDealRequest.Leg market = leg(loan, true);
        if (floating) {
            floating(mirror, terms.getProjectionIndex(), terms.getFixingLagDays() == null ? 2 : terms.getFixingLagDays());
            mirror.spread = weighted(loans, h -> h.floatingTerms().getSpread());
            market.rateType = "FIXED";
            market.rate = 0.;
        } else {
            mirror.rateType = "FIXED";
            mirror.rate = weighted(loans, h -> h.loan().getInterestRate());
            RefRateIndex index = index(loan);
            floating(market, index, 2);
            market.daycount = DaycountBasis.ACT_360.getCode();
            market.spread = 0.;
            notes.add("The contracts have no index: " + index.getCode() + " " + index.getTenor().getCode()
                    + " is proposed. If you change it, recalculate the spread");
        }
        // BUY = si paga la gamba 1: chi presta paga quello che incassa dai mutui, chi prende a prestito lo riceve
        boolean lent = principal > 0.;
        swap.leg1 = lent ? mirror : market;
        swap.leg2 = lent ? market : mirror;
        swap.amortization = loan.getAmortizationSchedule().getCode();
        if (amortizing) {
            swap.amortizationLeg = (lent ? LegType.LEG_1 : LegType.LEG_2).getCode();
            swap.preAmortizationPeriods = first.preAmortization();
        }

        IrsPricingResponse pricing = irsDealService.price(swap);
        IrsPricingResponse.Leg mirrorLeg = lent ? pricing.leg1 : pricing.leg2;
        IrsPricingResponse.Leg marketLeg = lent ? pricing.leg2 : pricing.leg1;
        if (!mirrorLeg.flows.stream().map(IrsPricingResponse.Flow::startDate).toList().equals(first.starts())) {
            throw new IllegalArgumentException("One swap cannot repeat the installment dates of " + loan.getCode()
                    + ": its periods from " + first.starts().get(0) + " do not have the same length");
        }
        if (floating) {
            market.rate = Math.round(marketLeg.parRate * 1e4) / 1e4;
        } else {
            market.spread = Math.round(marketLeg.parSpread * 1e6) / 1e6;
        }
        addNotes(notes, loans, swap, official, floating);
        return new HedgeProposalDto(swap, notes);
    }

    /**
     * Capitale e periodi coperti di un mutuo in posizione, dalla prima rata che
     * comincia alla data ufficiale o dopo: il tasso di quella in corso e' gia'
     * noto.
     */
    private Hedged hedged(HedgeGroupRequest.Item item, LocalDate official) {
        LoanMasterData loan = loanDAO.getByCode(item.code());
        double share = item.share() == null ? 100. : item.share();
        if (!(share > 0. && share <= 100.)) {
            throw new IllegalArgumentException("The hedged share of " + loan.getCode() + " must be above 0 and up to 100%");
        }
        double quantity = hedgeGroupService.netQuantity(loan.getIdMasterData());
        if (quantity == 0.) {
            throw new IllegalArgumentException(loan.getCode() + " has no open position (not executed yet, cancelled or repaid)");
        }
        List<CashFlowItem> items = loan.getCashFlows().stream().filter(i -> !i.getStartDate().toLocalDate().isBefore(official))
                .sorted(Comparator.comparing(CashFlowItem::getStartDate)).toList();
        if (items.isEmpty()) {
            throw new IllegalArgumentException(loan.getCode() + " has no installment starting from " + official + " on: nothing to hedge");
        }
        LocalDate start = items.get(0).getStartDate().toLocalDate();
        double factor = quantity / LoanCalculator.outstandingInPosition(loan) * share / 100.;
        int preAmortization = 0;
        while (loan.getAmortizationSchedule() != AmortizationSchedule.IOL && Math.abs(items.get(preAmortization).getAmount()) < 1e-9) {
            preAmortization++;
        }
        return new Hedged(loan, factor * LoanCalculator.outstandingAfter(loan, start),
                items.stream().map(i -> i.getStartDate().toLocalDate()).toList(), preAmortization);
    }

    private static IrsDealRequest.Leg leg(LoanMasterData loan, boolean wholeMonths) {
        IrsDealRequest.Leg leg = new IrsDealRequest.Leg();
        leg.frequency = loan.getFrequency().getCode();
        // gli interessi di un mutuo francese contano mesi interi, qualunque sia il suo daycount
        leg.daycount = (wholeMonths ? DaycountBasis.EUR_30_360 : loan.getDaycount()).getCode();
        leg.rollConvention = loan.getRollConvention().getCode();
        return leg;
    }

    private static void floating(IrsDealRequest.Leg leg, RefRateIndex index, int fixingLagDays) {
        leg.rateType = "FLOATING";
        leg.indexCode = index.getCode();
        leg.indexMonths = index.getTenor().months();
        leg.fixingLagDays = fixingLagDays;
    }

    /**
     * Indice per la gamba a mercato di mutui a tasso fisso: quello lungo come la
     * rata, altrimenti il piu' vicino.
     */
    private RefRateIndex index(LoanMasterData loan) {
        int months = 12 / loan.getFrequency().getYearFraction();
        return refRateIndexDAO.findAll().stream()
                .filter(i -> Objects.equals(i.getCurrency().getIdCurrency(), loan.getCurrency().getIdCurrency()))
                .min(Comparator.comparingInt(i -> Math.abs(i.getTenor().months() - months)))
                .orElseThrow(() -> new IllegalArgumentException("No reference index in " + loan.getCurrency().getIsoCode()));
    }

    private static double weighted(List<Hedged> loans, Function<Hedged, Double> value) {
        double total = loans.stream().mapToDouble(Hedged::principal).sum();
        // arrotondata: la media di due valori uguali non e' esattamente quel valore
        return Math.round(loans.stream().mapToDouble(h -> h.principal() * value.apply(h)).sum() / total * 1e8) / 1e8;
    }

    /**
     * Un solo swap ripete piu' mutui solo se hanno la stessa struttura: tutti i
     * motivi in un messaggio.
     */
    private static void checkAlike(List<Hedged> loans) {
        Hedged a = loans.get(0);
        List<String> reasons = new ArrayList<>();
        for (Hedged b : loans.subList(1, loans.size())) {
            List<String> differences = new ArrayList<>();
            boolean floating = a.floatingTerms() != null;
            if (a.loan().getCode().equals(b.loan().getCode())) {
                throw new IllegalArgumentException(a.loan().getCode() + " is given twice");
            }
            if (!a.loan().getCurrency().getIsoCode().equals(b.loan().getCurrency().getIsoCode())) {
                differences.add("currency");
            }
            if (a.principal() * b.principal() < 0.) {
                differences.add("side (one lent, one borrowed)");
            }
            if (a.loan().getAmortizationSchedule() != b.loan().getAmortizationSchedule()) {
                differences.add("amortization");
            }
            if (a.loan().getFrequency() != b.loan().getFrequency()) {
                differences.add("installment frequency");
            } else if (!a.starts().equals(b.starts()) || !a.loan().getMaturityDate().equals(b.loan().getMaturityDate())) {
                differences.add("installment dates");
            } else if (a.preAmortization() != b.preAmortization()) {
                differences.add("pre-amortization");
            }
            if (a.loan().getRollConvention() != b.loan().getRollConvention()) {
                differences.add("payment dates convention");
            }
            if (!a.french() && a.loan().getDaycount() != b.loan().getDaycount()) {
                differences.add("daycount");
            }
            if (floating != (b.floatingTerms() != null)) {
                differences.add("rate type (one fixed, one floating)");
            } else if (floating) {
                if (!Objects.equals(a.floatingTerms().getProjectionIndex().getRefRateIndexId(),
                        b.floatingTerms().getProjectionIndex().getRefRateIndexId())) {
                    differences.add("index");
                }
                if (!Objects.equals(a.floatingTerms().getFixingLagDays(), b.floatingTerms().getFixingLagDays())) {
                    differences.add("fixing lag");
                }
                if (a.french() && !a.floatingTerms().getSpread().equals(b.floatingTerms().getSpread())) {
                    differences.add("spread (a French plan depends on it)");
                }
            } else if (a.french() && !a.loan().getInterestRate().equals(b.loan().getInterestRate())) {
                differences.add("rate (a French plan depends on it)");
            }
            if (!differences.isEmpty()) {
                reasons.add(a.loan().getCode() + " and " + b.loan().getCode() + " have a different " + String.join(", ", differences));
            }
        }
        if (!reasons.isEmpty()) {
            throw new IllegalArgumentException("One swap cannot repeat all these contracts: " + String.join("; ", reasons));
        }
    }

    private static void addNotes(List<String> notes, List<Hedged> loans, IrsDealRequest swap, LocalDate official, boolean floating) {
        for (Hedged h : loans) {
            LoanMasterData loan = h.loan();
            if (loan.getIssueDate().toLocalDate().isBefore(h.starts().get(0))) {
                notes.add(String.format(Locale.US, "%s is already running: the swap starts with its next installment period, on %s, "
                        + "for the %,.2f still to be repaid then", loan.getCode(), h.starts().get(0), Math.abs(h.principal())));
            }
            if (h.french() && h.preAmortization() > 0 && loan.getDaycount() != DaycountBasis.EUR_30_360) {
                notes.add(loan.getCode() + " counts its pre-amortization interest on " + loan.getDaycount().getCode()
                        + ", the swap on 30/360: a small difference remains on those installments");
            }
            FloatingRateTerms terms = h.floatingTerms();
            if (terms != null && (terms.getFloor() != null || terms.getCap() != null)) {
                notes.add(loan.getCode() + " has a floor or a cap that the swap does not have");
            }
        }
        if (floating && loans.get(0).french()) {
            notes.add("The notional plan is recalculated at every index fixing, as the loan does: agree it with the counterparty");
        }
        notes.add((floating ? "The fixed rate" : "The spread") + " makes the swap worth zero on the curves of " + official
                + ": replace it with the one agreed with the counterparty");
    }
}