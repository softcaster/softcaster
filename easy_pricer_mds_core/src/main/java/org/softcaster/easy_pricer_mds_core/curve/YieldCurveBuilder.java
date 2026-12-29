/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core.curve;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.softcaster.core.data.OfficialYieldCurveItemDAO;
import org.softcaster.core.data.SpreadCurveEntity;
import org.softcaster.core.data.SpreadCurveEntityDAO;
import org.softcaster.core.data.YieldCurveEntity;
import org.softcaster.core.data.YieldCurveEntityDAO;
import org.softcaster.core.data.YieldCurveItem;
import org.softcaster.core.data.AbstractYieldCurveSpread;
import org.softcaster.core.data.YieldCurveSpreadDAO;
import org.softcaster.engine.curve.CurveBootstrapper;
import org.softcaster.engine.curve.CurveNode;
import org.softcaster.engine.curve.DiscountCurve;
import org.softcaster.engine.curve.MarketQuote;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.curve.SpreadProfile;
import org.softcaster.engine.curve.SpreadedCurve;
import org.softcaster.engine.curve.YieldCurve;
import org.softcaster.engine.enums.CurveKind;
import org.softcaster.engine.enums.OffsetType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component("yieldCurveBuilder")
public class YieldCurveBuilder {

    @Autowired
    YieldCurveEntityDAO yieldCurveEntityDAO;
    @Autowired
    SpreadCurveEntityDAO spreadCurveEntityDAO;
    @Autowired
    YieldCurveSpreadDAO yieldCurveSpreadDAO;
    @Autowired
    OfficialYieldCurveItemDAO officialYieldCurveItemDAO;

    public CurveKind getCurveKind(String code) {
        boolean spread = spreadCurveEntityDAO.existsByCode(code);
        boolean plain = yieldCurveEntityDAO.existsByCode(code);
        if (spread && plain) {
            throw new IllegalStateException("Curve code defined in both yield_curve and spread_curve: " + code);
        }
        if (!spread && !plain) {
            throw new IllegalArgumentException("Unknown curve: " + code);
        }
        return spread ? CurveKind.SPREAD : CurveKind.YIELD;
    }

    public DiscountCurve buildSpreadCurve(String code, LocalDate officialDate,
            Function<String, YieldCurve> yieldCurveResolver) {
        SpreadCurveEntity sc = spreadCurveEntityDAO.findByCodeWithBase(code);
        if (sc == null) {
            throw new IllegalArgumentException("Unknown spread curve: " + code);
        }
        final String baseCode = sc.getBaseCurve().getCode();

        YieldCurve base = yieldCurveResolver.apply(baseCode);
        if (!base.getValuationDate().equals(officialDate)) {
            // spreads are expressed on the time scale of the official date: base and spreads must share it
            throw new IllegalStateException("Base curve " + baseCode + " is dated " + base.getValuationDate()
                    + ", expected " + officialDate);
        }

        List<? extends AbstractYieldCurveSpread> rows = yieldCurveSpreadDAO.findLatest(sc.getIdSpreadCurve(), officialDate);
        if (rows.isEmpty()) {
            throw new IllegalStateException("No z-spreads for " + code + " on or before " + officialDate);
        }

        LocalDate asOf = rows.get(0).getAsOfDate();
        long ageDays = ChronoUnit.DAYS.between(asOf, officialDate);          // calendar days
        if (ageDays > sc.getMaxAgeDays()) {
            throw new IllegalStateException("Z-spreads for " + code + " are stale: as of " + asOf
                    + " (" + ageDays + " days, max " + sc.getMaxAgeDays() + ")");
        }

        Map<Offset, Double> buckets = new LinkedHashMap<>();
        for (AbstractYieldCurveSpread r : rows) {
            if (!baseCode.equals(r.getBaseCurveCode())) {
                throw new IllegalStateException("Z-spreads for " + code + " were calibrated on "
                        + r.getBaseCurveCode() + ", but the configured base curve is " + baseCode);
            }
            OffsetType type = OffsetType.fromId(r.getOffsetType());           // ADAPT: IdentifiableEnum lookup
            buckets.put(new Offset(r.getOffsetValue(), type), r.getzSpread());
        }
        // YieldCurve.addOffset must be public static: SpreadProfile.of uses it
        return new SpreadedCurve(base, SpreadProfile.of(officialDate, buckets));
    }

