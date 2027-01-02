package org.softcaster.core.data;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Gruppo di copertura: uno swap (irs_master_data) che copre piu' mutui. E' solo
 * informativo: non genera operazioni e non blocca le modifiche ai contratti.
 *
 * Si collega ai contratti e non alle transazioni, che cambiano a ogni
 * correzione. Lato e debito residuo si leggono dalla posizione, valuta e
 * nozionale dallo swap: qui non si copiano. Attivo finche' endDate e' vuota.
 */
@Entity
@Table(name = "hedge_group")
@SuppressWarnings("PersistenceUnitPresent")
public class HedgeGroup implements Serializable {

    @Id
    @SequenceGenerator(name = "hedge_group_seq", sequenceName = "hedge_group_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hedge_group_seq")
    @Column(name = "hedge_group_id")
    private Integer hedgeGroupId;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "hedging_swap", nullable = false)
    private Integer hedgingSwap;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "hedge_group_item", joinColumns = @JoinColumn(name = "hedge_group"))
    private Set<HedgeGroupItem> items = new LinkedHashSet<>();

    public boolean isActive() {
        return endDate == null;
    }

    public Integer getHedgeGroupId() {
        return hedgeGroupId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getHedgingSwap() {
        return hedgingSwap;
    }

    public void setHedgingSwap(Integer hedgingSwap) {
        this.hedgingSwap = hedgingSwap;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }

    public Set<HedgeGroupItem> getItems() {
        return items;
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj || (obj instanceof HedgeGroup that && hedgeGroupId != null
                && hedgeGroupId.equals(that.getHedgeGroupId()));
    }

    @Override
    public int hashCode() {
        return HedgeGroup.class.hashCode();
    }

    @Override
    public String toString() {
        return code;
    }
}