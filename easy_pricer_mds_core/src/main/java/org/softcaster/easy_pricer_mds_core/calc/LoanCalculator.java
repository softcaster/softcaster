package org.softcaster.easy_pricer_mds_core.calc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.hibernate.Hibernate;
import org.softcaster.core.data.AcDcBcyLinkDAO;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.FltLoanMasterData;
import org.softcaster.core.data.LoanMasterData;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.dto.LoanPricingResponse;
import org.softcaster.engine.analytics.LoanPricer;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.cashflow.HolidayCalendar;
import org.softcaster.engine.cashflow.LoanScheduleBuilder;
import org.softcaster.engine.cashflow.PaymentPeriod;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.FloatingCouponProjector;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.LoanInput;
import org.softcaster.engine.dto.LoanResult;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.CurveRole;
import org.softcaster.engine.enums.RollConvention;

/**
 * Mutui: piano delle rate dall'anagrafica (LoanScheduleBuilder) e input di
 * LoanPricer con i dati di mercato.
 *
 * Tasso: interest_rate dell'anagrafica (punti percentuali). Nel piano salvato
 * di un mutuo a tasso variabile e' il tasso corrente su tutte le rate; nella
 * valutazione quelle non ancora fissate (ESTIMATED) si proiettano sulla curva
 * del contratto, del suo indice o PROJECTION di ac_dc_bcy_link, come per gli
 * swap. dealValuation resta sul piano salvato (costo ammortizzato).
 *
 * Sconto: curva indicata, altrimenti la curva DISCOUNT di ac_dc_bcy_link per
 * (asset class, valuta), altrimenti un tasso piatto indicato; piu' lo spread
 * di credito.
 *
 * Creato come @Bean in MdsCoreAutoConfiguration.
 */
public class LoanCalculator {

    private final AcDcBcyLinkDAO acDcBcyLinkDAO;
    private final MarketDataService marketDataService;
    private final LoanPricer loanPricer;
    private final LoanScheduleBuilder scheduleBuilder = new LoanScheduleBuilder();

    public LoanCalculator(AcDcBcyLinkDAO acDcBcyLinkDAO, MarketDataService marketDataService, LoanPricer loanPricer) {
        this.acDcBcyLinkDAO = Objects.requireNonNull(acDcBcyLinkDAO);
        this.marketDataService = Objects.requireNonNull(marketDataService);
        this.loanPricer = Objects.requireNonNull(loanPricer);
    }

    // ------------------------------------------------------------------------
    // -- Piano delle rate
    // ------------------------------------------------------------------------

    /**
     * Piano dai termini dell'anagrafica: erogazione (issue_date), prima rata,
     * scadenza, frequenza, convenzione (roll_convention), daycount,
     * preammortamento, tipo di piano.
     */
    public List<CashFlow> generateSchedule(LoanMasterData lmd, HolidayCalendar calendar) {
        return scheduleBuilder.cashFlows(lmd.getPrincipalAmount(), lmd.getInterestRate() / 100., lmd.getAmortizationSchedule(),
                periods(lmd, calendar), lmd.getFrequency(), lmd.getPreAmortizationPeriods(), lmd.getDaycount());
    }

    /**
     * Periodi del piano, che non dipendono dal tasso.
     */
    public List<PaymentPeriod> periods(LoanMasterData lmd, HolidayCalendar calendar) {
        Objects.requireNonNull(lmd, "lmd");
        RollConvention roll = lmd.getRollConvention() != null ? lmd.getRollConvention() : RollConvention.UNADJUSTED;
        return scheduleBuilder.periods(
                lmd.getIssueDate().toLocalDate(), lmd.getFirstPaymentLocalDate(), lmd.getMaturityDate().toLocalDate(),
                lmd.getFrequency(), BusinessDayConvention.fromId(roll.getId()), lmd.getDaycount(), calendar);
    }

    /**
     * Righe di cash_flow_item: amount = quota capitale, interest = interessi.
     */
    public static List<CashFlowItem> toItems(List<CashFlow> flows) {
        List<CashFlowItem> items = new ArrayList<>();
        for (CashFlow cf : flows) {
            CashFlowItem item = new CashFlowItem();
            item.setStartDate(java.sql.Date.valueOf(cf.accrualStart()));
            item.setEndDate(java.sql.Date.valueOf(cf.accrualEnd()));
            item.setAmount(cf.principal());
            item.setInterest(cf.interest());
            item.setCashFlowStatus(CashFlowStatus.RECORDED);
            items.add(item);
        }
        return items;
    }