    public SpreadedCurve buildSpreadCurve(SpreadCurveEntity dbCurve, LocalDate officialDate, boolean officialOnly) {
        List<? extends AbstractYieldCurveSpread> rows = yieldCurveSpreadDAO.findLatest(dbCurve.getIdSpreadCurve(), officialDate);
        if (rows.isEmpty()) {
            throw new IllegalStateException("Curve " + dbCurve.getCode() + " requires z-spreads but none found on or before " + officialDate);
        }
        LocalDate asOf = rows.get(0).getAsOfDate();
        if (ChronoUnit.DAYS.between(asOf, officialDate) > dbCurve.getMaxAgeDays()) {
            throw new IllegalStateException("Z-spreads for " + dbCurve.getCode() + " are stale: as of " + asOf);
        }

        Map<Offset, Double> buckets = new LinkedHashMap<>();
        for (AbstractYieldCurveSpread r : rows) {
            buckets.put(new Offset(r.getOffsetValue(), OffsetType.YEARS), r.getzSpread());
        }

        YieldCurveEntity baseCurve = yieldCurveEntityDAO.findByCode(dbCurve.getBaseCurve().getCode());
        return new SpreadedCurve(buildYieldCurve(baseCurve, officialDate, officialOnly), SpreadProfile.of(officialDate, buckets));
    }

    /**
     * Curva dai tassi ufficiali del giorno (official_yield_curve_item); se
     * mancano, dal buffer (yield_curve_item) o, con officialOnly, errore. La
     * curva di supporto segue la stessa regola.
     */
    public YieldCurve buildYieldCurve(YieldCurveEntity dbCurve, LocalDate officialDate, boolean officialOnly) {
        if (dbCurve != null) {
            Currency currency = Currency.getInstance(dbCurve.getCurrency().getIsoCode());
            List<CurveNode> nodes = null;
            List<MarketQuote> marketQuotes = withFillCurve(dbCurve, getMarketQuotes(dbCurve, officialDate, officialOnly),
                    fill -> getMarketQuotes(fill, officialDate, officialOnly));
            if (marketQuotes != null && !marketQuotes.isEmpty()) {
                nodes = CurveBootstrapper.bootstrap(officialDate, marketQuotes);
            }
            return org.softcaster.engine.curve.YieldCurve.fromDiscountFactors(officialDate, currency, nodes);
        } else {
            return null;
        }
    }

    public DiscountCurve buildDiscountCurve(String code, LocalDate officialDate) {
        return buildDiscountCurve(code, officialDate, false);
    }

    /**
     * @param officialOnly solo tassi ufficiali del giorno (chiusura)
     */
    public DiscountCurve buildDiscountCurve(String code, LocalDate officialDate, boolean officialOnly) {

        SpreadCurveEntity sc = spreadCurveEntityDAO.findByCodeWithBase(code);
        YieldCurveEntity yc = yieldCurveEntityDAO.findByCode(code);
        if (sc != null && yc != null) {
            throw new IllegalStateException("Curve code defined in both yield_curve and spread_curve: " + code);
        }

        if (sc != null) {
            return buildSpreadCurve(sc, officialDate, officialOnly);
        }
        if (yc != null) {
            return buildYieldCurve(yc, officialDate, officialOnly);
        }
        throw new IllegalArgumentException("Unknown curve: " + code);
    }

    public org.softcaster.engine.curve.YieldCurve buildYieldCurve(String idCurve, List<MarketQuote> newInputs, LocalDate officialDate) {
        YieldCurveEntity dbCurve = yieldCurveEntityDAO.findByCode(idCurve);
        if (dbCurve != null) {
            Currency currency = Currency.getInstance(dbCurve.getCurrency().getIsoCode());
            List<CurveNode> nodes = CurveBootstrapper.bootstrap(officialDate, withFillCurve(dbCurve, newInputs, officialDate));
            return org.softcaster.engine.curve.YieldCurve.fromDiscountFactors(officialDate, currency, nodes);
        } else {
            return null;
        }
    }

    /**
     * Nodi della curva dai suoi input (es. appena scaricati dal provider),
     * completati con la curva di supporto.
     */
    public List<CurveNode> bootstrap(String curveCode, List<MarketQuote> quotes, LocalDate officialDate) {
        return CurveBootstrapper.bootstrap(officialDate, withFillCurve(yieldCurveEntityDAO.findByCode(curveCode), quotes, officialDate));
    }

    // simbolo dei nodi presi dalla curva di supporto: <curva di supporto>/<ric>
    private static final String FILL_SEPARATOR = "/";

