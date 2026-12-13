/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core.calc;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.softcaster.core.data.BondFutureMasterData;
import org.softcaster.core.data.BondFutureMasterDataDAO;
import org.softcaster.core.data.DeliverableBonds;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.core.data.SecurityMasterData;
import org.softcaster.core.data.SecurityMasterDataDAO;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.dto.BasisTradeRequest;
import org.softcaster.easy_pricer_mds_core.dto.BasisTradeResponse;
import org.softcaster.easy_pricer_mds_core.dto.PricingRequest;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.dto.XRBInput;
import org.softcaster.easy_pricer_mds_core.dto.PricingResponse;
import org.softcaster.engine.analytics.XRBForwardPricer;
import org.softcaster.engine.curve.CurveNode;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.dto.BondFutureHedge;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.XRBResult;
import org.softcaster.engine.enums.YieldConvention;
import org.softcaster.engine.dto.DeliverableBond;
import org.softcaster.engine.dto.DeliveryOptionResult;
import org.softcaster.engine.dto.XRBForwardInput;
import org.softcaster.engine.dto.XRBForwardResult;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.DaycountBasis;

/**
 * Costruisce l'input del BondForwardPricer per un bond future (es. Mini BTP
 * 10y): carica la scadenza del future (BondFutureMasterData) con testata e paniere
 * consegnabile, prezzi a pronti dei
 * titoli, curva repo, e calcola le date di regolamento.
 *
 * Creato come @Bean in MdsCoreAutoConfiguration: nessuna annotazione @Service.
 *
 * Errori: - NoSuchElementException -> future o curva non trovati (REST: 404) -
 * IllegalArgumentException -> dati non validi (REST: 400) -
 * IllegalStateException -> nessun titolo del paniere utilizzabile
 */
public class BondForwardCalculator {

    private static final Logger log = LoggerFactory.getLogger(BondForwardCalculator.class);

    /**
     * Base del repo se la valuta non ne ha una: convenzione EUR. La base del
     * repo e' quella del mercato monetario della valuta (currency.daycount:
     * ACT/360 per EUR, USD, CHF; ACT/365 per CAD, GBP, JPY, AUD).
     */
    private static final DaycountBasis DEFAULT_REPO_DAYCOUNT = DaycountBasis.ACT_360;

    private final BondFutureMasterDataDAO bondFutureMasterDataDAO;
    private final SecurityMasterDataDAO smdDAO;
    private final InstrumentQuoteDAO instrumentQuoteDAO;
    private final MarketDataService marketDataService;
    private final XRBForwardPricer bondForwardPricer;
    // titolo coperto nella copertura con il future
    private final CashFlowInstrumentCalculator cashFlowInstrumentCalculator;
    // superficie del contratto (volatilita' di prezzo) per l'opzione di consegna senza volatilita' nella request
    private final VolatilityProvider volatilityProvider;

    public BondForwardCalculator(BondFutureMasterDataDAO bondFutureMasterDataDAO,
            SecurityMasterDataDAO smdDAO,
            InstrumentQuoteDAO instrumentQuoteDAO,
            MarketDataService marketDataService,
            XRBForwardPricer bondForwardPricer,
            CashFlowInstrumentCalculator cashFlowInstrumentCalculator,
            VolatilityProvider volatilityProvider) {
        this.volatilityProvider = Objects.requireNonNull(volatilityProvider);
        this.bondFutureMasterDataDAO = Objects.requireNonNull(bondFutureMasterDataDAO);
        this.smdDAO = Objects.requireNonNull(smdDAO);
        this.instrumentQuoteDAO = Objects.requireNonNull(instrumentQuoteDAO);
        this.marketDataService = Objects.requireNonNull(marketDataService);
        this.bondForwardPricer = Objects.requireNonNull(bondForwardPricer);
        this.cashFlowInstrumentCalculator = Objects.requireNonNull(cashFlowInstrumentCalculator);
    }

    // ------------------------------------------------------------------------
    // -- Costruzione input
    // ------------------------------------------------------------------------
    /**
     * Input con la curva repo recuperata dal MarketDataService.
     *
     * @param futureIsin codice o ISIN della scadenza del future (BondFutureMasterData)
     * @param officialDate data di riferimento (oggi)
     * @param repoCurveCode codice della curva repo
     * @param quotedFuturePrice prezzo quotato del future, oppure null per il
     * solo prezzo teorico
     * @return
     */
    public XRBForwardInput getBondForwardInput(String futureIsin, LocalDate officialDate,
            String repoCurveCode, Double quotedFuturePrice) {
        Basket basket = loadBasket(futureIsin, officialDate);
        DiscountCurve repoCurve = loadCurve(repoCurveCode, basket.valuationDate());
        return toInput(futureIsin, basket, repoCurve, quotedFuturePrice);
    }

    public XRBForwardInput getBondForwardInput(String futureIsin, LocalDate officialDate, Double quotedFuturePrice) {
        Basket basket = loadBasket(futureIsin, officialDate);
        DiscountCurve repoCurve = loadCurve("", basket.valuationDate());
        return toInput(futureIsin, basket, repoCurve, quotedFuturePrice);
    }

    /**
     * Input con un tasso repo singolo (DECIMALE, interesse semplice nella base
     * del mercato monetario della valuta, currency.daycount),
     * trasformato in una curva a un nodo alla deliveryDate.
     *
     * @param futureIsin
     * @param officialDate
     * @param repoRate
     * @param quotedFuturePrice
     * @return
     */
    public XRBForwardInput getBondForwardInput(String futureIsin, LocalDate officialDate,
            double repoRate, Double quotedFuturePrice) {
        Basket basket = loadBasket(futureIsin, officialDate);
        DiscountCurve repoCurve = singleRateCurve(repoRate, basket);
        return toInput(futureIsin, basket, repoCurve, quotedFuturePrice);
    }

