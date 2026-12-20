/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core;

import org.softcaster.easy_pricer_mds_core.curve.YieldCurveBuilder;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.core.data.Currency;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.core.data.InstrumentQuoteHist;
import org.softcaster.core.data.InstrumentQuoteHistDAO;
import org.softcaster.core.data.SystemBusinessCalendar;
import org.softcaster.core.data.SystemBusinessCalendarDAO;
import org.softcaster.engine.curve.CurveBootstrapper;
import org.softcaster.engine.curve.CurveNode;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.MarketQuote;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.enums.RequestType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;

public class MarketDataService {

    @Autowired
    @Qualifier("yieldCurveBuilder")
    private YieldCurveBuilder yieldCurveBuilder;

    @Autowired
    InstrumentQuoteDAO instrumentQuoteDAO;

    @Autowired
    SystemBusinessCalendarDAO systemBusinessCalendarDAO;

    @Autowired
    InstrumentQuoteHistDAO instrumentQuoteHistDAO;

    /**
     * Prezzi in uso, sostituiti tutti insieme a ogni caricamento.
     *
     * @param officialDate giorno dei prezzi ufficiali, null con gli ultimi
     * prezzi (instrument_quote)
     */
    private record PriceSet(LocalDate officialDate, Map<String, SpotPrice> prices, Map<String, InstrumentQuote> officialQuotes) {
    }

    private volatile PriceSet priceSet = new PriceSet(null, Map.of(), Map.of());
    // Curve di base senza spread, di tipo concreto
    // Una base compare in entrambe le mappe, con la stessa istanza.
    private final ConcurrentHashMap<String, YieldCurve> yieldCurves = new ConcurrentHashMap<>();
    // Quella che prezza, cioè una base oppure una curva spreaded costruita su una base.
    private final ConcurrentHashMap<String, DiscountCurve> discountCurves = new ConcurrentHashMap<>();

    public MarketDataService() {
    }

    // --------------------------------------------------------------------------------------------
    // -- Gestione curve
    // --------------------------------------------------------------------------------------------
    /**
     * Spread-free curve, loaded on demand.
     *
     * @param code
     * @return
     */
    public YieldCurve getYieldCurve(String code) {
        YieldCurve c = yieldCurves.get(code);
        if (c == null) {
            c = buildBase(code, getOfficialDate());
            yieldCurves.put(code, c);
        }
        return c;
    }

    /**
     * Aggiorna una curva di rendimento esistente nella cache con i nuovi dati
     * dal provider.
     *
     * @param curveId Identificativo univoco della curva (es. "EUR_OIS")
     * @param newInputs La nuova lista di nodi aggiornati ricevuta dal provider
     * @return true se la curva è stata aggiornata, false se non era presente
     * nella cache
     */
    public boolean updateYieldCurveInCache(String curveId, List<MarketQuote> newInputs) {
        if (curveId == null || newInputs == null) {
            throw new IllegalArgumentException("Curve Id and new inputs can't be null");
        }

        if (curveId.isBlank() || newInputs.isEmpty()) {
            throw new IllegalArgumentException("Empty data");
        }
        // compute viene eseguito SEMPRE, sia se la mappa è vuota sia se è piena computeIfPresent 
        // usa una lamba function (->), quando esce existingCurve e' updateCurve
        YieldCurve updatedCurve = this.yieldCurves.compute(curveId, (id, existingCurve) -> {
            if (existingCurve == null) {
                // Se la curva non c'è in cache, la creiamo ex-novo tramite il builder
                return yieldCurveBuilder.buildYieldCurve(id, newInputs, getOfficialDate());
            } else {
                // Se esiste già, sfruttiamo il metodo synchronized esistente
                // con la curva di supporto, se la curva ne ha una (yield_curve.fill_curve)
                existingCurve.update(yieldCurveBuilder.bootstrap(id, newInputs, getOfficialDate()));
                return existingCurve;
            }
        });
        // Se updatedCurve non è null significa che la curva esisteva ed è stata modificata
        return updatedCurve != null;
    }

