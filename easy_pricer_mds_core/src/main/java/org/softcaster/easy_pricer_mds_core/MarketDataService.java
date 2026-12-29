/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core;

import org.softcaster.easy_pricer_mds_core.curve.OfficialRatesMissingException;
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
import org.softcaster.core.data.OfficialQuote;
import org.softcaster.core.data.OfficialQuoteDAO;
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
    OfficialQuoteDAO officialQuoteDAO;

    /**
     * Prezzi in uso, sostituiti tutti insieme a ogni caricamento.
     *
     * @param officialDate giorno della chiusura, con i soli prezzi ufficiali;
     * null intraday (prezzo ufficiale del giorno se c'e', altrimenti il buffer)
     */
    private record PriceSet(LocalDate officialDate, Map<String, SpotPrice> prices, Map<String, InstrumentQuote> officialQuotes) {
    }

    private volatile PriceSet priceSet = new PriceSet(null, Map.of(), Map.of());

    // giorno delle curve ufficiali in uso per la chiusura, null intraday
    private volatile LocalDate officialCurvesDate = null;

    /**
     * Tassi scaricati e non ancora salvati nel buffer.
     *
     * @param priceDate giorno dei tassi, null se il provider non lo indica
     */
    private record DownloadedRates(List<CurveNode> nodes, LocalDate priceDate) {
    }

    private final ConcurrentHashMap<String, DownloadedRates> downloadedRates = new ConcurrentHashMap<>();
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
            c = buildBase(code, getOfficialDate(), officialCurvesDate != null);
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

    /**
     * Tassi appena scaricati: in uso subito, nel buffer con saveOrUpdateCurveRates.
     *
     * @param priceDate giorno dei tassi, null se il provider non lo indica
     */
    public void updateYieldCurve(String curveId, List<MarketQuote> newInput, LocalDate priceDate) {
        try {
            updateYieldCurveInCache(curveId, newInput);
            downloadedRates.put(curveId, new DownloadedRates(new ArrayList<>(yieldCurves.get(curveId).getNodes()), priceDate));
        } catch (Exception ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
        }
    }

    // Loads the base curve from the database and builds it. 
    private YieldCurve buildBase(String code, LocalDate officialDate, boolean officialOnly) {

        DiscountCurve c = yieldCurveBuilder.buildDiscountCurve(code, officialDate, officialOnly);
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
            throw new MarketDataNotFoundException("Unknown Discount Curve: " + code
                    + (officialCurvesDate == null ? "" : " (or without official rates of " + officialCurvesDate + ")"));
        }
    }

    public void reloadCurves() {
        List<String> names = yieldCurveBuilder.getDiscountCurveNames();
        reloadCurves(names);
    }

    /**
     * Solo le curve ufficiali del giorno (official_yield_curve_item), per la
     * chiusura di giornata: una curva senza tassi ufficiali, o con la base o la
     * curva di supporto senza, non e' disponibile. Valgono fino al prossimo
     * reloadCurves().
     */
    public void loadOfficialCurves() {
        loadCurves(yieldCurveBuilder.getDiscountCurveNames(), true);
        officialCurvesDate = getOfficialDate();
    }

    /**
     * Giorno delle curve ufficiali in uso per la chiusura, null intraday.
     */
    public LocalDate getOfficialCurvesDate() {
        return officialCurvesDate;
    }

    /**
     * Da dove vengono i tassi di una curva oggi: "Official yyyy-MM-dd" o "Buffer".
     */
    public String describeCurveSource(String code) {
        LocalDate date = getOfficialDate();
        return yieldCurveBuilder.hasOfficialRates(code, date) ? "Official " + date : "Buffer";
    }

    /**
     * Rebuilds the given curves and publishes them together at the end, so a
     * failure leaves the previous curves untouched. Base curves are built once
     * and shared with the spreaded curves that depend on them (same instance
     * used by the calibrator and by the pricers). Rates are the official ones
     * of the official date when saved, otherwise the buffer.
     *
     * @param codes
     */
    public void reloadCurves(List<String> codes) {
        loadCurves(codes, false);
        officialCurvesDate = null;
    }

    private void loadCurves(List<String> codes, boolean officialOnly) {
        final LocalDate officialDate = getOfficialDate();
        final Map<String, YieldCurve> newBases = new HashMap<>();
        final Map<String, DiscountCurve> newDiscounts = new HashMap<>();

        // spread-free curve of a code: built at most once per reload, so every curve shares the same instance
        final Function<String, YieldCurve> resolver
                = baseCode -> newBases.computeIfAbsent(baseCode, c -> buildBase(c, officialDate, officialOnly));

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
            } catch (OfficialRatesMissingException e) {
                // chiusura: le curve che servono le controlla prima EodBatchRunner
                LoggerMgr.logError("Curve " + code + " not available: " + e.getMessage());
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
        if (officialOnly) {
            // in chiusura non restano curve costruite dal buffer
            yieldCurves.keySet().retainAll(newBases.keySet());
            discountCurves.keySet().retainAll(newDiscounts.keySet());
        }
    }

    /**
     * Salva nel buffer (yield_curve_item) i tassi scaricati con
     * updateYieldCurve; una curva non scaricata resta com'e', con la sua data.
     *
     * @return false se non c'erano tassi scaricati da salvare
     */
    public boolean saveOrUpdateCurveRates(String curveId) {
        DownloadedRates rates = downloadedRates.get(curveId);
        if (rates == null) {
            return false;
        }
        yieldCurveBuilder.saveOrUpdateCurve(curveId, rates.nodes(), rates.priceDate());
        downloadedRates.remove(curveId, rates);
        return true;
    }

    /**
     * Torna ai tassi salvati nel buffer: quelli scaricati e non salvati si perdono.
     */
    public void loadCurveCurveRates(String curveId) {
        downloadedRates.remove(curveId);
        List<MarketQuote> newInput = yieldCurveBuilder.getNewInput(curveId, getOfficialDate());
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
     * Prezzi intraday: quello ufficiale del giorno se e' stato salvato
     * (official_instrument_quote), altrimenti l'ultimo scaricato (instrument_quote).
     */
    public void loadSpotPrice() {
        Map<String, SpotPrice> prices = new HashMap<>();
        for (InstrumentQuote quote : instrumentQuoteDAO.findAll()) {
            prices.put(quote.getCode(), spotPrice(quote));
        }
        for (OfficialQuote official : officialQuoteDAO.findByOfficialDate(getOfficialDate())) {
            prices.put(official.getCode(), spotPrice(official.toQuote()));
        }
        priceSet = new PriceSet(null, prices, Map.of());
    }

    /**
     * Solo i prezzi ufficiali del giorno (official_instrument_quote), per la
     * chiusura di giornata: uno strumento senza prezzo ufficiale risulta senza
     * prezzo. Valgono fino al prossimo loadSpotPrice().
     *
     * @param date data ufficiale
     */
    public void loadOfficialPrices(LocalDate date) {
        Map<String, SpotPrice> prices = new HashMap<>();
        Map<String, InstrumentQuote> quotes = new HashMap<>();
        for (OfficialQuote official : officialQuoteDAO.findByOfficialDate(date)) {
            InstrumentQuote quote = official.toQuote();
            prices.put(quote.getCode(), spotPrice(quote));
            quotes.put(quote.getCode(), quote);
        }
        priceSet = new PriceSet(date, prices, quotes);
    }

    /**
     * Giorno dei prezzi ufficiali in uso per la chiusura, null intraday.
     */
    public LocalDate getOfficialPricesDate() {
        return priceSet.officialDate();
    }

    /**
     * Quotazione di uno strumento coerente con i prezzi in uso: quella
     * ufficiale del giorno se e' stata salvata, altrimenti l'ultima del buffer
     * (mai dopo loadOfficialPrices). Null se manca.
     *
     * @param masterDataCode codice dell'anagrafica
     */
    public InstrumentQuote findQuote(String masterDataCode) {
        InstrumentQuote quote = instrumentQuoteDAO.findByMasterDataCode(masterDataCode);
        PriceSet current = priceSet;
        if (quote == null) {
            return null;
        }
        if (current.officialDate() != null) {
            return current.officialQuotes().get(quote.getCode());
        }
        OfficialQuote official = officialQuoteDAO.find(quote.getIdInstrumentQuote(), getOfficialDate());
        if (official == null) {
            return quote;
        }
        InstrumentQuote result = official.toQuote();
        result.setMasterData(quote.getMasterData());
        return result;
    }

    /**
     * Il prezzo di findQuote e' quello ufficiale del giorno, non il buffer.
     */
    public boolean isOfficial(InstrumentQuote quote) {
        return officialQuoteDAO.find(quote.getIdInstrumentQuote(), getOfficialDate()) != null;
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