    /**
     * Completa gli input di una curva con la sua curva di supporto
     * (yield_curve.fill_curve): si aggiungono i nodi della curva di supporto
     * con scadenza precedente al primo swap / OIS della curva e non gia'
     * presenti (es. SOFR_OIS da Cbonds: depositi fino a 3M e OIS dal 3Y; da
     * TERMSOFR entrano 6M e 1Y). Un deposito a un anno entra come OIS a un
     * anno (stesso tasso semplice, un solo pagamento): il bootstrap non usa i
     * depositi dal primo nodo annuale in poi. I nodi presi hanno simbolo
     * <curva di supporto>/<ric> e non si salvano sulla curva
     * (saveOrUpdateCurve).
     *
     * Una curva di future (EURIBOR_3M) prende invece il deposito a 3 mesi e
     * tutti gli swap: vedi withFuturesFill.
     */
    public List<MarketQuote> withFillCurve(YieldCurveEntity dbCurve, List<MarketQuote> quotes, LocalDate curveDate) {
        return withFillCurve(dbCurve, quotes, fill -> getMarketQuotes(fill, curveDate));
    }

    private List<MarketQuote> withFillCurve(YieldCurveEntity dbCurve, List<MarketQuote> quotes,
            Function<YieldCurveEntity, List<MarketQuote>> fillSource) {
        if (dbCurve == null || dbCurve.getFillCurve() == null || quotes == null || quotes.isEmpty()) {
            return quotes;
        }
        String fillCode = yieldCurveEntityDAO.getCodeFromId(dbCurve.getFillCurve());
        YieldCurveEntity fill = fillCode == null ? null : yieldCurveEntityDAO.findByCode(fillCode);
        List<MarketQuote> fillQuotes = fill == null ? null : fillSource.apply(fill);
        if (fillQuotes == null || fillQuotes.isEmpty()) {
            return quotes;
        }
        if (quotes.stream().anyMatch(q -> q.nodeType() == org.softcaster.engine.enums.CurveNodeType.FUTURE)) {
            return withFuturesFill(fillCode, quotes, withFillCurve(fill, fillQuotes, fillSource));
        }
        // primo swap / OIS della curva, in mesi
        MarketQuote firstLong = quotes.stream()
                .filter(q -> q.nodeType() == org.softcaster.engine.enums.CurveNodeType.OIS
                || q.nodeType() == org.softcaster.engine.enums.CurveNodeType.SWAP)
                .min(java.util.Comparator.comparingInt(YieldCurveBuilder::tenorDays)).orElse(null);
        int limitDays = firstLong == null ? Integer.MAX_VALUE : tenorDays(firstLong);
        boolean ois = firstLong != null && firstLong.nodeType() == org.softcaster.engine.enums.CurveNodeType.OIS;
        java.util.Set<Integer> present = quotes.stream().map(YieldCurveBuilder::tenorDays)
                .collect(Collectors.toCollection(java.util.HashSet::new));

        List<MarketQuote> merged = new ArrayList<>(quotes);
        for (MarketQuote f : fillQuotes) {
            int days = tenorDays(f);
            if (days >= limitDays || present.contains(days)) {
                continue;
            }
            org.softcaster.engine.enums.CurveNodeType type = f.nodeType();
            org.softcaster.engine.enums.Compounding compounding = f.compounding();
            if (ois && type == org.softcaster.engine.enums.CurveNodeType.MONEY_MARKET && days == 365
                    && f.daycount() == firstLong.daycount()) {
                type = org.softcaster.engine.enums.CurveNodeType.OIS;
                compounding = org.softcaster.engine.enums.Compounding.COMPOUNDED;
            }
            merged.add(new MarketQuote(fillCode + FILL_SEPARATOR + f.symbol(), f.tenorOffset(), f.rate(), f.daycount(),
                    compounding, type));
            present.add(days);
        }
        return merged;
    }

    /**
     * Curva di future a tre mesi: dalla curva di supporto (gia' completata con
     * la sua, es. FMIRS con EURIBOR) il deposito a 3 mesi, lo stesso indice dei
     * future, e gli swap, che la allungano oltre l'ultimo future tolta la
     * differenza tra i due indici (CurveBootstrapper). I depositi di altre
     * durate sono altri indici e non entrano.
     */
    private static List<MarketQuote> withFuturesFill(String fillCode, List<MarketQuote> quotes, List<MarketQuote> fillQuotes) {
        List<MarketQuote> merged = new ArrayList<>(quotes);
        for (MarketQuote f : fillQuotes) {
            boolean deposit = f.nodeType() == org.softcaster.engine.enums.CurveNodeType.MONEY_MARKET
                    && f.tenorOffset().offsetType() == OffsetType.MONTHS && f.tenorOffset().step() == 3;
            if (deposit || f.nodeType() == org.softcaster.engine.enums.CurveNodeType.SWAP) {
                merged.add(new MarketQuote(fillCode + FILL_SEPARATOR + f.symbol(), f.tenorOffset(), f.rate(), f.daycount(),
                        f.compounding(), f.nodeType()));
            }
        }
        return merged;
    }