    /**
     * Bond forward OTC su un singolo titolo: paniere di un titolo con fattore
     * di conversione 1, quindi il prezzo teorico e' il prezzo secco a termine
     * (es. per il Black-76 di un'opzione su titolo).
     *
     * @param isin codice o ISIN del titolo
     * @param officialDate data di riferimento (oggi)
     * @param deliveryDate data valuta a termine
     * @param cleanPrice prezzo secco a pronti; null o <= 0 = quotazione in anagrafica
     * @param repoCurveCode curva repo; se vuota si usa repoRate
     * @param repoRate tasso repo (DECIMALE, interesse semplice nella base della valuta)
     * @return
     */
    public XRBForwardInput getSingleBondForwardInput(String isin, LocalDate officialDate, LocalDate deliveryDate,
            Double cleanPrice, String repoCurveCode, Double repoRate) {
        Objects.requireNonNull(officialDate, "officialDate");
        Objects.requireNonNull(deliveryDate, "deliveryDate");
        // flussi e festivita' della valuta (calendario del regolamento) caricati in sessione
        SecurityMasterData smd;
        try {
            smd = smdDAO.findByCodeWithCashFlowAndHolidays(isin);
        } catch (NoSuchElementException ex) {
            throw new NoSuchElementException("Titolo non trovato: " + isin);
        }
        if (smd.getCashFlows() == null || smd.getCashFlows().isEmpty()) {
            throw new IllegalArgumentException("Flussi mancanti per " + isin);
        }
        double spot;
        if (cleanPrice != null && cleanPrice > 0) {
            spot = cleanPrice;
        } else {
            InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(smd.getIsin());
            if (quote == null) {
                throw new IllegalArgumentException("Prezzo mancante per " + isin);
            }
            spot = spotCleanPrice(quote);
        }
        CashFlowSchedule schedule = new CashFlowSchedule(Utils.convertCashFlow(smd.getCashFlows()),
                smd.getAccrualDaycount(), smd.getFrequency(), smd.getCompounding());

        LocalDate valuationDate = new Calendar(smd.getCurrency()).getNextBusinessDate(officialDate, smd.getBusinessDays());
        if (!deliveryDate.isAfter(valuationDate)) {
            throw new IllegalArgumentException("Data a termine " + deliveryDate + " non successiva al regolamento a pronti "
                    + valuationDate + " per " + isin);
        }
        Basket basket = new Basket(smd.getCurrency(), valuationDate, deliveryDate, repoDaycount(smd.getCurrency()),
                List.of(new DeliverableBond(smd.getIsin(), schedule, spot, 1.0)));

        DiscountCurve repoCurve;
        if (repoCurveCode != null && !repoCurveCode.isBlank()) {
            repoCurve = loadCurve(repoCurveCode, valuationDate);
        } else if (repoRate != null) {
            repoCurve = singleRateCurve(repoRate, basket);
        } else {
            throw new IllegalArgumentException("Tasso o curva repo mancante (domesticRate / domesticRCurve)");
        }
        return toInput(smd.getIsin(), basket, repoCurve, null);
    }

    // ------------------------------------------------------------------------
    // -- Valutazione
    // ------------------------------------------------------------------------
    public XRBForwardResult bondFwdValuation(XRBForwardInput input) {
        return bondForwardPricer.calculate(Objects.requireNonNull(input, "input"));
    }

    /**
     * Entry point REST: curva repo (domesticRCurve) se indicata, altrimenti
     * tasso repo singolo (domesticRate).
     *
     * @param request
     * @return
     */
    public PricingResponse bondFwdValuation(PricingRequest request) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(request.referenceDate, "referenceDate");
        // prezzo del future: quello indicato, altrimenti la quotazione in anagrafica (null = solo prezzo teorico)
        boolean priceFromQuote = request.referencePrice == null || request.referencePrice <= 0;
        InstrumentQuote futureQuote = priceFromQuote ? futureQuoteEntity(bondFutureMasterDataDAO.getByCodeOrIsin(request.isin)) : null;
        Double quoted = !priceFromQuote ? request.referencePrice
                : futureQuote != null && futureQuote.getBid() != null && futureQuote.getBid() > 0 ? futureQuote.getBid() : null;

        XRBForwardInput input;
        if (request.domesticRCurve != null && !request.domesticRCurve.isBlank()) {
            input = getBondForwardInput(request.isin, request.referenceDate, request.domesticRCurve, quoted);
        } else if (request.domesticRate != null) {
            input = getBondForwardInput(request.isin, request.referenceDate, request.domesticRate.doubleValue(), quoted);
        } else {
            throw new IllegalArgumentException("Tasso o curva repo mancante (domesticRate / domesticRCurve)");
        }
        XRBForwardResult result = bondFwdValuation(input);

        PricingResponse response = new PricingResponse();
        response.theoreticalPrice = result.theoreticalPrice();
        response.quotedFuturePrice = quoted;
        response.termRepoRate = result.termRepoRate();
        response.ctd = result.ctdIsin();
        response.ctdYield = result.ctd().yield();
        response.ctdModifiedDuration = result.ctd().modifiedDuration();
        response.ctdDv01 = result.ctd().dv01();
        response.ctdNetBasis = result.ctd().netBasis();
        response.ctdImpliedRepo = result.ctd().impliedRepo();
        response.futureDv01 = result.futureDv01();
        // formato del prezzo dall'anagrafica del contratto (32esimi per i future CME su Treasury)
        response.priceDisplay = bondFutureMasterDataDAO.getByCodeOrIsin(request.isin).getPriceDisplay().getCode();

