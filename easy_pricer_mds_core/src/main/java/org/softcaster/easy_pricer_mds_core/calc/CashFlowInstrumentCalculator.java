package org.softcaster.easy_pricer_mds_core.calc;

/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.softcaster.core.data.AcDcBcyLinkDAO;
import org.softcaster.core.data.FltSecurityMasterData;
import org.softcaster.core.data.MasterData;
import org.softcaster.core.data.MarketQuote;
import org.softcaster.core.data.SecurityMasterData;
import org.softcaster.core.data.SecurityMasterDataDAO;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.MarketDataNotFoundException;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.dto.PricingRequest;
import org.softcaster.easy_pricer_mds_core.dto.PricingResponse;
import org.softcaster.easy_pricer_mds_core.helpers.FltSecurityMasterDataHelper;
import org.softcaster.engine.analytics.FRBPricer;
import org.softcaster.engine.analytics.XRBPricer;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.dto.CashFlowAnalytics;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.FRBInput;
import org.softcaster.engine.dto.FRBResult;
import org.softcaster.engine.dto.FloatingCouponSpec;
import org.softcaster.engine.dto.XRBInput;
import org.softcaster.engine.dto.XRBResult;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CouponProjectionMethod;
import org.softcaster.engine.enums.CurveRole;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.YieldConvention;
import org.springframework.stereotype.Service;

// package e import come nel file originale
// + import java.util.List;
// + import java.util.NoSuchElementException;
// + import java.util.Objects;
/**
 * Costruisce gli input dei pricer a partire dall'anagrafica titoli e invoca i
 * pricer dell'engine per gli strumenti con cash flow.
 *
 * Errori: - NoSuchElementException -> titolo non trovato (REST: 404) -
 * IllegalArgumentException -> dati di input non validi o tipo di titolo errato
 * (REST: 400)
 */
@Service("cashFlowInstrumentCalculator")
public class CashFlowInstrumentCalculator {

    private static final Logger log = LoggerFactory.getLogger(CashFlowInstrumentCalculator.class);

    /**
     * Valore di 1 basis point nell'unita' in cui sono espressi i yield. 0.01 se
     * il yield e' in percentuale (4.25), 0.0001 se e' in decimale (0.0425).
     * VERIFICARE contro l'unita' restituita da XRBResult.analytics().yield().
     */
    private static final double ONE_BP = 0.01;

    private final SecurityMasterDataDAO smdDAO;
    private final XRBPricer xrbPricer;
    private final FRBPricer frbPricer;
    private final FltSecurityMasterDataHelper fltHelper;
    // prezzo teorico: curva di sconto del titolo
    private final MarketDataService marketDataService;
    private final AcDcBcyLinkDAO acDcBcyLinkDAO;

    public CashFlowInstrumentCalculator(SecurityMasterDataDAO smdDAO,
            XRBPricer xrbPricer,
            FRBPricer frbPricer,
            FltSecurityMasterDataHelper fltHelper,
            MarketDataService marketDataService,
            AcDcBcyLinkDAO acDcBcyLinkDAO) {
        this.smdDAO = Objects.requireNonNull(smdDAO);
        this.xrbPricer = Objects.requireNonNull(xrbPricer);
        this.frbPricer = Objects.requireNonNull(frbPricer);
        this.fltHelper = Objects.requireNonNull(fltHelper);
        this.marketDataService = Objects.requireNonNull(marketDataService);
        this.acDcBcyLinkDAO = Objects.requireNonNull(acDcBcyLinkDAO);
    }

    // ------------------------------------------------------------------------
    // -- Fixed Rate Bond
    // ------------------------------------------------------------------------
    public XRBInput getXRBInput(String code, LocalDate officialDate, double cleanPrice) {
        return getXRBInput(officialDate, cleanPrice, loadSecurity(code));
    }

    public XRBInput getXRBInput(String code, LocalDate officialDate, double cleanPrice, YieldConvention convention) {
        return getXRBInput(officialDate, cleanPrice, loadSecurity(code), convention);
    }

    public XRBInput getXRBInput(LocalDate officialDate, double cleanPrice, SecurityMasterData smd) {
        return getXRBInput(officialDate, cleanPrice, smd, YieldConvention.ANNUAL);
    }

