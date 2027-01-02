package org.softcaster.easy_pricer_srv.services;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.softcaster.core.data.AssetClassDAO;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.Currency;
import org.softcaster.core.data.CurrencyDAO;
import org.softcaster.core.data.FinancialTxn;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.core.data.IrsMasterDataDAO;
import org.softcaster.core.data.MarketQuote;
import org.softcaster.core.data.MarketQuoteDAO;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.core.data.RefRateIndexDAO;
import org.softcaster.core.data.SystemBusinessCalendarDAO;
import org.softcaster.core.data.YieldCurveEntity;
import org.softcaster.core.data.YieldCurveEntityDAO;
import org.softcaster.core.dto.FinancialTxnDto;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.MarketDataNotFoundException;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.IrsCalculator;
import org.softcaster.easy_pricer_mds_core.calc.RateFixing;
import org.softcaster.easy_pricer_mds_core.dto.IrsPricingResponse;
import org.softcaster.easy_pricer_srv.dto.CurrentRateDto;
import org.softcaster.easy_pricer_srv.dto.IrsCashFlowDto;
import org.softcaster.easy_pricer_srv.dto.IrsCurrentRatesDto;
import org.softcaster.easy_pricer_srv.dto.IrsDealRequest;
import org.softcaster.easy_pricer_srv.dto.IrsDealResponse;
import org.softcaster.easy_pricer_srv.dto.IrsDto;
import org.softcaster.engine.enums.AccountingPhase;
import org.softcaster.engine.enums.AccrualScheduleType;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CouponProjectionMethod;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.FixingDayType;
import org.softcaster.engine.enums.Form;
import org.softcaster.engine.enums.Frequency;
import org.softcaster.engine.enums.LegType;
import org.softcaster.engine.enums.RollConvention;
import org.softcaster.engine.enums.Tenor;
import org.softcaster.engine.enums.TxnSide;
import org.softcaster.engine.enums.TxnStatus;
import org.softcaster.engine.enums.TypeOfInterest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deal capture degli interest rate swap OTC: dai termini si costruiscono
 * anagrafica e flussi delle due gambe, che si prezzano (price) o si registrano
 * insieme alla transazione (book).
 *
 * Transazione: quantita' 1 (un contratto: il nozionale e' in anagrafica),
 * prezzo = upfront pagato da chi compra; BUY = la banca paga la gamba 1 e
 * riceve la gamba 2.
 */
@Service
public class IrsDealService {

    private static final Logger log = LoggerFactory.getLogger(IrsDealService.class);