        // opzione di qualita' del venditore: volatilita' dei rendimenti dalla request,
        // altrimenti dalla superficie del contratto (se c'e')
        Double yieldVolatilityBp = request.yieldVolatilityBp;
        if (yieldVolatilityBp != null && yieldVolatilityBp > 0) {
            response.volatilitySource = "request";
        } else {
            yieldVolatilityBp = surfaceYieldVolatilityBp(request, input, result, response);
        }
        if (yieldVolatilityBp != null && yieldVolatilityBp > 0) {
            DeliveryOptionResult option = bondForwardPricer.deliveryOption(input, result,
                    yieldVolatilityBp / 10_000.0);
            response.yieldVolatilityBp = yieldVolatilityBp;
            response.deliveryOptionValue = option.optionValue();
            response.optionAdjustedPrice = option.optionAdjustedPrice();
            response.optionAdjustedBasis = option.optionAdjustedBasis();
            response.futureDv01OptionAdjusted = option.futureDv01OptionAdjusted();
            response.ctdProbabilities = option.ctdProbabilities();
        }

        // copertura solo con titolo e nominale indicati (nominale vuoto o zero = nessuna copertura)
        boolean hedge = request.hedgeIsin != null && !request.hedgeIsin.isBlank()
                && request.hedgeNominal != null && request.hedgeNominal != 0.0;
        if (hedge) {
            addHedge(request, result, response);
        }