    public void updateYieldCurve(String curveId, List<MarketQuote> newInput) {
        try {
            updateYieldCurveInCache(curveId, newInput);
        } catch (Exception ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
        }
    }

    // Loads the base curve from the database and builds it. 
    private YieldCurve buildBase(String code, LocalDate officialDate) {

        DiscountCurve c = yieldCurveBuilder.buildDiscountCurve(code, officialDate);
        if (c != null && c instanceof YieldCurve yc) {
            return yc;
        } else {
            throw new MarketDataNotFoundException("Unknown Base Curve: " + code);
        }
    }

    public DiscountCurve getDiscountCurve(String code) {
        DiscountCurve c = discountCurves.get(code);
        if (c != null) {
            return c;
        } else {
            throw new MarketDataNotFoundException("Unknown Discount Curve: " + code);
        }
    }

    public void reloadCurves() {
        List<String> names = yieldCurveBuilder.getDiscountCurveNames();
        reloadCurves(names);
    }

    /**
     * Rebuilds the given curves and publishes them together at the end, so a
     * failure leaves the previous curves untouched. Base curves are built once
     * and shared with the spreaded curves that depend on them (same instance
     * used by the calibrator and by the pricers).
     *
     * @param codes
     */
    public void reloadCurves(List<String> codes) {
        final LocalDate officialDate = getOfficialDate();
        final Map<String, YieldCurve> newBases = new HashMap<>();
        final Map<String, DiscountCurve> newDiscounts = new HashMap<>();

        // spread-free curve of a code: built at most once per reload, so every curve shares the same instance
        final Function<String, YieldCurve> resolver
                = baseCode -> newBases.computeIfAbsent(baseCode, c -> buildBase(c, officialDate));

        for (String code : codes) {
            try {
                // a discount curve is either a plain YieldCurve or a SpreadedCurve built on a YieldCurve
                DiscountCurve curve = switch (yieldCurveBuilder.getCurveKind(code)) {
                    case YIELD ->
                        // plain: built from its own quotes
                        resolver.apply(code);
                    case SPREAD ->
                        // base + spreads
                        yieldCurveBuilder.buildSpreadCurve(code, officialDate, resolver);
                };
                if (curve == null) {
                    throw new MarketDataNotFoundException("Can't create Discount Curve: " + code);
                }
                newDiscounts.put(code, curve);
            } catch (MarketDataNotFoundException e) {
                // already explicit: do not wrap twice
                throw e;
            } catch (RuntimeException e) {
                LoggerMgr.logError("Can't create discount curve " + code + ": " + e);
                MarketDataNotFoundException ex
                        = new MarketDataNotFoundException("Can't create Discount Curve: " + code + " - " + e.getMessage());
                // keep the root cause (stale spreads, wrong base...)
                ex.initCause(e);
                throw ex;
            }
        }
        // publish only if every curve was built
        yieldCurves.putAll(newBases);
        discountCurves.putAll(newDiscounts);
    }

    public void saveOrUpdateCurveRates(String curveId) {
        YieldCurve yc = yieldCurves.get(curveId);

        List<CurveNode> newInputs = new ArrayList<>(yc.getNodes());
        yieldCurveBuilder.saveOrUpdateCurve(curveId, newInputs);
    }

    public void loadCurveCurveRates(String curveId) {
        List<MarketQuote> newInput = yieldCurveBuilder.getNewInput(curveId);
        if (newInput != null && !newInput.isEmpty()) {
            updateYieldCurveInCache(curveId, newInput);
        }
    }
    // --------------------------------------------------------------------------------------------

    // Recupera il prezzo per il Risk Engine
    private SpotPrice getSpot(String ticker) {
        PriceSet current = priceSet;
        SpotPrice sp = current.prices().get(ticker);
        if (sp != null) {
            return sp;
        } else {
            throw new MarketDataNotFoundException("Ticker " + ticker + " not found"
                    + (current.officialDate() == null ? "" : " in the official prices of " + current.officialDate()));
        }
    }