    /**
     * Scadenza indicativa in giorni per confrontare i tenor (1Y = 365, 6M =
     * 180, 1W = 7): non serve alle date, solo all'ordinamento e ai doppioni.
     */
    private static int tenorDays(MarketQuote q) {
        Offset o = q.tenorOffset();
        return switch (o.offsetType()) {
            case DAYS -> (int) o.step();
            case MONTHS -> o.step() % 12 == 0 ? (int) (o.step() / 12 * 365) : (int) (o.step() * 30);
            case YEARS -> (int) (o.step() * 365);
            default -> Integer.MAX_VALUE;
        };
    }

    /**
     * L'inizio di un future e' una data fissa, salvata come giorni dalla data
     * dei prezzi: se la curva si costruisce in un altro giorno (es. la mattina
     * dopo, con i prezzi della sera prima) i giorni si ricontano.
     */
    private MarketQuote getMarketQuote(YieldCurveItem item, LocalDate curveDate) {

        OffsetType offsetType = OffsetType.fromId(item.getOffsetType());
        long step = item.getOffsetValue();
        if (item.getNodeType() == org.softcaster.engine.enums.CurveNodeType.FUTURE && item.getPriceDate() != null) {
            step -= ChronoUnit.DAYS.between(item.getPriceDate(), curveDate);
        }
        Offset offset = new Offset(step, offsetType);
        MarketQuote marketQuote = new MarketQuote(item.getRic(), offset, item.getBid(),
                item.getDaycount(), item.getCompounding(), item.getNodeType());
        return marketQuote;
    }
/*
    private MarketQuote getMarketQuote(org.softcaster.market_data.core.Node node) {
        MarketQuote marketQuote = null;
        OffsetType offsetType = OffsetType.fromCode(node.offset().offsetType().getCode());
        long step = node.offset().step();
        marketQuote = new MarketQuote(node.symbol(),
                new Offset(step, offsetType),
                node.data().bid(),
                node.daycount(),
                node.compounding(),
                node.nodeType());
        return marketQuote;
    }

    public List<MarketQuote> getNewInput(IMarketDataProvider provider, String curveId) {
        List<MarketQuote> newInput = null;
        List<Node> nodes = provider.getYieldCurveNodes(curveId);
        if (nodes != null && !nodes.isEmpty()) {
            newInput = new ArrayList<>();
            MarketQuote marketQuote;
            for (Node n : nodes) {
                marketQuote = getMarketQuote(n);
                if (marketQuote != null) {
                    newInput.add(marketQuote);
                }
            }
        }
        return newInput;
    }
*/
    public List<MarketQuote> getNewInput(String curveId, LocalDate curveDate) {
        List<MarketQuote> newInput = null;
        // Recupero yield curve
        YieldCurveEntity dbCurve = yieldCurveEntityDAO.findByCode(curveId);
        if (dbCurve != null && dbCurve.getItems() != null) {
            List<YieldCurveItem> existingDbItems = dbCurve.getItems();
            newInput = new ArrayList<>();
            MarketQuote marketQuote;
            for (YieldCurveItem item : existingDbItems) {
                marketQuote = getMarketQuote(item, curveDate);
                if (marketQuote != null) {
                    newInput.add(marketQuote);
                }
            }
        }
        return newInput;
    }

    /**
     * Tassi della curva: quelli ufficiali del giorno, altrimenti il buffer.
     *
     * @param officialOnly il buffer non e' ammesso: senza tassi ufficiali errore
     */
    private List<MarketQuote> getMarketQuotes(YieldCurveEntity dbCurve, LocalDate officialDate, boolean officialOnly) {
        List<YieldCurveItem> official = officialYieldCurveItemDAO.findItems(dbCurve.getIdYieldCurve(), officialDate);
        if (!official.isEmpty()) {
            return official.stream().map(i -> getMarketQuote(i, officialDate)).collect(Collectors.toCollection(ArrayList::new));
        }
        if (officialOnly) {
            throw new OfficialRatesMissingException(dbCurve.getCode(), officialDate);
        }
        return getMarketQuotes(dbCurve, officialDate);
    }

