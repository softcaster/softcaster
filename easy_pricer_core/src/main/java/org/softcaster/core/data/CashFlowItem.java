package org.softcaster.core.data;

import java.io.Serializable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.sql.Types;
import org.hibernate.annotations.JdbcTypeCode;
import org.softcaster.core.data.converters.CashFlowStatusConverter;
import org.softcaster.core.data.converters.LegTypeConverter;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.LegType;

@Entity
@Table(name = "cash_flow_item")
@SuppressWarnings("PersistenceUnitPresent")

public class CashFlowItem implements Serializable {

    @Id
    @SequenceGenerator(name = "cash_flow_item_seq", sequenceName = "cash_flow_item_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.AUTO, generator = "cash_flow_item_seq")
    @Column(name = "id_cash_flow_item", columnDefinition = "INTEGER")
    private Integer idCashFlowItem;

    @Column(name = "master_data", insertable = false, updatable = false)
    private Integer masterData;

    @Column(name = "start_date")
    private java.sql.Date startDate;

    @Column(name = "end_date")
    private java.sql.Date endDate;

    // giorno di incasso (post-festivi); se non indicata al salvataggio e' endDate
    @Column(name = "payment_date", nullable = false)
    private java.sql.Date paymentDate;

    // gamba dello swap; LEG_1 per gli strumenti con un solo piano (titoli, mutui)
    @Convert(converter = LegTypeConverter.class)
    @Column(name = "leg_type", nullable = false)
    private LegType legType = LegType.LEG_1;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "interest")
    private Double interest;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "amount")
    private Double amount;

    // swap con nozionale che si ammortizza: nozionale del periodo; null = quello del contratto
    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "notional")
    private Double notional;

    @Convert(converter = CashFlowStatusConverter.class)
    @Column(name = "cash_flow_status")
    private CashFlowStatus cashFlowStatus;

    @PrePersist
    void defaultPaymentDate() {
        paymentDate = getPaymentDate();
    }

    public Integer getIdCashFlowItem() {
        return idCashFlowItem;
    }

    public void setIdCashFlowItem(Integer idCashFlowItem) {
        this.idCashFlowItem = idCashFlowItem;
    }

    public java.sql.Date getStartDate() {
        return startDate;
    }

    public void setStartDate(java.sql.Date startDate) {
        this.startDate = startDate;
    }

    public java.sql.Date getEnddate() {
        return endDate;
    }

    public void setEndDate(java.sql.Date endDate) {
        this.endDate = endDate;
    }

    public java.sql.Date getPaymentDate() {
        return paymentDate != null ? paymentDate : endDate;
    }

    public void setPaymentDate(java.sql.Date paymentDate) {
        this.paymentDate = paymentDate;
    }

    public LegType getLegType() {
        return legType;
    }

    public void setLegType(LegType legType) {
        this.legType = legType == null ? LegType.LEG_1 : legType;
    }

    public Double getInterest() {
        return interest;
    }

    public void setInterest(Double interest) {
        this.interest = interest;
    }

    public Double getAmount() {
        return amount;
    }

    public void setAmount(Double amount) {
        this.amount = amount;
    }

    public Double getNotional() {
        return notional;
    }

    public void setNotional(Double notional) {
        this.notional = notional;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (getIdCashFlowItem() == null || obj == null || getClass() != obj.getClass()) {
            return false;
        }
        CashFlowItem that = (CashFlowItem) obj;
        return getIdCashFlowItem().equals(that.getIdCashFlowItem());
    }

    @Override
    public int hashCode() {
        return getIdCashFlowItem() == null ? 0 : idCashFlowItem.hashCode();
    }

    /**
     * @return the masterData
     */
    public Integer getMasterData() {
        return masterData;
    }

    /**
     * @param masterData the masterData to set
     */
    public void setMasterData(Integer masterData) {
        this.masterData = masterData;
    }

    /**
     * @return the cashFlowStatus
     */
    public CashFlowStatus getCashFlowStatus() {
        return cashFlowStatus;
    }

    /**
     * @param cashFlowStatus the cashFlowStatus to set
     */
    public void setCashFlowStatus(CashFlowStatus cashFlowStatus) {
        this.cashFlowStatus = cashFlowStatus;
    }

}
