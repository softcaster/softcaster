/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_proc.processors;

import org.softcaster.engine.enums.TxnOrigin;
import org.softcaster.core.data.IrsMasterData;
import org.hibernate.Hibernate;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.FinancialTxn;
import org.softcaster.core.data.MasterData;
import org.softcaster.core.data.SecurityMasterData;
import org.softcaster.core.data.account.AccountingEvent;
import org.softcaster.core.data.account.AccountingEventAccruals;
import org.softcaster.easy_pricer_mds_core.calc.CashFlowInstrumentCalculator;
import org.softcaster.easy_pricer_proc.exceptions.TxnProcessingException;
import org.softcaster.engine.enums.AccountingEventStatus;
import org.softcaster.engine.enums.EventSourceType;
import org.softcaster.engine.enums.EventType;
import org.softcaster.engine.enums.TxnSide;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class BackdatedTxnProcessor {

    @Autowired
    private CashFlowInstrumentCalculator bondCalculator;

    private static final Logger log = LoggerFactory.getLogger(BackdatedTxnProcessor.class);

    private String getEventKeyTrade(FinancialTxn txn) {
        String eventKey = txn.getMasterData().getCode() + " [" + txn.getIdFinancialTxn() + "] " + "[" + EventType.SETTLEMENT.getCode() + "]" + txn.getSettlement();
        return eventKey;
    }

    // Con la transazione: piu' deal retrodatati sulla stessa posizione hanno i propri
    // eventi, distinti anche da quelli della chiusura (BondScheduler)
    private String getEventKeyCoupon(MasterData masterData, Integer positionDetailId, LocalDate endDate, FinancialTxn txn) {
        String eventKey = masterData.getCode() + " [" + positionDetailId + "] " + "[" + EventType.COUPON.getCode() + "]" + endDate + " txn " + txn.getIdFinancialTxn();
        return eventKey;
    }

    private String getEventKeyAccrual(MasterData masterData, Integer positionDetailId, LocalDate endDate, FinancialTxn txn) {
        String eventKey = masterData.getCode() + " [" + positionDetailId + "] " + "[" + EventType.ACCRUAL.getCode() + "]" + endDate + " txn " + txn.getIdFinancialTxn();
        return eventKey;
    }

    /**
     * @param officialDate     il rateo del deal arriva a questa data
     * @param lastOfficialDate le cedole fino a questa data sono del deal; quelle
     *                         in (lastOfficialDate, officialDate] le genera la
     *                         chiusura, sulla posizione che comprende il deal
     */
    public List<AccountingEvent> generateEvents(FinancialTxn txn, Integer positionDetailId, LocalDate officialDate, LocalDate lastOfficialDate) throws TxnProcessingException {

        List<AccountingEvent> events = new ArrayList<>();
        try {
            // Evento di settlement
            generateSettlementEvent(txn, positionDetailId, events);
            // Eventuali cedole antergate
            generateCouponEvents(officialDate, lastOfficialDate, txn, positionDetailId, events);
            generateSwapPayments(lastOfficialDate, txn, positionDetailId, events);
            // Ultimo rateo
            generateAccrualEvents(officialDate, txn, positionDetailId, events);
        } catch (Exception e) {
            log.error("### Error processing txn: " + txn.getIdFinancialTxn());
            throw new TxnProcessingException(e.getLocalizedMessage());
        }

        return events;
    }

    /**
     * Storno di ratei e cedole di un deal cancellato o sostituito da un amend:
     * cio' che il deal ha maturato dal settlement a oggi, nelle chiusure insieme
     * alla posizione o da retrodatato. Sono gli stessi periodi di generateEvents.
     * Il nominale resta quello del deal e cambia segno solo l'importo: storno in
     * negativo sugli stessi conti (un nominale opposto andrebbe sui conti della
     * posizione corta).
     */
    public List<AccountingEvent> generateReversalEvents(FinancialTxn txn, Integer positionDetailId, LocalDate officialDate, LocalDate lastOfficialDate) throws TxnProcessingException {
        List<AccountingEvent> events = new ArrayList<>();
        try {
            generateCouponEvents(officialDate, lastOfficialDate, txn, positionDetailId, events);
            generateAccrualEvents(officialDate, txn, positionDetailId, events);
        } catch (Exception e) {
            log.error("### Error reversing txn: " + txn.getIdFinancialTxn());
            throw new TxnProcessingException(e.getLocalizedMessage());
        }
        for (AccountingEvent event : events) {
            if (event instanceof AccountingEventAccruals accrual) {
                accrual.setAccrualAmount(-accrual.getAccrualAmount());
                accrual.setEventKey(accrual.getEventKey() + " REV");
            }
        }
        return events;
    }

    private void generateSettlementEvent(FinancialTxn txn, Integer positionDetailId, List<AccountingEvent> events) {
        if (txn != null && events != null) {
            AccountingEvent event = null;
            try {
                String eventKey = getEventKeyTrade(txn);

                // Genero AccountingEvent
                event = new AccountingEvent();
                event.setSourceId(txn.getIdFinancialTxn());
                event.setEventStatus(AccountingEventStatus.NEW);
                event.setEventType(EventType.SETTLEMENT);
                event.setSourceType(EventSourceType.TRADE);
                event.setEventKey(eventKey);
                event.setCreatedAt(LocalDateTime.now());
                event.setPositionDetail(positionDetailId);
                event.setGeneratedBy(txn.getMasterData().getIdMasterData());
                event.setGeneratedRef("");
            } catch (Exception e) {
                log.error("### Error generating settlement event for  txn: " + txn.getIdFinancialTxn());
                throw new TxnProcessingException(e.getLocalizedMessage());
            }
            events.add(event);
        }
    }

    private void generateCouponEvents(LocalDate officialDate, LocalDate lastOfficialDate, FinancialTxn txn, Integer positionDetailId, List<AccountingEvent> events) {
        if (txn != null && events != null) {
            if (txn.getMasterData() instanceof SecurityMasterData smd) {
                if (smd != null) {
                    try {
                        List<CashFlowItem> cashFlow = smd.getCashFlows();
                        if (cashFlow != null && !cashFlow.isEmpty()) {
                            AccountingEventAccruals event = null;
                            for (CashFlowItem item : cashFlow) {
                                LocalDate settlement = txn.getSettlement().toLocalDate();
                                LocalDate start = item.getStartDate().toLocalDate();
                                LocalDate end = item.getEnddate().toLocalDate();
                                if (start.isAfter(officialDate)) {
                                    break;
                                }
                                if (end.isAfter(settlement) && !end.isAfter(lastOfficialDate)) {
                                    event = new AccountingEventAccruals();
                                    event.setSourceId(txn.getIdFinancialTxn());
                                    event.setEventStatus(AccountingEventStatus.NEW);
                                    event.setEventType(EventType.COUPON);
                                    event.setSourceType(EventSourceType.INSTRUMENT);
                                    event.setEventKey(getEventKeyCoupon(smd, positionDetailId, item.getEnddate().toLocalDate(), txn));
                                    event.setCreatedAt(LocalDateTime.now());
                                    event.setPositionDetail(positionDetailId);
                                    event.setGeneratedBy(txn.getMasterData().getIdMasterData());
                                    event.setGeneratedRef(smd.getCode());
                                    double nominal = signedNominal(txn);
                                    double accrualAmount = (nominal * item.getInterest() * smd.getMultiplier());
                                    // Intero coupon
                                    event.setAccrualAmount(accrualAmount);
                                    event.setAccountingNominal(nominal);
                                    event.setCouponRate(item.getInterest());
                                    event.setDaycount(smd.getAccrualDaycount());
                                    LocalDate to = item.getEnddate().toLocalDate();
                                    LocalDate from = item.getStartDate().toLocalDate();
                                    int days = (int) java.time.temporal.ChronoUnit.DAYS.between(from, to);
                                    event.setDays(days);
                                    events.add(event);
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.error("### Error generating coupon events for txn: " + txn.getIdFinancialTxn());
                        throw new TxnProcessingException(e.getLocalizedMessage());
                    }
                }
            }
        }
    }

    /**
     * Swap retrodatato (di solito il nuovo deal di un amend): i pagamenti in
     * (regolamento, lastOfficialDate], come IrsScheduler nella chiusura. Lo
     * storno e' di LoanLifeCycleEvents.reversalEvents.
     */
    private void generateSwapPayments(LocalDate lastOfficialDate, FinancialTxn txn, Integer positionDetailId, List<AccountingEvent> events) {
        if (!(Hibernate.unproxy(txn.getMasterData()) instanceof IrsMasterData irs) || txn.getTxnOrigin() == TxnOrigin.EOD) {
            return;
        }
        double contracts = signedNominal(txn);
        for (CashFlowItem item : irs.paymentsIn(txn.getSettlement().toLocalDate(), lastOfficialDate)) {
            AccountingEventAccruals event = new AccountingEventAccruals();
            event.setSourceId(positionDetailId);
            event.setEventStatus(AccountingEventStatus.NEW);
            event.setEventType(EventType.COUPON);
            event.setSourceType(EventSourceType.INSTRUMENT);
            event.setEventKey(irs.getCode() + " [" + positionDetailId + "] [" + EventType.COUPON.getCode() + "]"
                    + item.getPaymentDate() + " " + item.getLegType().getCode() + " txn " + txn.getIdFinancialTxn());
            event.setCreatedAt(LocalDateTime.now());
            event.setPositionDetail(positionDetailId);
            event.setGeneratedBy(irs.getIdMasterData());
            event.setGeneratedRef(irs.getCode());
            event.setAccrualAmount(irs.buyerAmount(item) * contracts);
            event.setAccountingNominal(contracts);
            event.setCouponRate(irs.interestRate(item.getLegType()));
            event.setDaycount(irs.daycount(item.getLegType()));
            event.setDays((int) ChronoUnit.DAYS.between(item.getStartDate().toLocalDate(), item.getEnddate().toLocalDate()));
            events.add(event);
        }
    }

    // Nominale della transazione con segno, senza multiplier (PositionAccountingEvent):
    // negativo per una vendita
    private static double signedNominal(FinancialTxn txn) {
        return txn.getTxnSide() == TxnSide.SELL ? -txn.getQuantity() : txn.getQuantity();
    }

    // Ho 2 casi
    // 1) Nessun coupon scade tra trade date e official date, calcolo rateo tra settlement e official date
    // 2) Ho almeno una cedola tra trade date e official date. Allora calcolo rateo tra end-date dell' ultima
    // cedola e official date
    private void generateAccrualEvents(LocalDate officialDate, FinancialTxn txn, Integer positionDetailId, List<AccountingEvent> events) {
        if (txn != null && events != null) {
            if (txn.getMasterData() instanceof SecurityMasterData smd) {
                if (smd != null) {
                    try {
                        // scorro eventi per vedere se esiste un evento di stacco cedola
                        LocalDate lastEndDate = txn.getSettlement().toLocalDate();
                        List<CashFlowItem> cashFlow = smd.getCashFlows();
                        if (cashFlow != null && !cashFlow.isEmpty()) {
                            for (CashFlowItem item : cashFlow) {
                                LocalDate start = item.getStartDate().toLocalDate();
                                LocalDate end = item.getEnddate().toLocalDate();
                                if (start.isAfter(officialDate)) {
                                    break;
                                }
                                // Stacco alla data ufficiale compreso: il rateo arriva alla cedola piena
                                if (end.isAfter(lastEndDate) && !end.isAfter(officialDate)) {
                                    AccountingEventAccruals accountingEvent = new AccountingEventAccruals();
                                    double nominal = signedNominal(txn);
                                    // accrual fino a settlement txn
                                    double accrualsFrom = bondCalculator.getAccruals(smd, lastEndDate);
                                    // A scadenza cedola rateo pieno
                                    double accrualsTo = item.getInterest();
                                    double accruals = (accrualsTo - accrualsFrom) * nominal * smd.getMultiplier();
                                    accountingEvent.setAccrualAmount(accruals);
                                    accountingEvent.setAccountingNominal(nominal);
                                    accountingEvent.setCouponRate(smd.getInterestRate());
                                    accountingEvent.setDaycount(smd.getAccrualDaycount());
                                    long days = ChronoUnit.DAYS.between(lastEndDate, end);
                                    accountingEvent.setDays((int) days);
                                    accountingEvent.setCreatedAt(LocalDateTime.now());
                                    accountingEvent.setEventStatus(AccountingEventStatus.NEW);
                                    accountingEvent.setEventType(EventType.ACCRUAL);
                                    accountingEvent.setPositionDetail(positionDetailId);
                                    accountingEvent.setSourceId(positionDetailId);
                                    accountingEvent.setSourceType(EventSourceType.INSTRUMENT);
                                    accountingEvent.setEventKey(getEventKeyAccrual(smd, positionDetailId, end, txn));
                                    accountingEvent.setGeneratedBy(smd.getIdMasterData());
                                    accountingEvent.setGeneratedRef(smd.getCode());
                                    accountingEvent.setSourceId(positionDetailId);
                                    events.add(accountingEvent);

                                    lastEndDate = end;
                                }
                            }
                        }

                        // Cedola staccata proprio alla data ufficiale: rateo gia' completo
                        if (!lastEndDate.isBefore(officialDate)) {
                            return;
                        }

                        // genero evento di accrual se nessuna cedola stacca nell' intervallo allora accrual
                        // da settlement a official date, se almeno una cedola stacca accrual da ultima end
                        // date cedola a official date
                        AccountingEventAccruals accountingEvent = new AccountingEventAccruals();
                        double nominal = signedNominal(txn);
                        // accrual in base 100
                        double accrualsFrom = bondCalculator.getAccruals(smd, lastEndDate);
                        double accrualsTo = bondCalculator.getAccruals(smd, officialDate);
                        double accruals = (accrualsTo - accrualsFrom) * nominal * smd.getMultiplier();
                        accountingEvent.setAccrualAmount(accruals);
                        accountingEvent.setAccountingNominal(nominal);
                        accountingEvent.setCouponRate(smd.getInterestRate());
                        accountingEvent.setDaycount(smd.getAccrualDaycount());
                        long days = ChronoUnit.DAYS.between(lastEndDate, officialDate);
                        accountingEvent.setDays((int) days);
                        accountingEvent.setCreatedAt(LocalDateTime.now());
                        accountingEvent.setEventStatus(AccountingEventStatus.NEW);
                        accountingEvent.setEventType(EventType.ACCRUAL);
                        accountingEvent.setPositionDetail(positionDetailId);
                        accountingEvent.setSourceId(positionDetailId);
                        accountingEvent.setSourceType(EventSourceType.INSTRUMENT);
                        accountingEvent.setEventKey(getEventKeyAccrual(smd, positionDetailId, officialDate, txn));
                        accountingEvent.setGeneratedBy(smd.getIdMasterData());
                        accountingEvent.setGeneratedRef(smd.getCode());
                        accountingEvent.setSourceId(positionDetailId);
                        events.add(accountingEvent);

                    } catch (Exception e) {
                        log.error("### Error generating accrual events for txn: " + txn.getIdFinancialTxn());
                        throw new TxnProcessingException(e.getLocalizedMessage());
                    }
                }
            }
        }
    }
}