    /**
     * La curva (o la base di una curva a spread) ha i tassi ufficiali del giorno.
     */
    public boolean hasOfficialRates(String code, LocalDate officialDate) {
        SpreadCurveEntity sc = spreadCurveEntityDAO.findByCodeWithBase(code);
        YieldCurveEntity yc = yieldCurveEntityDAO.findByCode(sc == null ? code : sc.getBaseCurve().getCode());
        return yc != null && !officialYieldCurveItemDAO.findItems(yc.getIdYieldCurve(), officialDate).isEmpty();
    }

    public List<MarketQuote> getMarketQuotes(YieldCurveEntity dbCurve, LocalDate curveDate) {
        List<MarketQuote> newInput = null;
        // Recupero yield curve
        if (dbCurve != null && dbCurve.getItems() != null) {
            List<YieldCurveItem> existingDbItems = dbCurve.getItems();
            newInput = new ArrayList<>();
            MarketQuote marketQuote;
            for (YieldCurveItem item : existingDbItems) {
                marketQuote = getMarketQuote(item, curveDate);
                if (marketQuote != null) {
                    newInput.add(marketQuote);
                }
            }
        }
        return newInput;
    }

    /**
     * Salva nel buffer i tassi scaricati.
     *
     * @param priceDate giorno a cui si riferiscono, null se il provider non lo indica
     */
    public void saveOrUpdateCurve(String curveId, List<CurveNode> newInputs, LocalDate priceDate) {

        if (newInputs == null || newInputs.isEmpty()) {
            return;
        }

        // Recupero yield curve
        YieldCurveEntity dbCurve = yieldCurveEntityDAO.findByCode(curveId);
        if (dbCurve != null && dbCurve.getItems() != null) {

            // Mappa gli item attualmente presenti sul DB per una ricerca veloce O(1)
            // Usiamo come chiave la combinazione "step_code" (es. "3_MONTHS")
            Map<String, YieldCurveItem> existingDbItems = dbCurve.getItems().stream()
                    .collect(Collectors.toMap(
                            item -> item.getRic(),
                            item -> item
                    ));

            List<YieldCurveItem> updatedItems = new ArrayList<>();

            // 3. Allinea i dati finanziari con le entità DB
            for (CurveNode node : newInputs) {
                // i nodi della curva di supporto restano su quella curva
                if (node.mq() != null && !node.mq().symbol().contains(FILL_SEPARATOR)) {
                    String key = node.mq().symbol();
                    if (existingDbItems.containsKey(key)) {
                        // Il nodo esiste già a DB: aggiorna solo tasso e discount factor (UPDATE)
                        YieldCurveItem existingItem = existingDbItems.get(key);
                        existingItem.setAsk(node.mq().rate());
                        existingItem.setBid(node.mq().rate());
                        existingItem.setPriceDate(priceDate);
                        // l'inizio di un future si avvicina ogni giorno
                        existingItem.setOffsetValue((short) node.mq().tenorOffset().step());
                        existingItem.setOffsetType((short) node.mq().tenorOffset().offsetType().getId());
                        updatedItems.add(existingItem);
                    } else {
                        // Il nodo è nuovo: crea una nuova entità (INSERT)
                        YieldCurveItem newItem = new YieldCurveItem();
                        newItem.setRic(node.mq().symbol());
                        newItem.setYieldCurve(dbCurve.getIdYieldCurve());
                        newItem.setOffsetValue((short) node.mq().tenorOffset().step());
                        newItem.setOffsetType((short) node.mq().tenorOffset().offsetType().getId());
                        newItem.setAsk(node.mq().rate());
                        newItem.setBid(node.mq().rate());
                        newItem.setDaycount(node.mq().daycount());
                        newItem.setCompounding(node.mq().compounding());
                        newItem.setNodeType(node.mq().nodeType());
                        newItem.setPriceDate(priceDate);
                        updatedItems.add(newItem);
                    }
                }
            }

            // 4. Applica la lista aggiornata per gestire le eventuali cancellazioni (Orphan Removal)
            dbCurve.getItems().clear();
            dbCurve.getItems().addAll(updatedItems);
            yieldCurveEntityDAO.saveOrUpdate(dbCurve);
        }

    }

    public List<String> getDiscountCurveNames() {
        List<String> names = yieldCurveEntityDAO.findNames();
        names.addAll(spreadCurveEntityDAO.findNames());
        return names;
    }
}
