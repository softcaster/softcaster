package org.softcaster.easy_pricer_mds_core.calc;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.softcaster.core.data.AcDcBcyLinkDAO;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.dto.IrsPricingResponse;
import org.softcaster.engine.analytics.SwapPricer;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.ForwardScheduleGenerator;
import org.softcaster.engine.cashflow.HolidayCalendar;
import org.softcaster.engine.cashflow.LoanScheduleBuilder;
import org.softcaster.engine.cashflow.NotionalPlan;
import org.softcaster.engine.cashflow.PaymentPeriod;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.FloatingCouponProjector;
import org.softcaster.engine.dto.CashFlowDetail;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.SwapInput;
import org.softcaster.engine.dto.SwapLegInput;
import org.softcaster.engine.dto.SwapLegResult;
import org.softcaster.engine.dto.SwapResult;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveRole;
import org.softcaster.engine.enums.Frequency;
import org.softcaster.engine.enums.LegType;
import org.softcaster.engine.enums.TypeOfInterest;

/**
 * Interest rate swap: flussi delle due gambe dall'anagrafica e input di
 * SwapPricer con i dati di mercato.
 *
 * Sconto: curva indicata, altrimenti DISCOUNT di ac_dc_bcy_link per (asset
 * class, valuta). Proiezione di una gamba variabile: curva indicata, poi quella
 * dell'anagrafica (projection_curve), poi quella del suo indice
 * (ref_rate_index.projection_curve, es. EURIBOR_3M), poi PROJECTION di
 * ac_dc_bcy_link.
 *
 * La durata dell'indice puo' essere diversa dal periodo della gamba (coerenza
 * lasciata all'utente): si fissa una volta sola, all'inizio del periodo, e il
 * tasso vale per tutto il periodo, senza capitalizzazione.
 *
 * Nozionale: costante oppure secondo un piano di ammortamento, gli stessi dei
 * mutui (LoanScheduleBuilder), calcolato su una gamba; l'altra lo segue. Un
 * piano francese su una gamba variabile si ricalcola a ogni fixing.
 *
 * Fuori perimetro: floor e cap, periodi spezzati (errore esplicito), indici
 * overnight.
 *
 * Creato come @Bean in MdsCoreAutoConfiguration.
 */
public class IrsCalculator {

    private final AcDcBcyLinkDAO acDcBcyLinkDAO;
    private final MarketDataService marketDataService;
    private final SwapPricer swapPricer;
    private final ForwardScheduleGenerator scheduleGenerator = new ForwardScheduleGenerator();
    private final LoanScheduleBuilder loanScheduleBuilder = new LoanScheduleBuilder();

    public IrsCalculator(AcDcBcyLinkDAO acDcBcyLinkDAO, MarketDataService marketDataService, SwapPricer swapPricer) {
        this.acDcBcyLinkDAO = Objects.requireNonNull(acDcBcyLinkDAO);
        this.marketDataService = Objects.requireNonNull(marketDataService);
        this.swapPricer = Objects.requireNonNull(swapPricer);
    }

    // ------------------------------------------------------------------------
    // -- Flussi
    // ------------------------------------------------------------------------

