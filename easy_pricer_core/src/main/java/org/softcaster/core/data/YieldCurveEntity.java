package org.softcaster.core.data;

import jakarta.persistence.CascadeType;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.softcaster.engine.enums.OffsetType;

@Entity
@Table(name = "yield_curve")
@SuppressWarnings("PersistenceUnitPresent")

public class YieldCurveEntity implements Serializable {

    @Id
    @SequenceGenerator(name = "yield_curve_seq", sequenceName = "yield_curve_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "yield_curve_seq")
    @Column(name = "id_yield_curve", columnDefinition = "INTEGER")
    private Integer idYieldCurve;

    @Column(name = "code")
    private String code;

    @Column(name = "description")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency", nullable = true)
    private Currency currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "calendar", nullable = true)
    private Calendar calendar;

    @OneToMany(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @Fetch(value = FetchMode.SUBSELECT)
    @JoinColumn(name = "yield_curve", nullable = false) // FK in child table yield_curve_item
    private List<YieldCurveItem> items = new ArrayList<>();

    @Column(name = "provider")
    private String provider;

    // chiave con cui si interroga il provider; vuota = code della curva
    // (per CBonds la valuta: CHF, USD...)
    @Column(name = "provider_code")
    private String providerCode;

    // curva di supporto (id di yield_curve): ne completa le scadenze brevi
    // mancanti, prima del primo swap/OIS (YieldCurveBuilder.withFillCurve)
    @Column(name = "fill_curve")
    private Integer fillCurve;

    public Integer getFillCurve() {
        return fillCurve;
    }

    public void setFillCurve(Integer fillCurve) {
        this.fillCurve = fillCurve;
    }

    public Integer getIdYieldCurve() {
        return idYieldCurve;
    }

    public void setIdYieldCurve(Integer idYieldCurve) {
        this.idYieldCurve = idYieldCurve;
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

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (getIdYieldCurve() == null || obj == null || getClass() != obj.getClass()) {
            return false;
        }
        YieldCurveEntity that = (YieldCurveEntity) obj;
        return getIdYieldCurve().equals(that.getIdYieldCurve());
    }

    @Override
    public int hashCode() {
        return getIdYieldCurve() == null ? 0 : idYieldCurve.hashCode();
    }

    @Override
    public String toString() {
        return code;
    }

    /**
     * @return the currency
     */
    public Currency getCurrency() {
        return currency;
    }

    /**
     * @param currency the currency to set
     */
    public void setCurrency(Currency currency) {
        this.currency = currency;
    }

    /**
     * @return the calendar
     */
    public Calendar getCalendar() {
        return calendar;
    }

    /**
     * @param calendar the calendar to set
     */
    public void setCalendar(Calendar calendar) {
        this.calendar = calendar;
    }

    /**
     * @return the items
     */
    public List<YieldCurveItem> getItems() {
        return items;
    }

    /**
     * @param items the items to set
     */
    public void setItems(List<YieldCurveItem> items) {
        this.items = items;
    }

    /**
     * @return the provider
     */
    public String getProvider() {
        return provider;
    }

    /**
     * @param provider the provider to set
     */
    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getProviderCode() {
        return providerCode;
    }

    public void setProviderCode(String providerCode) {
        this.providerCode = providerCode == null || providerCode.isBlank() ? null : providerCode.trim();
    }

    /**
     * Chiave per il refresh dal provider: provider_code se indicato,
     * altrimenti il codice della curva.
     * @return 
     */
    public String getProviderKey() {
        return providerCode != null && !providerCode.isBlank() ? providerCode : code;
    }

    /**
     * Giorno a cui si riferiscono i tassi del buffer, null se non e' noto o
     * non e' lo stesso per tutti i nodi.
     */
    public java.time.LocalDate findPriceDate() {
        List<java.time.LocalDate> dates = items.stream().map(YieldCurveItem::getPriceDate).distinct().toList();
        return dates.size() == 1 ? dates.get(0) : null;
    }

    public int[] getBucketYears() {
        final short years = (short) OffsetType.YEARS.getId();     
        final short months = (short) OffsetType.MONTHS.getId();

        return items.stream()
                .filter(it -> it.getOffsetType() != null && it.getOffsetValue() != null && it.getOffsetValue() > 0)
                .mapToInt(it -> {
                    if (it.getOffsetType() == years) {
                        return it.getOffsetValue();
                    }
                    if (it.getOffsetType() == months && it.getOffsetValue() % 12 == 0) {
                        return it.getOffsetValue() / 12;
                    }
                    return 0; // sub-year or non-integer tenors are not buckets
                })
                .filter(y -> y > 0)
                .distinct()
                .sorted()
                .toArray();
    }
}