    /**
     * @param convention convenzione di yield/duration/DV01; null = ANNUAL
     */
    public XRBInput getXRBInput(LocalDate officialDate, double cleanPrice, SecurityMasterData smd,
            YieldConvention convention) {
        CashFlowSchedule schedule = fixedSchedule(smd);
        return new XRBInput(smd.getCode(), valuationDate(smd, officialDate), cleanPrice, schedule, convention);
    }

    public XRBResult fixedIncomeValuation(XRBInput input) {
        return xrbPricer.calculate(Objects.requireNonNull(input, "input"));
    }

    // ------------------------------------------------------------------------
    // -- Floating Rate Bond
    // ------------------------------------------------------------------------
    public FRBInput getFRBInput(String code, LocalDate officialDate, double cleanPrice, FloatingCouponSpec spec) {
        SecurityMasterData smd = loadSecurity(code);
        if (!(smd instanceof FltSecurityMasterData flt)) {
            throw new IllegalArgumentException("Il titolo " + code + " non e' un floating rate bond");
        }
        return getFRBInput(officialDate, cleanPrice, spec, flt);
    }

    public FRBInput getFRBInput(LocalDate officialDate, double cleanPrice, FloatingCouponSpec spec,
            FltSecurityMasterData flt) {
        Objects.requireNonNull(flt, "securityMasterData");
        requireCashFlows(flt);
        // le cedole future vengono proiettate qui (mds_core), l'engine riceve flussi completi
        List<CashFlow> flows = fltHelper.completeFltSecurityCashFlow(flt);
        CashFlowSchedule schedule = new CashFlowSchedule(flows, flt.getAccrualDaycount(),
                flt.getFrequency(), flt.getCompounding());
        return new FRBInput(flt.getCode(), valuationDate(flt, officialDate), cleanPrice, schedule, spec);
    }

    public FRBResult fltIncomeValuation(FRBInput input) {
        return frbPricer.calculate(Objects.requireNonNull(input, "input"));
    }

    // ------------------------------------------------------------------------
    // -- Calcoli di supporto
    // ------------------------------------------------------------------------
    public double getAccruals(SecurityMasterData smd, LocalDate accrualDate) {
        CashFlowSchedule s = fixedSchedule(smd);
        return xrbPricer.calculateAccruedInterest(s.flows(), accrualDate, s.daycount(), s.frequency());
    }

    public double getZSpread(SecurityMasterData smd, double dirtyPrice,
            LocalDate valuationDate, DiscountCurve curve) {
        Objects.requireNonNull(curve, "curve");
        CashFlowSchedule s = fixedSchedule(smd);
        return xrbPricer.calculateZSpread(s.flows(), dirtyPrice, valuationDate, curve);
    }

    /**
     * Riprezza il titolo con il yield spostato di {@code basisPoints}.
     * {@code ytm} deve essere nella stessa unita' usata da ONE_BP e nella
     * convenzione ANNUAL (con COUPON_FREQUENCY convertirlo prima con
     * CashFlowHelper.toAnnualYield).
     *
     * @param smd
     * @param officialDate
     * @param ytm
     * @param basisPoints
     * @return
     */
    public double repriceBondForYieldShift(SecurityMasterData smd, LocalDate officialDate,
            double ytm, double basisPoints) {
        CashFlowSchedule s = fixedSchedule(smd);
        double shiftedYield = ytm + basisPoints * ONE_BP;
        return xrbPricer.calculatePrice(s.flows(), shiftedYield, valuationDate(smd, officialDate),
                s.daycount(), s.compounding(), s.frequency());
    }

    public double calculatePrice(SecurityMasterData smd, LocalDate officialDate, DiscountCurve curve) {
        Objects.requireNonNull(curve, "curve");
        CashFlowSchedule s = fixedSchedule(smd);
        return xrbPricer.calculatePrice(s.flows(), curve, valuationDate(smd, officialDate),
                s.daycount(), s.frequency());
    }

    // ------------------------------------------------------------------------
    // -- Entry point REST
    // ------------------------------------------------------------------------
    public PricingResponse bondValuation(PricingRequest request) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(request.referenceDate, "referenceDate");
        Objects.requireNonNull(request.referencePrice, "referencePrice");
        SecurityMasterData smd = loadSecurity(request.isin);
        if (smd instanceof FltSecurityMasterData flt) {
            return fltValuation(request, flt);
        }
        XRBInput input = getXRBInput(request.referenceDate, request.referencePrice, smd,
                request.yieldConvention);
        XRBResult result = fixedIncomeValuation(input);
        CashFlowAnalytics a = result.analytics();