    /**
     * Righe di cash_flow_item delle due gambe dai termini dell'anagrafica.
     * Interessi al tasso della gamba: definitivi (RECORDED) per il fisso,
     * stimati (ESTIMATED) per il variabile, che si proietta a ogni valutazione
     * finche' il periodo non viene fissato.
     */
    public List<CashFlowItem> generateCashFlows(IrsMasterData irs, HolidayCalendar calendar) {
        List<CashFlowItem> items = new ArrayList<>();
        List<CashFlow> plan = irs.isAmortizing() ? notionalPlan(irs, calendar) : null;
        for (LegType leg : LegType.values()) {
            for (PaymentPeriod p : periods(irs, leg, calendar)) {
                if (plan != null) {
                    checkPeriod(irs, leg, p, plan);
                }
                CashFlowItem item = new CashFlowItem();
                item.setLegType(leg);
                item.setStartDate(java.sql.Date.valueOf(p.accrualStart()));
                item.setEndDate(java.sql.Date.valueOf(p.accrualEnd()));
                item.setPaymentDate(java.sql.Date.valueOf(p.paymentDate()));
                item.setAmount(0.);                          // il nozionale non si scambia
                item.setNotional(plan == null ? null : NotionalPlan.notionalAt(plan, p.accrualStart()));
                item.setInterest(irs.notional(item) * irs.interestRate(leg) / 100. * p.yearFraction());
                item.setCashFlowStatus(irs.isFloating(leg) ? CashFlowStatus.ESTIMATED : CashFlowStatus.RECORDED);
                items.add(item);
            }
        }
        return items;
    }

    /**
     * Nozionale di ogni periodo della gamba del piano, al suo tasso attuale.
     */
    private List<CashFlow> notionalPlan(IrsMasterData irs, HolidayCalendar calendar) {
        LegType leg = irs.getAmortizationLeg();
        return NotionalPlan.fromLoan(loanScheduleBuilder.cashFlows(irs.getNotional(), irs.interestRate(leg) / 100.,
                irs.getAmortizationSchedule(), periods(irs, leg, calendar), irs.frequency(leg),
                irs.getPreAmortizationPeriods(), irs.daycount(leg)));
    }

    /**
     * Dentro un periodo il nozionale non puo' cambiare.
     */
    private static void checkPeriod(IrsMasterData irs, LegType leg, PaymentPeriod p, List<CashFlow> plan) {
        double notional = NotionalPlan.notionalAt(plan, p.accrualStart());
        boolean changes = plan.stream().anyMatch(cf -> cf.accrualStart().isAfter(p.accrualStart())
                && cf.accrualStart().isBefore(p.accrualEnd()) && cf.outstandingBalance() != notional);
        if (changes) {
            throw new IllegalArgumentException(leg.getDescription() + ": the notional changes during the period " + p.accrualStart()
                    + " - " + p.accrualEnd() + ", its payment dates must include those of " + irs.getAmortizationLeg().getDescription());
        }
    }

    /**
     * Applica il tasso fissato a un flusso di una gamba variabile: interesse suo
     * e delle stime successive, tasso della gamba e, se il piano del nozionale
     * dipende da quel tasso, nozionali successivi delle due gambe. Lo stato lo
     * cambia chi chiama.
     *
     * @param rate indice + spread, in decimale
     */
    public static void applyRate(IrsMasterData irs, CashFlowItem fixed, double rate) {
        LegType leg = fixed.getLegType();
        List<CashFlowItem> items = irs.cashFlows(leg);
        int k = items.indexOf(fixed);
        if (irs.replannedLeg() == leg) {
            List<CashFlow> plan = NotionalPlan.replan(toFlows(irs, items), k, rate);
            setNotionals(items, plan);
            List<CashFlowItem> others = irs.cashFlows(leg == LegType.LEG_1 ? LegType.LEG_2 : LegType.LEG_1);
            setNotionals(others, NotionalPlan.follow(toFlows(irs, others), plan));
        }
        for (int j = k; j < items.size(); j++) {
            CashFlowItem item = items.get(j);
            if (j == k || item.getCashFlowStatus() == CashFlowStatus.ESTIMATED) {
                item.setInterest(irs.notional(item) * rate * irs.daycount(leg).calculate(item.getStartDate().toLocalDate(),
                        item.getEnddate().toLocalDate(), irs.frequency(leg)));
            }
        }
        if (leg == LegType.LEG_1) {
            irs.setInterestRate(rate * 100.);
        } else {
            irs.setInterestRateLeg2(rate * 100.);
        }
    }

