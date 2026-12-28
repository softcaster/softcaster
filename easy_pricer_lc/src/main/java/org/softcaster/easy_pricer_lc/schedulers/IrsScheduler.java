package org.softcaster.easy_pricer_lc.schedulers;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.Hibernate;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.core.data.MasterData;
import org.softcaster.core.data.PositionDetail;
import org.softcaster.core.data.account.AccountingEvent;
import org.softcaster.core.data.account.AccountingEventAccruals;
import org.softcaster.engine.enums.AccountingEventStatus;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.EventSourceType;
import org.softcaster.engine.enums.EventType;
import org.softcaster.engine.utils.NumberUtils;
import org.springframework.stereotype.Component;

/**
 * Pagamenti di un interest rate swap (step COUPON): un evento per ogni flusso
 * con data di pagamento in (from, to], gamba per gamba. Importo per la
 * posizione: chi compra incassa la gamba 2 e paga la gamba 1, chi vende il
 * contrario.
 *
 * Nessun evento di rateo: il MtM di chiusura (IrsEvaluator) lo comprende.
 */
@Component("IRS")
public class IrsScheduler implements IScheduler {

    @Override
    public List<AccountingEvent> getAccountingEvents(EventType eventType, PositionDetail detail, MasterData masterData,
            LocalDate from, LocalDate to) {
        if (eventType != EventType.COUPON || !(Hibernate.unproxy(masterData) instanceof IrsMasterData irs)) {
            return null;
        }
        double contracts = detail.getBuyQty() - detail.getSellQty();
        if (NumberUtils.isZero(contracts)) {
            return null;
        }
        List<AccountingEvent> events = new ArrayList<>();
        for (CashFlowItem item : irs.paymentsIn(from, to)) {
            LocalDate paymentDate = item.getPaymentDate().toLocalDate();
            if (item.getCashFlowStatus() == CashFlowStatus.ESTIMATED) {
                throw new IllegalStateException(irs.getCode() + ": payment of " + paymentDate + " on "
                        + item.getLegType().getDescription() + " not fixed yet");
            }
            AccountingEventAccruals event = new AccountingEventAccruals();
            event.setAccrualAmount(irs.buyerAmount(item) * contracts);
            event.setAccountingNominal(contracts);
            event.setCouponRate(irs.interestRate(item.getLegType()));
            event.setDaycount(irs.daycount(item.getLegType()));
            event.setDays((int) ChronoUnit.DAYS.between(item.getStartDate().toLocalDate(), item.getEnddate().toLocalDate()));
            event.setCreatedAt(LocalDateTime.now());
            event.setEventStatus(AccountingEventStatus.NEW);
            event.setEventType(EventType.COUPON);
            event.setPositionDetail(detail.getIdPositionDetail());
            event.setSourceId(detail.getIdPositionDetail());
            event.setSourceType(EventSourceType.INSTRUMENT);
            event.setEventKey(irs.getCode() + " [" + detail.getIdPositionDetail() + "] [" + EventType.COUPON.getCode() + "]"
                    + paymentDate + " " + item.getLegType().getCode());
            event.setGeneratedBy(irs.getIdMasterData());
            event.setGeneratedRef(irs.getCode());
            events.add(event);
        }
        return events;
    }
}