        // prezzi di quotazione di un giorno diverso dalla data di riferimento (paniere, titolo coperto)
        List<String> warnings = basketQuoteWarnings(request.isin, request.referenceDate);
        // prezzo del future preso dall'anagrafica (campo vuoto): se ne controlla la data;
        // un prezzo indicato a mano vale per la data di riferimento
        if (priceFromQuote && quoted != null) {
            checkQuoteDate(warnings, request.isin, futureQuote, request.referenceDate);
        }
        if (hedge && (request.hedgePrice == null || request.hedgePrice <= 0)) {
            checkQuoteDate(warnings, response.hedgeIsin, instrumentQuoteDAO.findByMasterDataCode(response.hedgeIsin),
                    request.referenceDate);
        }
        response.quoteWarnings = warnings.isEmpty() ? null : warnings;
        return response;
    }

    /**
     * Volatilita' dei rendimenti (bp annui) dalla superficie del contratto
     * (volatility_surface con il future come sottostante, es. FV-VOL su ZFH7
     * dai grafici QuikVol): volatilita' di Black del prezzo del future
     * all'ATM (prezzo quotato, altrimenti teorico) e alla consegna, portata in
     * rendimento con la DV01 del future, sigma_y = sigma_P x F / DV01 (DV01 per
     * 1 bp su 100 di nominale). Null se il contratto non ha superficie; con
     * una superficie troppo vecchia (max_age_days) l'opzione non si calcola e
     * volatilitySource lo dice.
     */
    private Double surfaceYieldVolatilityBp(PricingRequest request, XRBForwardInput input, XRBForwardResult result,
            PricingResponse response) {
        double dv01 = result.futureDv01();
        if (!(dv01 > 0)) {
            return null;
        }
        Integer futureId = bondFutureMasterDataDAO.getByCodeOrIsin(request.isin).getIdMasterData();
        Optional<VolatilityProvider.SurfaceData> surface;
        try {
            surface = volatilityProvider.surface(futureId, request.referenceDate);
        } catch (IllegalStateException ex) {
            log.warn("Delivery option of {} not computed: {}", request.isin, ex.getMessage());
            response.volatilitySource = ex.getMessage();
            return null;
        }
        if (surface.isEmpty()) {
            return null;
        }
        double future = input.quotedFuturePrice() != null && input.quotedFuturePrice() > 0
                ? input.quotedFuturePrice() : result.theoreticalPrice();
        double priceVol = surface.get().surface().volatility(input.deliveryDate(), future);
        double bp = priceVol * future / dv01;
        response.volatilitySource = surface.get().describe() + String.format(java.util.Locale.ROOT,
                " (price vol %.2f%% at %.4f)", 100 * priceVol, future);
        log.info("{}: yield volatility {} bp from {}", request.isin, Math.round(bp * 10) / 10.0, response.volatilitySource);
        return bp;
    }

    /**
     * Copertura DV01 del titolo request.hedgeIsin con il future: il titolo e'
     * valutato con XRBPricer in convenzione COUPON_FREQUENCY, la stessa del CTD
     * in XRBForwardPricer, cosi' i due DV01 sono confrontabili.
     */
    private void addHedge(PricingRequest request, XRBForwardResult result, PricingResponse response) {
        SecurityMasterData smd = loadBond(request.hedgeIsin);
        double price = bondCleanPrice(smd, request.hedgePrice);
        XRBResult bond = cashFlowInstrumentCalculator.fixedIncomeValuation(
                cashFlowInstrumentCalculator.getXRBInput(request.referenceDate, price, smd,
                        YieldConvention.COUPON_FREQUENCY));

        double contractValue = contractValue(bondFutureMasterDataDAO.getByCodeOrIsin(request.isin));
        BondFutureHedge h = result.hedge(bond.analytics().dv01(), request.hedgeNominal, contractValue);

        response.hedgeIsin = smd.getIsin();
        response.hedgePrice = price;
        response.hedgeYield = bond.analytics().yield();
        response.hedgeModifiedDuration = bond.analytics().modifiedDuration();
        response.hedgeDv01 = h.bondDv01();
        response.hedgeRatio = h.hedgeRatio();
        response.hedgePositionDv01 = h.positionDv01();
        response.contractDv01 = h.contractDv01();
        response.contractValue = contractValue;
        response.hedgeContractsExact = h.exactContracts();
        response.hedgeContracts = h.contracts();
        response.hedgeResidualDv01 = h.residualDv01();
    }

    // ------------------------------------------------------------------------
    // -- Basis trade
    // ------------------------------------------------------------------------
    private static final List<Double> DEFAULT_YIELD_SHIFTS_BP = List.of(-20., -10., 0., 10., 20.);
    private static final List<Double> DEFAULT_SPREAD_SHIFTS_BP = List.of(0.);

    /**
     * Basis trade: acquisto del titolo finanziato al repo e vendita dei future
     * in copertura DV01 (contratti arrotondati, fissati all'ingresso e al roll
     * nello scenario base), chiusura alla data di uscita.
     *
     * Ipotesi dello scenario (analisi all'orizzonte): fino all'uscita, roll
     * compreso, i rendimenti restano quelli di ingresso; lo shift (convenzione
     * semestrale, come il CTD) e lo spread si applicano alla data di uscita; ogni titolo
     * del paniere e il titolo acquistato si valutano al proprio yield di
     * ingresso + shift (+ spread per il titolo acquistato); il future vale il
     * prezzo teorico del paniere scenario (anche con cambio di CTD) piu' lo
     * scostamento quotato/teorico dell'ingresso, che si annulla linearmente
     * fino alla consegna. Non considerati: finanziamento dei margini, costi,
     * denaro/lettera.
     *
     * @param req
     * @return
     */
    public BasisTradeResponse basisTrade(BasisTradeRequest req) {
        Objects.requireNonNull(req, "request");
        if (req.futureIsin == null || req.futureIsin.isBlank()) {
            throw new IllegalArgumentException("Future missing");
        }
        if (req.nominal == null || req.nominal == 0.0) {
            throw new IllegalArgumentException("Nominal missing");
        }
        if (req.entryDate == null || req.exitDate == null || !req.exitDate.isAfter(req.entryDate)) {
            throw new IllegalArgumentException("Exit date must follow entry date");
        }
        boolean roll = req.rollFutureIsin != null && !req.rollFutureIsin.isBlank();
        if (roll != (req.rollDate != null)) {
            throw new IllegalArgumentException("Roll future and roll date must be given together");
        }
        double nominal = req.nominal;

        BondFutureMasterData fut1 = bondFutureMasterDataDAO.getByCodeOrIsin(req.futureIsin);
        BondFutureMasterData fut2 = roll ? bondFutureMasterDataDAO.getByCodeOrIsin(req.rollFutureIsin) : null;
        LocalDate last1 = fut1.getLastTradingLocalDate();
        if (roll) {
            if (!req.rollDate.isAfter(req.entryDate) || req.rollDate.isAfter(last1)) {
                throw new IllegalArgumentException("Roll date must be after entry and not after the last trading day of "
                        + fut1.getCode() + " (" + last1 + ")");
            }
            LocalDate last2 = fut2.getLastTradingLocalDate();
            if (!req.exitDate.isAfter(req.rollDate) || req.exitDate.isAfter(last2)) {
                throw new IllegalArgumentException("Exit date must be after the roll date and not after the last trading day of "
                        + fut2.getCode() + " (" + last2 + ")");
            }
        } else if (req.exitDate.isAfter(last1)) {
            throw new IllegalArgumentException("Exit date is after the last trading day of " + fut1.getCode()
                    + " (" + last1 + "): a roll to the next expiry is required");
        }

        // titolo acquistato: ingresso con XRBPricer in convenzione semestrale (DV01 confrontabile con il CTD)
        SecurityMasterData smd = loadBond(req.bondIsin);
        String bondIsin = smd.getIsin();
        double bondPrice0 = bondCleanPrice(smd, req.bondPrice);
        XRBInput bondIn0 = cashFlowInstrumentCalculator.getXRBInput(req.entryDate, bondPrice0, smd,
                YieldConvention.COUPON_FREQUENCY);
        XRBResult bond0 = cashFlowInstrumentCalculator.fixedIncomeValuation(bondIn0);
        CashFlowSchedule bs = bondIn0.schedule();
        LocalDate bondVal0 = bondIn0.valuationDate();
        LocalDate bondValExit = CashFlowInstrumentCalculator.valuationDate(smd, req.exitDate);
        double bondYield0 = annualYield(bs, bondPrice0, bondVal0);

        // panieri alle date di ingresso, roll e uscita (stesse date di consegna)
        Basket b1Entry = withPrice(loadBasket(req.futureIsin, req.entryDate), bondIsin, bondPrice0);
        Basket b1Close = loadBasket(req.futureIsin, roll ? req.rollDate : req.exitDate);
        Basket b2Open = roll ? loadBasket(req.rollFutureIsin, req.rollDate) : null;
        Basket b2Close = roll ? loadBasket(req.rollFutureIsin, req.exitDate) : null;

        // yield di ingresso di tutti i titoli dei panieri (prezzi quotati all'ingresso)
        Map<String, Double> entryYields = new HashMap<>();
        addEntryYields(entryYields, b1Entry);
        if (roll) {
            addEntryYields(entryYields, withPrice(loadBasket(req.rollFutureIsin, req.entryDate), bondIsin, bondPrice0));
        }
        entryYields.put(bondIsin, bondYield0);

        // curva repo fino all'ultima data utile
        LocalDate horizon = bondValExit;
        for (Basket b : roll ? List.of(b1Entry, b2Close) : List.of(b1Entry)) {
            if (b.deliveryDate().isAfter(horizon)) {
                horizon = b.deliveryDate();
            }
        }
        DiscountCurve curve;
        if (req.repoCurve != null && !req.repoCurve.isBlank()) {
            curve = loadCurve(req.repoCurve, b1Entry.valuationDate());
        } else if (req.repoRate != null) {
            curve = singleRateCurve(req.repoRate, b1Entry.valuationDate(), horizon, b1Entry.currency(),
                    b1Entry.repoDaycount());
        } else {
            throw new IllegalArgumentException("Repo rate or repo curve missing");
        }

        // future all'ingresso
        Double quoted1 = req.futurePrice != null && req.futurePrice > 0 ? req.futurePrice : futureQuote(fut1);
        XRBForwardResult r1 = bondForwardPricer.calculate(toInput(req.futureIsin, b1Entry, curve, quoted1));
        double future0 = quoted1 != null ? quoted1 : r1.theoreticalPrice();
        double richness1 = future0 - r1.theoreticalPrice();
        double cv1 = contractValue(fut1);
        long n1 = r1.hedge(bond0.analytics().dv01(), nominal, cv1).contracts();

        BasisTradeResponse resp = new BasisTradeResponse();
        // prezzi di quotazione usati all'ingresso di un giorno diverso dalla data di ingresso
        List<String> warnings = basketQuoteWarnings(req.futureIsin, req.entryDate);
        if (req.bondPrice == null || req.bondPrice <= 0) {
            checkQuoteDate(warnings, bondIsin, instrumentQuoteDAO.findByMasterDataCode(bondIsin), req.entryDate);
        }
        if (req.futurePrice == null || req.futurePrice <= 0) {
            checkQuoteDate(warnings, fut1.getCode(), futureQuoteEntity(fut1), req.entryDate);
        }
        resp.quoteWarnings = warnings.isEmpty() ? null : warnings;
        resp.entrySettlement = bondVal0;
        resp.exitSettlement = bondValExit;
        resp.bondIsin = bondIsin;
        resp.bondEntryPrice = bondPrice0;
        resp.bondEntryYield = bond0.analytics().yield();
        resp.bondDv01 = bond0.analytics().dv01();
        resp.futureIsin = fut1.getCode();
        resp.futureEntryPrice = future0;
        resp.futureTheoreticalPrice = r1.theoreticalPrice();
        resp.futureRichness = richness1;
        resp.ctdIsin = r1.ctdIsin();
        resp.ctdNetBasis = r1.ctd().netBasis();
        resp.ctdImpliedRepo = r1.ctd().impliedRepo();
        resp.contractValue = cv1;
        resp.contracts = n1;
        double growth = curve.getDiscountFactor(bondVal0) / curve.getDiscountFactor(bondValExit);
        resp.termRepoRate = (growth - 1.0) / b1Entry.repoDaycount().calculate(bondVal0, bondValExit, null);
        if (!roll && bondIsin.equals(r1.ctdIsin()) && r1.ctd().netBasis() != null) {
            resp.expectedPnlFromNetBasis = -r1.ctd().netBasis() * nominal / 100.0;
        }

        // rinnovo: contratti fissati al roll nello scenario base
        long n2 = 0;
        double cv2 = 0;
        double richness2 = req.rollFutureRichness != null ? req.rollFutureRichness : 0.0;
        if (roll) {
            LocalDate bondValRoll = CashFlowInstrumentCalculator.valuationDate(smd, req.rollDate);
            double bondPriceRoll = CashFlowHelper.calculatePrice(bs.flows(), bondYield0, bondValRoll,
                    bs.daycount(), bs.compounding(), bs.frequency());
            XRBResult bondRoll = cashFlowInstrumentCalculator.fixedIncomeValuation(
                    cashFlowInstrumentCalculator.getXRBInput(req.rollDate, bondPriceRoll, smd,
                            YieldConvention.COUPON_FREQUENCY));
            XRBForwardResult r2Base = bondForwardPricer.calculate(toInput(req.rollFutureIsin,
                    scenarioBasket(b2Open, entryYields, 0., bondIsin, 0.), curve, null));
            cv2 = contractValue(fut2);
            n2 = r2Base.hedge(bondRoll.analytics().dv01(), nominal, cv2).contracts();
            resp.rollSettlement = b2Open.valuationDate();
            resp.rollFutureIsin = fut2.getCode();
            resp.rollContractValue = cv2;
            resp.rollContracts = n2;
            resp.rollFutureRichness = richness2;
        }

        // titolo: rateo e cedole tra ingresso e uscita (cedole capitalizzate al repo)
        double accrued0 = CashFlowHelper.calculateAccruedInterest(bs.flows(), bondVal0, bs.daycount(), bs.frequency());
        double accruedExit = CashFlowHelper.calculateAccruedInterest(bs.flows(), bondValExit, bs.daycount(), bs.frequency());
        double coupons = 0.0;
        for (CashFlow cf : bs.flows()) {
            if (cf.paymentDate().isAfter(bondVal0) && !cf.paymentDate().isAfter(bondValExit)) {
                coupons += cf.getTotalAmount() * curve.getDiscountFactor(cf.paymentDate())
                        / curve.getDiscountFactor(bondValExit);
            }
        }
        double scale = nominal / 100.0;
        double couponIncome = (accruedExit - accrued0 + coupons) * scale;
        double financing = -(bondPrice0 + accrued0) * (growth - 1.0) * scale;
        int bondPeriods = CashFlowHelper.yieldPeriodsPerYear(YieldConvention.COUPON_FREQUENCY,
                bs.compounding(), bs.frequency());

        // costi: meta' spread a ogni compravendita (titolo: ingresso e uscita; future: apertura e
        // chiusura di ogni scadenza), commissione per contratto e per lato
        double bondBidAsk = nonNegative(req.bondBidAsk, "Bond bid/ask");
        double futureBidAsk = nonNegative(req.futureBidAsk, "Future bid/ask");
        double fee = nonNegative(req.feePerContract, "Fee per contract");
        resp.bondTradingCost = -bondBidAsk * Math.abs(nominal) / 100.0;
        resp.futureTradingCost = -futureBidAsk / 100.0 * (Math.abs(n1) * cv1 + Math.abs(n2) * cv2);
        resp.feeCost = -2.0 * fee * (Math.abs(n1) + Math.abs(n2));
        resp.totalCosts = resp.bondTradingCost + resp.futureTradingCost + resp.feeCost;

        List<Double> yieldShifts = req.yieldShiftsBp == null || req.yieldShiftsBp.isEmpty()
                ? DEFAULT_YIELD_SHIFTS_BP : req.yieldShiftsBp;
        List<Double> spreadShifts = req.spreadShiftsBp == null || req.spreadShiftsBp.isEmpty()
                ? DEFAULT_SPREAD_SHIFTS_BP : req.spreadShiftsBp;

        for (double spread : spreadShifts) {
            for (double shift : yieldShifts) {
                BasisTradeResponse.Scenario s = new BasisTradeResponse.Scenario();
                s.yieldShiftBp = shift;
                s.spreadShiftBp = spread;

                double yExit = shiftedAnnualYield(bondYield0, shift + spread, bondPeriods);
                s.bondExitPrice = CashFlowHelper.calculatePrice(bs.flows(), yExit, bondValExit,
                        bs.daycount(), bs.compounding(), bs.frequency());
                s.bondPricePnl = (s.bondExitPrice - bondPrice0) * scale;
                s.couponIncome = couponIncome;
                s.financingCost = financing;
                s.carry = couponIncome + financing;

                // future di ingresso: chiuso all'uscita o al roll
                // lo shock avviene all'uscita: al roll i prezzi sono quelli dello scenario base
                ScenarioFuture close1 = roll
                        ? scenarioFuture(req.futureIsin, b1Close, curve, entryYields, 0., bondIsin, 0.)
                        : scenarioFuture(req.futureIsin, b1Close, curve, entryYields, shift, bondIsin, spread);
                double future1Close = close1.theoreticalPrice()
                        + richness1 * decay(b1Close.valuationDate(), b1Entry.valuationDate(), b1Entry.deliveryDate());
                s.futureExitPrice = future1Close;
                s.exitCtdIsin = close1.ctdIsin();
                s.futurePnl = -n1 * cv1 / 100.0 * (future1Close - future0);

                double total = s.bondPricePnl + s.carry + s.futurePnl;
                if (roll) {
                    ScenarioFuture open2 = scenarioFuture(req.rollFutureIsin, b2Open, curve, entryYields, 0., bondIsin, 0.);
                    ScenarioFuture close2 = scenarioFuture(req.rollFutureIsin, b2Close, curve, entryYields, shift, bondIsin, spread);
                    s.rollFutureEntryPrice = open2.theoreticalPrice() + richness2;
                    s.rollFutureExitPrice = close2.theoreticalPrice()
                            + richness2 * decay(b2Close.valuationDate(), b2Open.valuationDate(), b2Open.deliveryDate());
                    s.exitCtdIsin = close2.ctdIsin();
                    s.rollFuturePnl = -n2 * cv2 / 100.0 * (s.rollFutureExitPrice - s.rollFutureEntryPrice);
                    total += s.rollFuturePnl;
                }
                s.totalPnl = total;
                s.costs = resp.totalCosts;
                s.netPnl = total + resp.totalCosts;
                resp.scenarios.add(s);
            }
        }
        return resp;
    }

    /**
     * Future valutato su un paniere i cui titoli sono riprezzati alla
     * valuationDate del paniere con yield di ingresso + shift (+ spread per il
     * titolo acquistato).
     */
    private ScenarioFuture scenarioFuture(String futureIsin, Basket b, DiscountCurve curve,
            Map<String, Double> entryYields, double shiftBp, String bondIsin, double spreadBp) {
        Basket scenario = scenarioBasket(b, entryYields, shiftBp, bondIsin, spreadBp);
        if (!scenario.deliveryDate().isAfter(scenario.valuationDate())) {
            // alla scadenza: prezzo del CTD / CF (convergenza), il minimo del paniere
            DeliverableBond ctd = scenario.deliverables().stream()
                    .min(java.util.Comparator.comparingDouble(d -> d.cleanPrice() / d.conversionFactor()))
                    .orElseThrow();
            return new ScenarioFuture(ctd.cleanPrice() / ctd.conversionFactor(), ctd.isin());
        }
        XRBForwardResult r = bondForwardPricer.calculate(toInput(futureIsin, scenario, curve, null));
        return new ScenarioFuture(r.theoreticalPrice(), r.ctdIsin());
    }

    private record ScenarioFuture(double theoreticalPrice, String ctdIsin) {
    }

    private static Basket scenarioBasket(Basket b, Map<String, Double> entryYields, double shiftBp,
            String bondIsin, double spreadBp) {
        List<DeliverableBond> repriced = new ArrayList<>();
        for (DeliverableBond d : b.deliverables()) {
            CashFlowSchedule s = d.schedule();
            Double y0 = entryYields.get(d.isin());
            if (y0 == null) {
                throw new IllegalStateException("Entry price missing for deliverable " + d.isin());
            }
            int periods = CashFlowHelper.yieldPeriodsPerYear(YieldConvention.COUPON_FREQUENCY,
                    s.compounding(), s.frequency());
            double bp = shiftBp + (d.isin().equals(bondIsin) ? spreadBp : 0.0);
            double clean = CashFlowHelper.calculatePrice(s.flows(), shiftedAnnualYield(y0, bp, periods),
                    b.valuationDate(), s.daycount(), s.compounding(), s.frequency());
            repriced.add(new DeliverableBond(d.isin(), s, clean, d.conversionFactor()));
        }
        return new Basket(b.currency(), b.valuationDate(), b.deliveryDate(), b.repoDaycount(), repriced);
    }

    private static double nonNegative(Double value, String name) {
        if (value == null) {
            return 0.0;
        }
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative");
        }
        return value;
    }

    private static void addEntryYields(Map<String, Double> yields, Basket b) {
        for (DeliverableBond d : b.deliverables()) {
            yields.putIfAbsent(d.isin(), annualYield(d.schedule(), d.cleanPrice(), b.valuationDate()));
        }
    }

    /**
     * Yield annuo composto (convenzione interna di CashFlowHelper).
     */
    private static double annualYield(CashFlowSchedule s, double cleanPrice, LocalDate valuationDate) {
        return CashFlowHelper.calculateYtm(s.flows(), cleanPrice, valuationDate, s.daycount(),
                s.compounding(), s.frequency());
    }

    /**
     * Yield annuo dopo uno shift di bp sul yield nella convenzione con
     * periodsPerYear capitalizzazioni.
     */
    private static double shiftedAnnualYield(double annualYield, double bp, int periodsPerYear) {
        double y = CashFlowHelper.toConventionYield(annualYield, periodsPerYear) + bp * 0.0001;
        return CashFlowHelper.toAnnualYield(y, periodsPerYear);
    }

    /**
     * Quota residua dello scostamento quotato/teorico: 1 all'apertura, 0 alla
     * consegna.
     */
    private static double decay(LocalDate date, LocalDate open, LocalDate delivery) {
        long total = ChronoUnit.DAYS.between(open, delivery);
        if (total <= 0) {
            return 0.0;
        }
        double w = (double) ChronoUnit.DAYS.between(date, delivery) / total;
        return Math.max(0.0, Math.min(1.0, w));
    }

    /**
     * Paniere con il prezzo del titolo indicato sostituito (se presente).
     */
    private static Basket withPrice(Basket b, String isin, double cleanPrice) {
        List<DeliverableBond> list = b.deliverables().stream()
                .map(d -> d.isin().equals(isin)
                        ? new DeliverableBond(d.isin(), d.schedule(), cleanPrice, d.conversionFactor()) : d)
                .toList();
        return new Basket(b.currency(), b.valuationDate(), b.deliveryDate(), b.repoDaycount(), list);
    }

    private Double futureQuote(BondFutureMasterData bfmd) {
        InstrumentQuote quote = futureQuoteEntity(bfmd);
        return quote != null && quote.getBid() != null && quote.getBid() > 0 ? quote.getBid() : null;
    }

    private InstrumentQuote futureQuoteEntity(BondFutureMasterData bfmd) {
        InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(bfmd.getCode());
        if (quote == null && bfmd.getIsin() != null) {
            quote = instrumentQuoteDAO.findByMasterDataCode(bfmd.getIsin());
        }
        return quote;
    }

    /**
     * Titoli del paniere con il prezzo di quotazione di un giorno diverso
     * dalla data di riferimento (es. settlement del giorno prima): i calcoli
     * su prezzi di giorni diversi danno basis e implied repo senza senso.
     */
    private List<String> basketQuoteWarnings(String futureIsin, LocalDate referenceDate) {
        List<String> warnings = new ArrayList<>();
        BondFutureMasterData bfmd = bondFutureMasterDataDAO.getByCodeOrIsin(futureIsin);
        for (DeliverableBonds d : bfmd.getDeliverables()) {
            checkQuoteDate(warnings, d.getIsin(), instrumentQuoteDAO.findByMasterDataCode(d.getIsin()), referenceDate);
        }
        return warnings;
    }

    /**
     * Avviso se la quotazione ha una data diversa da referenceDate; nessun
     * avviso se la data non e' nota (provider che non la indicano).
     */
    static void checkQuoteDate(List<String> warnings, String code, InstrumentQuote quote, LocalDate referenceDate) {
        if (quote == null || quote.getPriceDate() == null || referenceDate == null
                || quote.getPriceDate().equals(referenceDate)) {
            return;
        }
        warnings.add(code + ": price " + quote.getBid() + " " + quote.describePriceDate()
                + ", not of the valuation date " + referenceDate);
    }

    // ------------------------------------------------------------------------
    // -- Helper privati
    // ------------------------------------------------------------------------
    private SecurityMasterData loadBond(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Bond missing");
        }
        SecurityMasterData smd;
        try {
            smd = smdDAO.findByCodeWithCashFlowAndHolidays(code);
        } catch (NoSuchElementException ex) {
            smd = null;
        }
        if (smd == null) {
            throw new NoSuchElementException("Security not found: " + code);
        }
        return smd;
    }

    /**
     * Prezzo secco indicato, altrimenti la quotazione usata per i titoli del
     * paniere.
     */
    private double bondCleanPrice(SecurityMasterData smd, Double price) {
        if (price != null && price > 0) {
            return price;
        }
        InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(smd.getIsin());
        if (quote == null) {
            throw new IllegalArgumentException("Price missing for " + smd.getIsin());
        }
        return spotCleanPrice(quote);
    }

    private static double contractValue(BondFutureMasterData bfmd) {
        Double cv = bfmd.getProduct().getContractValue();
        if (cv == null || cv <= 0) {
            throw new IllegalArgumentException("Contract value missing for " + bfmd.getProduct().getCode());
        }
        return cv;
    }
    /**
     * Paniere e date, indipendenti dalla curva.
     */
    private record Basket(org.softcaster.core.data.Currency currency, LocalDate valuationDate, LocalDate deliveryDate,
            DaycountBasis repoDaycount, List<DeliverableBond> deliverables) {
    }

    /**
     * Base del repo: quella del mercato monetario della valuta.
     */
    private static DaycountBasis repoDaycount(org.softcaster.core.data.Currency currency) {
        return currency == null || currency.getDaycount() == null ? DEFAULT_REPO_DAYCOUNT : currency.getDaycount();
    }

    private Basket loadBasket(String futureIsin, LocalDate officialDate) {
        Objects.requireNonNull(officialDate, "officialDate");
        BondFutureMasterData bfmd = bondFutureMasterDataDAO.getByCodeOrIsin(futureIsin);
        Calendar calendar = new Calendar(bfmd.getCurrency());

        // expiry day della scadenza
        // (due giorni di borsa prima del 10 del mese di contratto per il MBTP).
        LocalDate expiryDate = bfmd.getLastTradingLocalDate();
        if (expiryDate == null) {
            throw new IllegalArgumentException("Ultimo giorno di negoziazione mancante per " + bfmd.getCode());
        }

        List<DeliverableBond> deliverables = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Integer settlementDays = null;

        for (DeliverableBonds deliverable : bfmd.getDeliverables()) {
            String isin = deliverable.getIsin();

            SecurityMasterData smd = smdDAO.findByIsin(isin).orElse(null);
            if (smd == null || smd.getCashFlows() == null || smd.getCashFlows().isEmpty()) {
                skipped.add(isin + " (anagrafica o flussi mancanti)");
                continue;
            }
            InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(isin);
            if (quote == null) {
                skipped.add(isin + " (prezzo mancante)");
                continue;
            }

            // tutti i titoli del paniere devono avere la stessa convenzione di regolamento
            if (settlementDays == null) {
                settlementDays = smd.getBusinessDays();
            } else if (!settlementDays.equals(smd.getBusinessDays())) {
                throw new IllegalStateException("Giorni di regolamento diversi nel paniere di "
                        + futureIsin + ": " + settlementDays + " e " + smd.getBusinessDays() + " (" + isin + ")");
            }

            CashFlowSchedule schedule = new CashFlowSchedule(Utils.convertCashFlow(smd.getCashFlows()),
                    smd.getAccrualDaycount(), smd.getFrequency(), smd.getCompounding());

            deliverables.add(new DeliverableBond(isin, schedule, spotCleanPrice(quote), deliverable.getBondCf()));
        }

        if (!skipped.isEmpty()) {
            log.warn("Future {}: titoli del paniere esclusi: {}", futureIsin, skipped);
        }
        if (deliverables.isEmpty()) {
            throw new IllegalStateException("Nessun titolo del paniere utilizzabile per " + futureIsin);
        }

        // regolamento a pronti: oggi + giorni di regolamento dei titoli (T+2 per i BTP)
        LocalDate valuationDate = calendar.getNextBusinessDate(officialDate, settlementDays);
        // consegna: quella della scadenza se indicata (CGB: il venditore consegna in un giorno del
        // mese a sua scelta, di norma l'ultimo lavorativo con carry positivo); altrimenti expiry +
        // giorni di regolamento (il MBTP liquida sul prezzo del CTD rilevato all'expiry)
        LocalDate deliveryDate = bfmd.getDeliveryLocalDate() != null ? bfmd.getDeliveryLocalDate()
                : calendar.getNextBusinessDate(expiryDate, settlementDays);
        if (deliveryDate.isBefore(expiryDate)) {
            throw new IllegalArgumentException("Consegna " + deliveryDate + " precedente all'ultimo giorno di negoziazione "
                    + expiryDate + " per " + bfmd.getCode());
        }

        return new Basket(bfmd.getCurrency(), valuationDate, deliveryDate, repoDaycount(bfmd.getCurrency()), deliverables);
    }

    private static XRBForwardInput toInput(String futureIsin, Basket b, DiscountCurve repoCurve,
            Double quotedFuturePrice) {
        return new XRBForwardInput(futureIsin, b.valuationDate(), b.deliveryDate(),
                repoCurve, b.repoDaycount(), b.deliverables(), quotedFuturePrice);
    }

    /**
     * Curva a un nodo che riproduce esattamente il tasso repo semplice alla
     * deliveryDate: DF = 1 alla valuationDate, DF = 1 / (1 + r * t) alla
     * deliveryDate. Tra le due date YieldCurve interpola log-linearmente
     * (cedole intermedie capitalizzate al tasso continuo equivalente:
     * differenza trascurabile rispetto all'interesse semplice).
     */
    private static DiscountCurve singleRateCurve(double repoRate, Basket b) {
        return singleRateCurve(repoRate, b.valuationDate(), b.deliveryDate(), b.currency(), b.repoDaycount());
    }

    /**
     * Curva a un nodo che riproduce il tasso repo semplice tra from e to.
     */
    private static DiscountCurve singleRateCurve(double repoRate, LocalDate from, LocalDate to,
            org.softcaster.core.data.Currency currency, DaycountBasis repoDaycount) {
        double tau = YieldCurve.yearFraction(from, to, repoDaycount);
        double df = YieldCurve.discountFactorFromRate(repoRate, tau, Compounding.SIMPLE);
        int days = (int) ChronoUnit.DAYS.between(from, to);
        // ADATTARE se YieldCurve richiede un tipo Currency diverso dall'entity di anagrafica
        return YieldCurve.fromDiscountFactors(from, java.util.Currency.getInstance(currency.getIsoCode()),
                List.of(new CurveNode(days, df, null)));
    }

    private DiscountCurve loadCurve(String curveCode, LocalDate valuationDate) {
        if (curveCode == null || curveCode.isBlank()) {
            throw new IllegalArgumentException("Codice curva repo mancante");
        }
        DiscountCurve curve = marketDataService.getDiscountCurve(curveCode);
        if (curve == null) {
            throw new NoSuchElementException("Curva non trovata: " + curveCode);
        }
        if (curve.getValuationDate().isAfter(valuationDate)) {
            throw new IllegalArgumentException("La curva " + curveCode + " ha data "
                    + curve.getValuationDate() + ", successiva alla valuationDate " + valuationDate);
        }
        return curve;
    }

    /**
     * Prezzo secco a pronti del titolo. Per una strategia cash-and-carry
     * (compro il titolo, vendo il future) il prezzo realistico e' l'ASK; per un
     * prezzo teorico "equo" e' il MID. Si mantiene il BID per coerenza con
     * l'implementazione precedente: da rivedere.
     */
    private static double spotCleanPrice(InstrumentQuote quote) {
        return quote.getBid();
    }
}