    private static void setNotionals(List<CashFlowItem> items, List<CashFlow> flows) {
        for (int j = 0; j < items.size(); j++) {
            items.get(j).setNotional(flows.get(j).outstandingBalance());
            items.get(j).setInterest(flows.get(j).interest());
        }
    }

    /**
     * Flussi di una gamba per il pricer: outstandingBalance = nozionale del
     * periodo.
     */
    private static List<CashFlow> toFlows(IrsMasterData irs, List<CashFlowItem> items) {
        return items.stream().map(i -> new CashFlow(i.getStartDate().toLocalDate(), i.getEnddate().toLocalDate(),
                i.getPaymentDate().toLocalDate(), 0., i.getInterest(), irs.notional(i), i.getCashFlowStatus())).toList();
    }

    /**
     * Periodi di una gamba, che non dipendono dal tasso. Date contate dalla
     * decorrenza; se cosi' non si arriva alla scadenza, a ritroso dalla scadenza
     * (30/06 - 31/12: rate di fine mese, decorrenza in un mese di 30 giorni).
     */
    public List<PaymentPeriod> periods(IrsMasterData irs, LegType leg, HolidayCalendar calendar) {
        LocalDate start = irs.getIssueDate().toLocalDate();
        LocalDate maturity = irs.getMaturityDate().toLocalDate();
        Frequency frequency = irs.frequency(leg);
        validateLeg(irs, leg);
        if (!maturity.isAfter(start)) {
            throw new IllegalArgumentException("Maturity " + maturity + " is not after the start " + start);
        }
        BusinessDayConvention convention = BusinessDayConvention.fromId(irs.rollConvention(leg).getId());
        List<PaymentPeriod> periods = scheduleGenerator.generate(start, maturity, frequency, convention, irs.daycount(leg), calendar);
        if (start.plusMonths((long) months(frequency) * periods.size()).equals(maturity)) {
            return periods;
        }
        int step = months(frequency);
        long count = Math.round(ChronoUnit.DAYS.between(start, maturity) / (365.25 / 12) / step);
        if (count < 1 || !maturity.minusMonths(step * count).equals(start)) {
            throw new IllegalArgumentException(leg.getDescription() + ": " + start + " - " + maturity
                    + " is not a whole number of " + frequency.getDescription().toLowerCase() + " periods");
        }
        List<PaymentPeriod> backward = new ArrayList<>();
        for (long k = count; k > 0; k--) {
            LocalDate from = maturity.minusMonths(step * k);
            LocalDate to = maturity.minusMonths(step * (k - 1));
            backward.add(new PaymentPeriod(from, to, convention.adjust(to, calendar), irs.daycount(leg).calculate(from, to, frequency)));
        }
        return backward;
    }

    private static void validateLeg(IrsMasterData irs, LegType leg) {
        TypeOfInterest type = irs.typeOfInterest(leg);
        if (type != TypeOfInterest.FIXED && type != TypeOfInterest.FLOATING) {
            throw new IllegalArgumentException(leg.getDescription() + ": interest type " + type + " not supported");
        }
        if (type == TypeOfInterest.FIXED) {
            return;
        }
        FloatingRateTerms terms = irs.floatingTerms(leg);
        if (terms.getSpread() == null || terms.getProjectionIndex() == null) {
            throw new IllegalArgumentException(leg.getDescription() + ": missing spread or reference index");
        }
        if (terms.getFloor() != null || terms.getCap() != null) {
            throw new IllegalArgumentException(leg.getDescription() + ": floor and cap are not supported");
        }
    }

    private static int months(Frequency frequency) {
        if (!frequency.isCouponFrequency()) {
            throw new IllegalArgumentException("Frequency " + frequency.getCode() + " not allowed for a swap leg");
        }
        return 12 / frequency.getYearFraction();
    }

    // ------------------------------------------------------------------------
    // -- Valutazione
    // ------------------------------------------------------------------------