        PricingResponse response = new PricingResponse();
        response.accruedInterest = a.accruedInterest();
        response.convexity = a.convexity();
        response.dv01 = a.dv01();
        response.modifiedDuration = a.modifiedDuration();
        response.yieldToMaturity = a.yield();
        addTheoreticalPrice(request, smd, fixedSchedule(smd), response);
        // Restano null (non calcolati per un fixed rate bond):
        // macaulayDuration, discountMargin, marginDuration, presentValue,
        // shortBondYield, yieldToMaturityPV.
        return response;
    }

    /**
     * Titolo a tasso variabile: le cedole future vengono dalla curva indicata
     * (projectionCurve) o, se vuota, dal metodo in anagrafica: FORWARD_CURVE =
     * curva del titolo, LAST_COUPON = tasso dell'ultima cedola fissata,
     * CURRENT_INDEX = ultimo fixing dell'indice alla data indicata (o il
     * livello scritto nella request) + spread; gli altri metodi danno errore. Lo sconto del
     * prezzo teorico e' quello dei titoli a tasso fisso. Rendimento, duration e
     * DV01 sono sui flussi proiettati, a cedole ferme.
     */
    private PricingResponse fltValuation(PricingRequest request, FltSecurityMasterData flt) {
        requireCashFlows(flt);
        if (flt.getSpread() == null || flt.getFixingLagDays() == null) {
            throw new IllegalArgumentException("Spread or fixing lag missing for " + flt.getCode());
        }
        LocalDate valuationDate = valuationDate(flt, request.referenceDate);
        boolean curveChosen = request.projectionCurve != null && !request.projectionCurve.isBlank();
        CouponProjectionMethod method = curveChosen ? CouponProjectionMethod.FORWARD_CURVE : fltHelper.projectionMethod(flt);
        String curveCode = null;
        List<CashFlow> flows;
        double referenceRate;
        LocalDate fixingDate = null;
        if (method == CouponProjectionMethod.LAST_COUPON) {
            flows = fltHelper.repeatLastCoupon(flt);
            referenceRate = request.referenceRate != null ? request.referenceRate
                    : fltHelper.lastCouponRate(flt) - flt.getSpread();
        } else if (method == CouponProjectionMethod.CURRENT_INDEX) {
            if (request.referenceRate != null) {
                referenceRate = request.referenceRate;
            } else {
                MarketQuote fixing = fltHelper.currentFixing(flt, request.referenceDate);
                referenceRate = fixing.getPrice().doubleValue();
                fixingDate = fixing.getBusinessDate();
            }
            flows = fltHelper.atIndexRate(flt, referenceRate);
        } else {
            curveCode = curveChosen ? request.projectionCurve : fltHelper.projectionCurveCode(flt);
            if (curveCode == null) {
                throw new IllegalArgumentException("No projection curve linked to " + flt.getCode() + ": choose one");
            }
            // le cedole non contengono il rischio emittente: niente curve con spread
            if (!(loadCurve(curveCode, valuationDate) instanceof YieldCurve projectionCurve)) {
                throw new IllegalArgumentException("Curve " + curveCode + " includes a credit spread: it cannot project the coupons");
            }
            flows = fltHelper.project(flt, projectionCurve);
            referenceRate = request.referenceRate != null ? request.referenceRate
                    : projectionCurve.getForwardRate(valuationDate, valuationDate.plusMonths(fltHelper.indexMonths(flt)),
                            DaycountBasis.ACT_360, Compounding.SIMPLE);
        }
        CashFlowSchedule schedule = new CashFlowSchedule(flows, flt.getAccrualDaycount(),
                flt.getFrequency(), flt.getCompounding());
        FRBResult result = fltIncomeValuation(new FRBInput(flt.getCode(), valuationDate, request.referencePrice, schedule,
                new FloatingCouponSpec(referenceRate, flt.getSpread(), method, curveCode, null)));
        CashFlowAnalytics a = result.analytics();

        PricingResponse response = new PricingResponse();
        response.accruedInterest = a.accruedInterest();
        response.yieldToMaturity = a.yield();
        response.modifiedDuration = a.modifiedDuration();
        response.dv01 = a.dv01();
        response.discountMargin = result.discountMargin();
        response.marginDuration = result.marginDuration();
        response.realMarginDuration = result.realMarginDuration();
        response.projectionMethod = method.getCode();
        response.projectionCurve = curveCode;
        response.referenceRate = referenceRate;
        response.indexFixingDate = fixingDate;
        addTheoreticalPrice(request, flt, schedule, response);
        return response;
    }

    /**
     * Prezzo secco dai flussi scontati sulla curva indicata (yieldCurve) o, se
     * vuota, su quella DISCOUNT collegata al titolo, la stessa del MtM. Con la
     * curva collegata mancante o non disponibile il resto della valutazione
     * vale comunque e il prezzo teorico resta null; una curva indicata e non
     * utilizzabile e' invece un errore.
     */
    private void addTheoreticalPrice(PricingRequest request, SecurityMasterData smd, CashFlowSchedule schedule,
            PricingResponse response) {
        if (request.yieldCurve != null && !request.yieldCurve.isBlank()) {
            setTheoreticalPrice(request, smd, schedule, request.yieldCurve, response);
            return;
        }
        try {
            String linked = acDcBcyLinkDAO.findCurveCode(smd, CurveRole.DISCOUNT).orElse(null);
            if (linked != null) {
                setTheoreticalPrice(request, smd, schedule, linked, response);
            }
        } catch (RuntimeException e) {
            log.warn("Theoretical price of {} not calculated: {}", smd.getCode(), e.getMessage());
        }
    }

    /**
     * Curva dalla cache, utilizzabile alla data di regolamento.
     */
    private DiscountCurve loadCurve(String curveCode, LocalDate valuationDate) {
        DiscountCurve curve;
        try {
            curve = marketDataService.getDiscountCurve(curveCode);
        } catch (MarketDataNotFoundException e) {
            throw new NoSuchElementException(e.getMessage());
        }
        if (curve.getValuationDate().isAfter(valuationDate)) {
            throw new IllegalArgumentException("Curve " + curveCode + " is dated " + curve.getValuationDate()
                    + ", after the settlement date " + valuationDate);
        }
        return curve;
    }

    private void setTheoreticalPrice(PricingRequest request, SecurityMasterData smd, CashFlowSchedule schedule,
            String curveCode, PricingResponse response) {
        LocalDate valuationDate = valuationDate(smd, request.referenceDate);
        double price = xrbPricer.calculatePrice(schedule.flows(), loadCurve(curveCode, valuationDate), valuationDate,
                schedule.daycount(), schedule.frequency());
        if (!Double.isFinite(price)) {
            throw new IllegalArgumentException("No theoretical price of " + smd.getCode() + " on curve " + curveCode);
        }
        response.discountCurve = curveCode;
        response.theoreticalPrice = price;
        response.priceDifference = request.referencePrice - price;
    }

    // ------------------------------------------------------------------------
    // -- Helper privati
    // ------------------------------------------------------------------------
    private SecurityMasterData loadSecurity(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Codice titolo mancante");
        }
        SecurityMasterData smd = smdDAO.findByCodeWithCashFlowAndHolidays(code);
        if (smd == null) {
            throw new NoSuchElementException("Titolo non trovato: " + code);
        }
        return smd;
    }

    private static void requireCashFlows(SecurityMasterData smd) {
        if (smd.getCashFlows() == null || smd.getCashFlows().isEmpty()) {
            throw new IllegalArgumentException("Il titolo " + smd.getCode() + " non ha cash flow");
        }
    }

    /**
     * Unico punto in cui si costruisce lo schedule di un titolo a tasso fisso.
     */
    private static CashFlowSchedule fixedSchedule(SecurityMasterData smd) {
        Objects.requireNonNull(smd, "securityMasterData");
        requireCashFlows(smd);
        List<CashFlow> flows = Utils.convertCashFlow(smd.getCashFlows());
        return new CashFlowSchedule(flows, smd.getAccrualDaycount(),
                smd.getFrequency(), smd.getCompounding());
    }

    /**
     * Unico punto in cui si calcola la valuation date.
     *
     * @param smd
     * @param officialDate
     * @return
     */
    public static LocalDate valuationDate(MasterData smd, LocalDate officialDate) {
        Objects.requireNonNull(officialDate, "officialDate");
        Calendar calendar = new Calendar(smd.getCurrencyList());
        return calendar.getNextBusinessDate(officialDate, smd.getBusinessDays());
    }
}