    /**
     * Rate di un piano generato con lo stato delle righe corrispondenti, nello
     * stesso ordine: dice quali sono da proiettare.
     */
    public static List<CashFlow> withStatus(List<CashFlow> flows, List<CashFlowItem> items) {
        List<CashFlow> result = new ArrayList<>();
        for (int k = 0; k < flows.size(); k++) {
            CashFlow cf = flows.get(k);
            result.add(new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), cf.principal(), cf.interest(),
                    cf.outstandingBalance(), items.get(k).getCashFlowStatus()));
        }
        return result;
    }

    /**
     * Rate dall'anagrafica salvata (cash_flow_item), con il residuo
     * ricostruito; la data di pagamento e' la fine del periodo.
     */
    public static List<CashFlow> fromItems(LoanMasterData lmd) {
        double outstanding = lmd.getPrincipalAmount();
        List<CashFlow> flows = new ArrayList<>();
        List<CashFlowItem> items = new ArrayList<>(lmd.getCashFlows());
        items.sort((a, b) -> a.getEnddate().compareTo(b.getEnddate()));
        for (CashFlowItem item : items) {
            outstanding -= item.getAmount();
            flows.add(new CashFlow(item.getStartDate().toLocalDate(), item.getEnddate().toLocalDate(),
                    item.getEnddate().toLocalDate(), item.getAmount(), item.getInterest(), Math.max(outstanding, 0.),
                    item.getCashFlowStatus()));
        }
        return flows;
    }

    // ------------------------------------------------------------------------
    // -- Valutazione
    // ------------------------------------------------------------------------

    /**
     * @param flows             rate (generate o lette dall'anagrafica)
     * @param discountCurveCode curva di sconto; vuota = DISCOUNT di ac_dc_bcy_link
     * @param discountRate      tasso piatto continuo in decimale, se non c'e' curva
     * @param creditSpread      spread di credito continuo in decimale (null = 0)
     */
    public LoanInput getLoanInput(LoanMasterData lmd, List<CashFlow> flows, LocalDate valuationDate,
            String discountCurveCode, Double discountRate, Double creditSpread) {
        DiscountCurve curve = null;
        double rate = 0.;
        String code = blank(discountCurveCode) ? linkedCurveCode(lmd) : discountCurveCode;
        if (code != null) {
            curve = loadCurve(code, valuationDate);
        } else if (discountRate != null) {
            rate = discountRate;
        } else {
            throw new IllegalArgumentException("Missing discount curve (discountCurve) or rate (discountRate) and no "
                    + "DISCOUNT curve configured for " + lmd.getAssetClass().getCode() + "/" + lmd.getCurrency().getIsoCode());
        }
        LoanInput input = loanInput(lmd, flows, valuationDate, curve, rate, creditSpread == null ? 0. : creditSpread);
        if (!(Hibernate.unproxy(lmd) instanceof FltLoanMasterData flt)) {
            return input;
        }
        FloatingRateTerms terms = flt.getFloatingTerms();
        // curva senza spread di credito: serve solo a leggere i tassi a termine dell'indice
        String projection = projectionCurveCode(flt);
        return input.projectedOn(new FloatingCouponProjector.Terms(terms.getSpread(), terms.getFloor(), terms.getCap(),
                terms.indexMonths(), terms.getFixingLagDays() == null ? 0 : terms.getFixingLagDays(), lmd.getDaycount(),
                lmd.getFrequency()),
                checkDate(projection, marketDataService.getYieldCurve(projection), valuationDate),
                lmd.getAmortizationSchedule() == AmortizationSchedule.SAS);
    }

    private String projectionCurveCode(FltLoanMasterData lmd) {
        return acDcBcyLinkDAO.findProjectionCurveCode(lmd.getFloatingTerms(), lmd.getAssetClass().getIdAssetClass(),
                lmd.getCurrency().getIdCurrency()).orElseThrow(() -> new IllegalArgumentException(
                "No PROJECTION curve configured for " + lmd.getAssetClass().getCode() + "/" + lmd.getCurrency().getIsoCode()));
    }

    public LoanResult valuation(LoanInput input) {
        return loanPricer.calculate(Objects.requireNonNull(input, "input"));
    }

    /**
     * Valutazione al prezzo di un deal (processor), sul piano salvato: tasso
     * interno (effective interest rate del costo ammortizzato) che rende le
     * rate future uguali al controvalore, cioe' price % del debito residuo
     * piu' il rateo, al netto delle spese all'erogazione se il deal non e'
     * successivo all'erogazione (le incassa chi presta). Yield, duration e
     * DV01 sono a quel tasso; nessun dato di mercato.
     *
     * @param price prezzo secco in percentuale del debito residuo (100 = alla pari)
     */
    public LoanResult dealValuation(LoanMasterData lmd, LocalDate tradeDate, double price) {
        List<CashFlow> flows = fromItems(lmd);
        List<CashFlow> future = CashFlowHelper.futureFlows(flows, tradeDate);
        if (future.isEmpty()) {
            throw new IllegalArgumentException("Loan " + lmd.getCode() + " has no installments after " + tradeDate);
        }
        // residuo e rateo non dipendono dallo sconto
        LoanResult atZero = valuation(loanInput(lmd, flows, tradeDate, null, 0., 0.));
        double amount = atZero.outstandingPrincipal() * price / 100. + atZero.analytics().accruedInterest();
        if (!tradeDate.isAfter(lmd.getIssueDate().toLocalDate())) {
            amount -= lmd.upfrontFees();
        }
        double eir = LoanPricer.internalRate(future, amount, tradeDate);
        return valuation(loanInput(lmd, flows, tradeDate, null, Math.log1p(eir), 0.));
    }

    /**
     * Debito residuo dopo le rate pagate fino a date compresa, dal piano
     * salvato (come LoanPricer).
     */
    public static double outstanding(LoanMasterData lmd, LocalDate date) {
        return outstandingAfter(lmd, date);
    }

    // ------------------------------------------------------------------------
    // -- Piano salvato per il ciclo di vita (ratei, rate, rimborsi)
    // ------------------------------------------------------------------------
    //
    // cash_flow_item: amount = quota capitale, interest = interessi della rata,
    // sul capitale intero del contratto. Una posizione ne detiene una quota
    // (nominale / residuo), che i rimborsi alla pari lasciano invariata.

    private static List<CashFlowItem> sortedItems(LoanMasterData lmd) {
        return lmd.getCashFlows().stream()
                .sorted((a, b) -> a.getEnddate().compareTo(b.getEnddate()))
                .toList();
    }

    /**
     * Rate che scadono in (from, to], in ordine di data.
     */
    public static List<CashFlowItem> installmentsIn(LoanMasterData lmd, LocalDate from, LocalDate to) {
        return sortedItems(lmd).stream()
                .filter(item -> item.getEnddate().toLocalDate().isAfter(from) && !item.getEnddate().toLocalDate().isAfter(to))
                .toList();
    }

    /**
     * Debito residuo dopo le rate scadute fino a date compresa.
     */
    public static double outstandingAfter(LoanMasterData lmd, LocalDate date) {
        return outstanding(lmd, date, true);
    }

    /**
     * Debito residuo a cui corrisponde la quantita' in posizione: il giorno di
     * una rata il rimborso la riduce solo alla chiusura, che segna la rata PAID.
     */
    public static double outstandingInPosition(LoanMasterData lmd) {
        return lmd.getPrincipalAmount() - lmd.getCashFlows().stream()
                .filter(item -> item.getCashFlowStatus() == CashFlowStatus.PAID).mapToDouble(CashFlowItem::getAmount).sum();
    }

    /**
     * Debito residuo prima della rata che scade in date.
     */
    public static double outstandingBefore(LoanMasterData lmd, LocalDate date) {
        return outstanding(lmd, date, false);
    }

    private static double outstanding(LoanMasterData lmd, LocalDate date, boolean inclusive) {
        double paid = lmd.getCashFlows().stream()
                .filter(item -> {
                    LocalDate end = item.getEnddate().toLocalDate();
                    return end.isBefore(date) || (inclusive && end.isEqual(date));
                })
                .mapToDouble(CashFlowItem::getAmount)
                .sum();
        return Math.max(lmd.getPrincipalAmount() - paid, 0.);
    }

    /**
     * Interessi del contratto intero maturati in (from, to]: per ogni rata la
     * parte dei giorni del periodo che cade nell'intervallo (lineare: a fine
     * periodo si arriva esattamente all'interesse della rata).
     */
    public static double interestBetween(LoanMasterData lmd, LocalDate from, LocalDate to) {
        double interest = 0.;
        for (CashFlowItem item : sortedItems(lmd)) {
            LocalDate start = item.getStartDate().toLocalDate();
            LocalDate end = item.getEnddate().toLocalDate();
            long periodDays = java.time.temporal.ChronoUnit.DAYS.between(start, end);
            LocalDate overlapStart = start.isAfter(from) ? start : from;
            LocalDate overlapEnd = end.isBefore(to) ? end : to;
            if (periodDays <= 0 || !overlapEnd.isAfter(overlapStart)) {
                continue;
            }
            interest += item.getInterest() * java.time.temporal.ChronoUnit.DAYS.between(overlapStart, overlapEnd) / periodDays;
        }
        return interest;
    }

    public LoanPricingResponse loanValuation(LoanMasterData lmd, List<CashFlow> flows, LocalDate valuationDate,
            String discountCurveCode, Double discountRate, Double creditSpread) {
        LocalDate date = valuationDate != null ? valuationDate : marketDataService.getOfficialDate();
        LoanInput input = getLoanInput(lmd, flows, date, discountCurveCode, discountRate, creditSpread);
        LoanResult r = valuation(input);

        LoanPricingResponse response = new LoanPricingResponse();
        response.code = lmd.getCode();
        response.valuationDate = date;
        response.discountSource = input.discountCurve() != null
                ? (blank(discountCurveCode) ? linkedCurveCode(lmd) : discountCurveCode) : "flat " + input.discountRate();
        response.projectionCurve = Hibernate.unproxy(lmd) instanceof FltLoanMasterData flt ? projectionCurveCode(flt) : null;
        response.principal = lmd.getPrincipalAmount();
        response.annualRate = lmd.getInterestRate();
        response.installment = r.installment();
        response.outstandingPrincipal = r.outstandingPrincipal();
        response.accruedInterest = r.analytics().accruedInterest();
        response.nextPaymentDate = r.nextPaymentDate();
        response.nextPaymentAmount = r.nextPaymentAmount();
        response.fairValue = r.analytics().dirtyPrice();
        response.fairValuePercent = r.outstandingPrincipal() > 0 ? 100. * r.analytics().dirtyPrice() / r.outstandingPrincipal() : 0.;
        response.yield = 100. * r.analytics().yield();
        response.modifiedDuration = r.analytics().modifiedDuration();
        response.dv01 = r.analytics().dv01();
        response.taeg = 100. * r.taeg();
        response.upfrontFees = input.upfrontFees();
        response.totalInterest = r.totalInterest();
        response.totalFees = r.totalFees();
        response.schedule = new ArrayList<>();
        for (int k = 0; k < flows.size(); k++) {
            CashFlow cf = flows.get(k);
            double fee = input.installmentFees().get(k);
            response.schedule.add(new LoanPricingResponse.Installment(k + 1, cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(),
                    cf.principal(), cf.interest(), fee, cf.getTotalAmount() + fee, cf.outstandingBalance()));
        }
        return response;
    }

    // ------------------------------------------------------------------------
    // -- Helper privati
    // ------------------------------------------------------------------------

    private static LoanInput loanInput(LoanMasterData lmd, List<CashFlow> flows, LocalDate valuationDate,
            DiscountCurve curve, double rate, double creditSpread) {
        List<Double> fees = new ArrayList<>();
        double outstanding = lmd.getPrincipalAmount();
        for (CashFlow cf : flows) {
            fees.add(lmd.installmentFees(outstanding));
            outstanding -= cf.principal();
        }
        return new LoanInput(lmd.getCode(), valuationDate, lmd.getPrincipalAmount(), lmd.getIssueDate().toLocalDate(),
                lmd.getInterestRate() / 100., new CashFlowSchedule(flows, lmd.getDaycount(), lmd.getFrequency(), lmd.getCompounding()),
                lmd.upfrontFees(), fees, curve, rate, creditSpread);
    }

    private String linkedCurveCode(LoanMasterData lmd) {
        return acDcBcyLinkDAO.findCurveCode(lmd.getAssetClass().getIdAssetClass(), lmd.getCurrency().getIdCurrency(),
                CurveRole.DISCOUNT).orElse(null);
    }

    private DiscountCurve loadCurve(String curveCode, LocalDate valuationDate) {
        return checkDate(curveCode, marketDataService.getDiscountCurve(curveCode), valuationDate);
    }

    private static DiscountCurve checkDate(String curveCode, DiscountCurve curve, LocalDate valuationDate) {
        if (curve == null) {
            throw new NoSuchElementException("Curve not found: " + curveCode);
        }
        if (curve.getValuationDate().isAfter(valuationDate)) {
            throw new IllegalArgumentException("Curve " + curveCode + " is dated " + curve.getValuationDate()
                    + ", after valuationDate " + valuationDate);
        }
        return curve;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