    /**
     * Input del pricer sui flussi dell'anagrafica (irs.cashFlows, salvati o
     * appena generati). Curve vuote = quelle di default (vedi la classe).
     */
    public SwapInput getSwapInput(IrsMasterData irs, LocalDate valuationDate, String discountCurveCode,
            String projectionCurveLeg1, String projectionCurveLeg2) {
        return swapInput(irs, valuationDate, curveCodes(irs, discountCurveCode, projectionCurveLeg1, projectionCurveLeg2));
    }

    public SwapResult valuation(SwapInput input) {
        return swapPricer.calculate(Objects.requireNonNull(input, "input"));
    }

    /**
     * @param valuationDate null = data ufficiale
     */
    public IrsPricingResponse irsValuation(IrsMasterData irs, LocalDate valuationDate, String discountCurveCode,
            String projectionCurveLeg1, String projectionCurveLeg2) {
        LocalDate date = valuationDate != null ? valuationDate : marketDataService.getOfficialDate();
        CurveCodes codes = curveCodes(irs, discountCurveCode, projectionCurveLeg1, projectionCurveLeg2);
        SwapResult r = valuation(swapInput(irs, date, codes));

        IrsPricingResponse response = new IrsPricingResponse();
        response.code = irs.getCode();
        response.valuationDate = date;
        response.discountCurve = codes.discount();
        response.notional = irs.getNotional();
        response.npv = r.npv();
        response.accruedInterest = r.accruedInterest();
        response.cleanValue = r.npv() - r.accruedInterest();
        response.dv01 = r.dv01();
        response.discountDv01 = r.discountDv01();
        response.leg1 = legResponse(irs, LegType.LEG_1, codes.projection(LegType.LEG_1), r.leg1());
        response.leg2 = legResponse(irs, LegType.LEG_2, codes.projection(LegType.LEG_2), r.leg2());
        return response;
    }