    @PersistenceContext
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private IrsMasterDataDAO irsDAO;
    @Autowired
    private AssetClassDAO assetClassDAO;
    @Autowired
    private CurrencyDAO currencyDAO;
    @Autowired
    private RefRateIndexDAO refRateIndexDAO;
    @Autowired
    private MarketQuoteDAO marketQuoteDAO;
    @Autowired
    private YieldCurveEntityDAO yieldCurveEntityDAO;
    @Autowired
    private SystemBusinessCalendarDAO sbcDAO;
    @Autowired
    private IrsCalculator irsCalculator;
    @Autowired
    private CurrentRateService currentRateService;
    @Autowired
    private FinancialTxnService financialTxnService;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    /**
     * Valutazione dei termini, senza salvare nulla.
     */
    public IrsPricingResponse price(IrsDealRequest r) {
        return transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            IrsMasterData irs = new IrsMasterData();
            fill(irs, r);
            addCashFlows(irs, r, Map.of());
            return irsCalculator.irsValuation(irs, r.valuationDate, r.discountCurve, null, null);
        });
    }

    /**
     * Registra anagrafica, flussi e transazione (PENDING) in un'unica
     * transazione; con le curve restituisce anche la valutazione.
     */
    public IrsDealResponse book(IrsDealRequest r) {
        return transactionTemplate.execute(status -> {
            TxnSide side = side(r);
            IrsMasterData irs = new IrsMasterData();
            fill(irs, r);
            addCashFlows(irs, r, Map.of());
            irs = irsDAO.create(irs);

            FinancialTxnDto txn = new FinancialTxnDto(0, irs.getDescription(),
                    r.counterpartyId, null, null,
                    r.positionMdId, null,
                    irs.getIdMasterData(), irs.getCode(), irs.getDescription(),
                    TxnStatus.PENDING.getId(), null, null,
                    null, (short) side.getId(),
                    java.sql.Date.valueOf(tradeDate(r)), null,
                    1., upfront(r), null, AccountingPhase.NONE.getId());
            financialTxnService.saveOrUpdateTransaction(txn);
            return new IrsDealResponse(dto(irs), side.getCode(), upfront(r), valuationAtBooking(irs, r));
        });
    }

    /**
     * Modifica di un deal registrato: termini e flussi dell'anagrafica (stesso
     * codice) e transazione (PENDING aggiornata, EXECUTED -> TO_AMEND con
     * storno e nuova transazione). I fixing gia' applicati restano sui periodi
     * con lo stesso inizio, se l'indice della gamba non cambia.
     */
    public IrsDealResponse amend(Integer txnId, IrsDealRequest r) {
        return transactionTemplate.execute(status -> {
            TxnSide side = side(r);
            FinancialTxn txn = financialTxnService.findAmendable(txnId);
            if (!(Hibernate.unproxy(txn.getMasterData()) instanceof IrsMasterData)) {
                throw new IllegalArgumentException("Trade " + txnId + " is not an interest rate swap");
            }
            // la transazione puo' aver gia' caricato l'anagrafica come proxy
            IrsMasterData irs = (IrsMasterData) Hibernate.unproxy(irsDAO.getById(txn.getMasterData().getIdMasterData()));
            if (r.spotLag == null) {
                r.spotLag = irs.getBusinessDays();
            }
            // descrizione generata dai vecchi termini: si rigenera
            if (irs.getDescription().equals(r.description) && irs.getDescription().equals(description(irs))) {
                r.description = null;
            }

            Map<FixingKey, Double> known = appliedFixings(irs);
            // flussi sostituiti: prima le cancellazioni
            irs.getCashFlows().clear();
            entityManager.flush();
            fill(irs, r);
            addCashFlows(irs, r, known);
            entityManager.flush();

            financialTxnService.amendOtcDeal(txn, irs.getDescription(), side, r.counterpartyId, r.positionMdId,
                    tradeDate(r), 1., upfront(r));
            return new IrsDealResponse(dto(irs), side.getCode(), upfront(r), valuationAtBooking(irs, r));
        });
    }

    /**
     * Valutazione di uno swap registrato: dalla richiesta si usano solo data,
     * curva di sconto e curve di proiezione delle gambe.
     */
    public IrsPricingResponse value(String code, IrsDealRequest pricing) {
        return transactionTemplate.execute(status -> irsCalculator.irsValuation(irsDAO.getByCode(code),
                pricing.valuationDate, pricing.discountCurve,
                pricing.leg1 == null ? null : pricing.leg1.projectionCurve,
                pricing.leg2 == null ? null : pricing.leg2.projectionCurve));
    }

    /**
     * Tasso corrente delle gambe variabili che si userebbe senza indicarlo.
     */
    public IrsCurrentRatesDto currentRates(IrsDealRequest r) {
        return transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            // il tasso di una gamba fissa qui non serve
            for (IrsDealRequest.Leg leg : Arrays.asList(r.leg1, r.leg2)) {
                if (leg != null && leg.rate == null) {
                    leg.rate = 0.;
                }
            }
            IrsMasterData irs = new IrsMasterData();
            fill(irs, r);
            return new IrsCurrentRatesDto(currentRate(irs, LegType.LEG_1), currentRate(irs, LegType.LEG_2));
        });
    }

    private CurrentRateDto currentRate(IrsMasterData irs, LegType leg) {
        if (!irs.isFloating(leg)) {
            return null;
        }
        Calendar calendar = calendar(irs);
        return currentRateService.currentRate(irsCalculator.periods(irs, leg, calendar), irs.floatingTerms(leg), calendar);
    }

    /**
     * Flussi salvati di uno swap registrato, gamba 1 poi gamba 2.
     */
    public List<IrsCashFlowDto> cashFlows(String code) {
        return transactionTemplate.execute(status -> {
            IrsMasterData irs = irsDAO.getByCode(code);
            return Arrays.stream(LegType.values())
                    .flatMap(leg -> irs.cashFlows(leg).stream())
                    .map(item -> IrsCashFlowDto.of(irs, item)).toList();
        });
    }

    public List<IrsDto> findAll() {
        return transactionTemplate.execute(status -> irsDAO.findAll().stream().map(this::dto).toList());
    }

    public IrsDto findByCode(String code) {
        return transactionTemplate.execute(status -> dto(irsDAO.getByCode(code)));
    }

    /**
     * Valutazione informativa: senza curve (es. basis senza la curva del
     * secondo indice) il deal resta registrato senza valutazione.
     */
    private IrsPricingResponse valuationAtBooking(IrsMasterData irs, IrsDealRequest r) {
        try {
            return irsCalculator.irsValuation(irs, r.valuationDate, r.discountCurve, null, null);
        } catch (IllegalArgumentException | IllegalStateException | NoSuchElementException | MarketDataNotFoundException ex) {
            log.warn("Swap {} booked without valuation: {}", irs.getCode(), ex.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------------
    // -- Costruzione dello swap
    // ------------------------------------------------------------------------

    /**
     * Termini della richiesta su uno swap nuovo o registrato, senza i flussi.
     */
    private void fill(IrsMasterData irs, IrsDealRequest r) {
        Currency currency = currencyDAO.findByIsoCode(require(r.currency, "currency"));
        if (currency == null) {
            throw new NoSuchElementException("Currency not found: " + r.currency);
        }
        irs.setAssetClass(assetClassDAO.findByCode(IrsMasterData.ASSET_CLASS));
        irs.setCurrency(currency);
        if (require(r.notional, "notional") <= 0) {
            throw new IllegalArgumentException("The notional must be positive");
        }
        irs.setNotional(r.notional);

        LocalDate tradeDate = tradeDate(r);
        int spotLag = r.spotLag == null ? 2 : r.spotLag;
        LocalDate start = r.startDate != null ? r.startDate : calendar(irs).getNextBusinessDate(tradeDate, spotLag);
        LocalDate maturity = r.maturityDate != null ? r.maturityDate : start.plusMonths(require(r.tenorMonths, "maturityDate or tenorMonths"));
        if (!maturity.isAfter(start) || !maturity.isAfter(tradeDate)) {
            throw new IllegalArgumentException("Maturity " + maturity + " must be after the start (" + start
                    + ") and the trade date (" + tradeDate + ")");
        }
        irs.setIssueDate(java.sql.Date.valueOf(start));
        irs.setMaturityDate(java.sql.Date.valueOf(maturity));
        irs.setBusinessDays(spotLag);
        irs.setMultiplier(1.);

        IrsDealRequest.Leg leg1 = require(r.leg1, "leg1");
        irs.setTypeOfInterest(rateType(leg1, "leg1"));
        irs.setInterestRate(rate(leg1, "leg1"));
        irs.setFrequency(Frequency.fromCode(require(leg1.frequency, "leg1.frequency")));
        irs.setDaycount(DaycountBasis.fromCode(require(leg1.daycount, "leg1.daycount")));
        irs.setAccrualDaycount(irs.getDaycount());
        irs.setRollConvention(RollConvention.fromCode(require(leg1.rollConvention, "leg1.rollConvention")));
        irs.setFloatingTerms(floatingTerms(leg1, "leg1", irs, LegType.LEG_1));

        IrsDealRequest.Leg leg2 = require(r.leg2, "leg2");
        irs.setTypeOfInterestLeg2(rateType(leg2, "leg2"));
        irs.setInterestRateLeg2(rate(leg2, "leg2"));
        irs.setFrequencyLeg2(Frequency.fromCode(require(leg2.frequency, "leg2.frequency")));
        irs.setDaycountLeg2(DaycountBasis.fromCode(require(leg2.daycount, "leg2.daycount")));
        irs.setRollConventionLeg2(RollConvention.fromCode(require(leg2.rollConvention, "leg2.rollConvention")));
        irs.setFloatingTermsLeg2(floatingTerms(leg2, "leg2", irs, LegType.LEG_2));

        if (!irs.isFloating(LegType.LEG_1) && !irs.isFloating(LegType.LEG_2)) {
            throw new IllegalArgumentException("At least one leg must be floating");
        }

        AmortizationSchedule amortization = AmortizationSchedule.fromCode(
                r.amortization == null || r.amortization.isBlank() ? AmortizationSchedule.IOL.getCode() : r.amortization);
        if (amortization == AmortizationSchedule.NONE) {
            amortization = AmortizationSchedule.IOL;
        }
        boolean amortizing = amortization != AmortizationSchedule.IOL;
        irs.setAmortizationSchedule(amortization);
        irs.setAmortizationLeg(amortizing ? LegType.fromCode(require(r.amortizationLeg, "amortizationLeg")) : null);
        irs.setPreAmortizationPeriods(amortizing && r.preAmortizationPeriods != null ? r.preAmortizationPeriods : 0);
        if (irs.getPreAmortizationPeriods() < 0) {
            throw new IllegalArgumentException("The pre-amortization periods cannot be negative");
        }

        // campi obbligatori del livello cash flow senza significato per uno swap
        irs.setForm(Form.REGISTERED);
        irs.setAccrualScheduleType(AccrualScheduleType.NONE);
        irs.setCompounding(Compounding.SIMPLE);
        irs.setIssuePrice(100.);
        irs.setRedempionPrice(100.);

        irs.setDescription(r.description != null && !r.description.isBlank() ? r.description : description(irs));
    }

    private static TypeOfInterest rateType(IrsDealRequest.Leg leg, String name) {
        return switch (require(leg.rateType, name + ".rateType")) {
            case "FIXED" -> TypeOfInterest.FIXED;
            case "FLOATING" -> TypeOfInterest.FLOATING;
            default -> throw new IllegalArgumentException(name + ".rateType must be FIXED or FLOATING: " + leg.rateType);
        };
    }

    /**
     * Tasso della gamba: per il variabile quello corrente, se indicato;
     * altrimenti lo mette addCashFlows dal fixing.
     */
    private static double rate(IrsDealRequest.Leg leg, String name) {
        return "FIXED".equals(leg.rateType) ? require(leg.rate, name + ".rate") : leg.rate == null ? 0. : leg.rate;
    }

    private FloatingRateTerms floatingTerms(IrsDealRequest.Leg leg, String name, IrsMasterData irs, LegType legType) {
        FloatingRateTerms terms = new FloatingRateTerms();
        if (!irs.isFloating(legType)) {
            return terms;
        }
        Frequency frequency = irs.frequency(legType);
        if (!frequency.isCouponFrequency()) {
            throw new IllegalArgumentException(name + ": frequency " + frequency.getCode() + " not allowed");
        }
        terms.setSpread(leg.spread == null ? 0. : leg.spread);
        terms.setFixingLagDays(leg.fixingLagDays == null ? 2 : leg.fixingLagDays);
        terms.setFixingDayType(FixingDayType.BUSINESS_DAYS);
        terms.setCouponPm(CouponProjectionMethod.FORWARD_CURVE);
        // codice e scadenza: i fixing di un'altra scadenza entrerebbero nei flussi senza errori
        String indexCode = require(leg.indexCode == null || leg.indexCode.isBlank() ? null : leg.indexCode, name + ".indexCode");
        Tenor tenor = Tenor.fromCode(require(leg.indexMonths, name + ".indexMonths") + "M");
        RefRateIndex index = refRateIndexDAO.findByCodeAndTenor(indexCode, tenor);
        if (index == null) {
            throw new NoSuchElementException(name + ": index not found: " + indexCode + " " + tenor.getCode());
        }
        terms.setProjectionIndex(index);
        if (leg.projectionCurve != null && !leg.projectionCurve.isBlank()) {
            YieldCurveEntity curve = yieldCurveEntityDAO.findByCode(leg.projectionCurve);
            if (curve == null) {
                throw new NoSuchElementException("Curve not found: " + leg.projectionCurve);
            }
            terms.setProjectionCurveId(curve.getIdYieldCurve());
        }
        return terms;
    }

    private static String description(IrsMasterData irs) {
        String plan = switch (irs.getAmortizationSchedule()) {
            case SAS -> "French ";
            case SLP -> "Italian ";
            case IOL, NONE -> "";
        };
        return "IRS " + plan + legDescription(irs, LegType.LEG_1) + " / " + legDescription(irs, LegType.LEG_2) + " "
                + String.format("%,.0f", irs.getNotional()) + " " + irs.getCurrency().getIsoCode()
                + " " + irs.getIssueDate() + "/" + irs.getMaturityDate();
    }

    private static String legDescription(IrsMasterData irs, LegType leg) {
        if (!irs.isFloating(leg)) {
            return irs.interestRate(leg) + "%";
        }
        FloatingRateTerms terms = irs.floatingTerms(leg);
        String index = terms.getProjectionIndex().getCode();
        double spreadBp = Math.round(terms.getSpread() * 1e6) / 100.;
        return index + " " + terms.indexMonths() + "M" + (spreadBp == 0. ? "" : (spreadBp > 0 ? " +" : " ") + spreadBp + "bp");
    }

    // ------------------------------------------------------------------------
    // -- Flussi e fixing
    // ------------------------------------------------------------------------

    /**
     * Periodo di una gamba con il suo indice: identifica un fixing applicato.
     */
    private record FixingKey(LegType leg, LocalDate start, Integer indexId) {

        static FixingKey of(IrsMasterData irs, CashFlowItem item) {
            FloatingRateTerms terms = irs.floatingTerms(item.getLegType());
            return new FixingKey(item.getLegType(), item.getStartDate().toLocalDate(),
                    terms.getProjectionIndex() == null ? null : terms.getProjectionIndex().getRefRateIndexId());
        }
    }

    /**
     * Fixing dell'indice gia' nei flussi: interesse / (nozionale x frazione
     * d'anno) meno lo spread. Da leggere prima di cambiare i termini.
     */
    private static Map<FixingKey, Double> appliedFixings(IrsMasterData irs) {
        Map<FixingKey, Double> fixings = new HashMap<>();
        for (CashFlowItem item : irs.getCashFlows()) {
            LegType leg = item.getLegType();
            if (irs.isFloating(leg) && item.getCashFlowStatus() != CashFlowStatus.ESTIMATED) {
                fixings.put(FixingKey.of(irs, item),
                        item.getInterest() / (irs.notional(item) * yearFraction(irs, item)) - irs.floatingTerms(leg).getSpread());
            }
        }
        return fixings;
    }

    /**
     * Flussi delle due gambe con il loro stato: PAID quelli pagati fino
     * all'ultima chiusura (quelli della chiusura in corso li marca lo step
     * COUPON), RECORDED i variabili con il fixing, ESTIMATED gli altri.
     *
     * Fixing di un periodo, nell'ordine: tasso corrente della richiesta (solo
     * l'ultimo periodo gia' fissabile), market_quote, quello gia' applicato prima della
     * modifica. Se manca e il periodo e' gia' iniziato lo swap si rifiuta; se
     * deve ancora iniziare resta stimato e lo fissa la chiusura.
     */
    private void addCashFlows(IrsMasterData irs, IrsDealRequest r, Map<FixingKey, Double> applied) {
        LocalDate official = marketDataService.getOfficialDate();
        LocalDate lastOfficial = sbcDAO.findBySbcId(1).getLastOfficialDate();
        Calendar calendar = calendar(irs);
        for (LegType leg : LegType.values()) {
            if (irs.isFloating(leg) && leg(r, leg).rate == null) {
                estimateRate(irs, leg, appliedRate(irs, leg, applied));
            }
        }
        irs.getCashFlows().addAll(irsCalculator.generateCashFlows(irs, calendar));

        for (LegType leg : LegType.values()) {
            List<CashFlowItem> items = irs.cashFlows(leg);
            if (irs.isFloating(leg)) {
                // dalla richiesta arriva il tasso del periodo: l'indice e' quello meno lo spread
                Double current = leg(r, leg).rate == null ? null
                        : leg(r, leg).rate / 100. - irs.floatingTerms(leg).getSpread();
                applyFixings(irs, leg, items, current, applied, official, calendar);
            }
            for (CashFlowItem item : items) {
                if (!item.getPaymentDate().toLocalDate().isAfter(lastOfficial)) {
                    item.setCashFlowStatus(CashFlowStatus.PAID);
                }
            }
        }
    }

    /**
     * Tasso di partenza delle stime: il fixing del periodo in corso o l'ultimo
     * pubblicato. Senza fixing le stime restano a zero (la valutazione usa la
     * curva), tranne quando il nozionale dipende da quel tasso.
     *
     * @param known tasso gia' applicato allo swap registrato, null se nessuno
     */
    private void estimateRate(IrsMasterData irs, LegType leg, Double known) {
        double rate;
        try {
            rate = currentRate(irs, leg).annualRate();
        } catch (IllegalArgumentException ex) {
            if (known == null) {
                if (irs.replannedLeg() == leg) {
                    throw ex;
                }
                return;
            }
            rate = known;
        }
        if (leg == LegType.LEG_1) {
            irs.setInterestRate(rate);
        } else {
            irs.setInterestRateLeg2(rate);
        }
    }

    /**
     * Ultimo tasso gia' applicato a una gamba, punti percentuali.
     */
    private static Double appliedRate(IrsMasterData irs, LegType leg, Map<FixingKey, Double> applied) {
        return applied.entrySet().stream().filter(e -> e.getKey().leg() == leg)
                .max(Comparator.comparing(e -> e.getKey().start()))
                .map(e -> RateFixing.couponRate(e.getValue(), irs.floatingTerms(leg)) * 100.).orElse(null);
    }

    private static IrsDealRequest.Leg leg(IrsDealRequest r, LegType leg) {
        return leg == LegType.LEG_1 ? r.leg1 : r.leg2;
    }

    private void applyFixings(IrsMasterData irs, LegType leg, List<CashFlowItem> items, Double current,
            Map<FixingKey, Double> applied, LocalDate official, Calendar calendar) {
        FloatingRateTerms terms = irs.floatingTerms(leg);
        List<CashFlowItem> fixable = items.stream()
                .filter(i -> !RateFixing.fixingDate(i.getStartDate().toLocalDate(), terms, calendar).isAfter(official))
                .toList();
        for (int k = 0; k < fixable.size(); k++) {
            CashFlowItem item = fixable.get(k);
            LocalDate start = item.getStartDate().toLocalDate();
            LocalDate fixingDate = RateFixing.fixingDate(start, terms, calendar);
            Double index = k == fixable.size() - 1 ? current : null;
            if (index == null) {
                index = quotedFixing(terms, fixingDate);
            }
            if (index == null) {
                index = applied.get(FixingKey.of(irs, item));
            }
            if (index == null) {
                if (start.isBefore(official)) {
                    throw new IllegalArgumentException(leg.getDescription() + ": missing index fixing of " + fixingDate
                            + " for the period from " + start + (k == fixable.size() - 1 ? ", type the current rate" : ""));
                }
                continue;
            }
            // come RateFixingService: anche tasso della gamba, stime e nozionali successivi
            IrsCalculator.applyRate(irs, item, RateFixing.couponRate(index, terms));
            item.setCashFlowStatus(CashFlowStatus.RECORDED);
        }
    }

    private Double quotedFixing(FloatingRateTerms terms, LocalDate fixingDate) {
        if (terms.getProjectionIndex() == null) {
            return null;
        }
        MarketQuote quote = marketQuoteDAO.findQuote(
                terms.getProjectionIndex().getMarketQuoteDefinition().getMarketQuoteDefinitionId(), fixingDate);
        return quote == null || quote.getPrice() == null ? null : quote.getPrice().doubleValue();
    }

    private static double yearFraction(IrsMasterData irs, CashFlowItem item) {
        LegType leg = item.getLegType();
        return irs.daycount(leg).calculate(item.getStartDate().toLocalDate(), item.getEnddate().toLocalDate(), irs.frequency(leg));
    }

    // ------------------------------------------------------------------------
    // -- Helper privati
    // ------------------------------------------------------------------------

    private IrsDto dto(IrsMasterData irs) {
        return IrsDto.of(irs, yieldCurveEntityDAO::getCodeFromId);
    }

    private static TxnSide side(IrsDealRequest r) {
        TxnSide side = TxnSide.fromCode(require(r.side, "side"));
        require(r.counterpartyId, "counterpartyId");
        require(r.positionMdId, "positionMdId");
        return side;
    }

    private static double upfront(IrsDealRequest r) {
        return r.upfront == null ? 0. : r.upfront;
    }

    private LocalDate tradeDate(IrsDealRequest r) {
        return r.tradeDate != null ? r.tradeDate : marketDataService.getOfficialDate();
    }

    private static Calendar calendar(IrsMasterData irs) {
        return new Calendar(irs.getCurrencyList());
    }

    private static <T> T require(T value, String name) {
        if (value == null || (value instanceof String s && s.isBlank())) {
            throw new IllegalArgumentException("Missing required field: " + name);
        }
        return value;
    }
}