    public double getSpotPrice(Integer masterDataId, RequestType request) {
        double spotPrice = 0.;
        InstrumentQuote iq = instrumentQuoteDAO.findByMasterDataId(masterDataId);
        if (iq != null) {
            spotPrice = getSpotPrice(iq.getCode(), request);
        }
        return spotPrice;
    }

    public double getSpotPrice(String ticker, RequestType request) {
        double price = 0.;
        try {
            switch (request) {
                case BID ->
                    price = getSpot(ticker).bid();
                case ASK ->
                    price = getSpot(ticker).ask();
                case MIDDLE ->
                    price = getSpot(ticker).middle();
                default -> {
                }
            }
        } catch (Exception ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            price = 0;
        }
        return price;
    }

    private static SpotPrice spotPrice(InstrumentQuote quote) {
        return new SpotPrice(quote.getCode(), quote.getBid(), quote.getAsk(), (quote.getBid() + quote.getAsk()) / 2.);
    }

    /**
     * Ultimi prezzi scaricati (instrument_quote), anche intraday.
     */
    public void loadSpotPrice() {
        Map<String, SpotPrice> prices = new HashMap<>();
        for (InstrumentQuote quote : instrumentQuoteDAO.findAll()) {
            prices.put(quote.getCode(), spotPrice(quote));
        }
        priceSet = new PriceSet(null, prices, Map.of());
    }

    /**
     * Solo i prezzi ufficiali del giorno (instrument_quote_hist), per la
     * chiusura di giornata: uno strumento senza prezzo ufficiale risulta senza
     * prezzo. Valgono fino al prossimo loadSpotPrice().
     *
     * @param date data ufficiale
     */
    public void loadOfficialPrices(LocalDate date) {
        Map<String, SpotPrice> prices = new HashMap<>();
        Map<String, InstrumentQuote> quotes = new HashMap<>();
        for (InstrumentQuoteHist official : instrumentQuoteHistDAO.findByPriceDate(date)) {
            InstrumentQuote quote = official.toQuote();
            prices.put(quote.getCode(), spotPrice(quote));
            quotes.put(quote.getCode(), quote);
        }
        priceSet = new PriceSet(date, prices, quotes);
    }

    /**
     * Giorno dei prezzi ufficiali in uso, null se sono in uso gli ultimi prezzi.
     */
    public LocalDate getOfficialPricesDate() {
        return priceSet.officialDate();
    }

    /**
     * Quotazione di uno strumento coerente con i prezzi in uso: quella
     * ufficiale dopo loadOfficialPrices, altrimenti l'ultima. Null se manca.
     *
     * @param masterDataCode codice dell'anagrafica
     */
    public InstrumentQuote findQuote(String masterDataCode) {
        InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(masterDataCode);
        PriceSet current = priceSet;
        if (quote == null || current.officialDate() == null) {
            return quote;
        }
        return current.officialQuotes().get(quote.getCode());
    }

    // Il risultato viene salvato nella cache chiamata "businessCalendar"
    @Cacheable(value = "businessCalendar")
    public LocalDate getOfficialDate() {
        SystemBusinessCalendar sbc = systemBusinessCalendarDAO.findBySbcId(1);
        if (sbc != null) {
            return sbc.getOfficialDate();
        }
        return null;
    }

    // Metodo da chiamare (o esporre via endpoint/scheduler) quando cambia il giorno sul DB
    @CacheEvict(value = "businessCalendar", allEntries = true)
    public void refreshOfficialDate() {
        // Questo metodo svuota la cache, costringendo la chiamata successiva a getOfficialDate() a rifare la select
        // Nota che non serve implementare nulla nel corpo della funzione
    }

    @Cacheable(value = "systemCurrency")
    public Currency getSystemCurrency() {
        SystemBusinessCalendar sbc = systemBusinessCalendarDAO.findBySbcId(1);
        if (sbc != null) {
            return sbc.getCurrency();
        }
        return null;
    }

    @CacheEvict(value = "systemCurrency", allEntries = true)
    public void refreshSystemCurrency() {
    }
}