    private static IrsPricingResponse.Leg legResponse(IrsMasterData irs, LegType leg, String projectionCurve, SwapLegResult r) {
        IrsPricingResponse.Leg response = new IrsPricingResponse.Leg();
        response.typeOfInterest = irs.typeOfInterest(leg).getCode();
        response.projectionCurve = projectionCurve;
        response.presentValue = r.presentValue();
        response.accruedInterest = r.accruedInterest();
        // gamba senza piu' flussi: nessun tasso di parita'
        if (!Double.isNaN(r.parValue())) {
            if (irs.isFloating(leg)) {
                response.parSpread = r.parValue();
            } else {
                response.parRate = 100. * r.parValue();
            }
        }
        response.projectionDv01 = r.projectionDv01();
        response.flows = new ArrayList<>();
        for (int k = 0; k < r.flows().size(); k++) {
            CashFlow cf = r.flows().get(k);
            CashFlowDetail detail = r.details().get(k);
            double yearFraction = irs.daycount(leg).calculate(cf.accrualStart(), cf.accrualEnd(), irs.frequency(leg));
            response.flows.add(new IrsPricingResponse.Flow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(),
                    cf.cashFlowStatus().getCode(), cf.outstandingBalance(),
                    100. * cf.interest() / (cf.outstandingBalance() * yearFraction), cf.interest(), detail.discountFactor(), detail.presentValue()));
        }
        return response;
    }

    // ------------------------------------------------------------------------
    // -- Helper privati
    // ------------------------------------------------------------------------

    /**
     * Curve scelte; proiezione null per una gamba fissa.
     */
    private record CurveCodes(String discount, String projectionLeg1, String projectionLeg2) {

        String projection(LegType leg) {
            return leg == LegType.LEG_1 ? projectionLeg1 : projectionLeg2;
        }
    }

    private CurveCodes curveCodes(IrsMasterData irs, String discount, String projectionLeg1, String projectionLeg2) {
        String discountCode = blank(discount) ? linkedCurveCode(irs, CurveRole.DISCOUNT) : discount;
        String code1 = projectionCurveCode(irs, LegType.LEG_1, projectionLeg1);
        String code2 = projectionCurveCode(irs, LegType.LEG_2, projectionLeg2);
        // basis: con la stessa curva per due indici diversi il basis sparisce senza che si veda
        if (code1 != null && code1.equals(code2)
                && irs.getFloatingTerms().indexMonths() != irs.getFloatingTermsLeg2().indexMonths()) {
            throw new IllegalArgumentException("Both legs would be projected on " + code1 + " although their index tenors differ ("
                    + irs.getFloatingTerms().indexMonths() + " and " + irs.getFloatingTermsLeg2().indexMonths()
                    + " months): set the projection curve of each leg");
        }
        return new CurveCodes(discountCode, code1, code2);
    }

    private String projectionCurveCode(IrsMasterData irs, LegType leg, String requested) {
        if (!irs.isFloating(leg)) {
            return null;
        }
        if (!blank(requested)) {
            return requested;
        }
        return acDcBcyLinkDAO.findProjectionCurveCode(irs.floatingTerms(leg), irs.getAssetClass().getIdAssetClass(),
                irs.getCurrency().getIdCurrency()).orElseThrow(() -> missingCurve(irs, CurveRole.PROJECTION));
    }

    private String linkedCurveCode(IrsMasterData irs, CurveRole role) {
        return acDcBcyLinkDAO.findCurveCode(irs.getAssetClass().getIdAssetClass(), irs.getCurrency().getIdCurrency(), role)
                .orElseThrow(() -> missingCurve(irs, role));
    }

    private static IllegalArgumentException missingCurve(IrsMasterData irs, CurveRole role) {
        return new IllegalArgumentException("No " + role + " curve given or configured for "
                + irs.getAssetClass().getCode() + "/" + irs.getCurrency().getIsoCode());
    }

    private SwapInput swapInput(IrsMasterData irs, LocalDate valuationDate, CurveCodes codes) {
        return new SwapInput(irs.getCode(), valuationDate,
                legInput(irs, LegType.LEG_1, codes.projectionLeg1(), valuationDate),
                legInput(irs, LegType.LEG_2, codes.projectionLeg2(), valuationDate),
                checkDate(codes.discount(), marketDataService.getDiscountCurve(codes.discount()), valuationDate),
                irs.replannedLeg());
    }

    private SwapLegInput legInput(IrsMasterData irs, LegType leg, String projectionCurveCode, LocalDate valuationDate) {
        validateLeg(irs, leg);
        List<CashFlowItem> items = irs.cashFlows(leg);
        if (items.isEmpty()) {
            throw new IllegalArgumentException("Swap " + irs.getCode() + " has no cash flows on " + leg.getDescription());
        }
        CashFlowSchedule schedule = new CashFlowSchedule(toFlows(irs, items), irs.daycount(leg), irs.frequency(leg),
                Compounding.SIMPLE);
        if (!irs.isFloating(leg)) {
            return SwapLegInput.fixed(schedule, irs.interestRate(leg) / 100.);
        }
        FloatingRateTerms terms = irs.floatingTerms(leg);
        // curva senza spread di credito: serve solo a leggere i tassi a termine dell'indice
        DiscountCurve projection = checkDate(projectionCurveCode, marketDataService.getYieldCurve(projectionCurveCode), valuationDate);
        return SwapLegInput.floating(schedule,
                new FloatingCouponProjector.Terms(terms.getSpread(), null, terms.indexMonths(),
                        terms.getFixingLagDays() == null ? 0 : terms.getFixingLagDays(), irs.daycount(leg), irs.frequency(leg)),
                projection);
    }

    private static DiscountCurve checkDate(String code, DiscountCurve curve, LocalDate valuationDate) {
        if (curve.getValuationDate().isAfter(valuationDate)) {
            throw new IllegalArgumentException("Curve " + code + " is dated " + curve.getValuationDate()
                    + ", after valuationDate " + valuationDate);
        }
        return curve;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
