package org.softcaster.core.data;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.NamedAttributeNode;
import jakarta.persistence.NamedEntityGraph;
import jakarta.persistence.NamedEntityGraphs;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.io.Serializable;
import org.softcaster.core.data.converters.DaycountConverter;
import org.softcaster.core.data.converters.TenorConverter;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Tenor;

@Entity
@Table(name = "ref_rate_index")
@SuppressWarnings("PersistenceUnitPresent")

@NamedEntityGraphs({
    @NamedEntityGraph(
            name = "RefRateIndex.fullWithCurrencyAndDefinition",
            attributeNodes = {
                @NamedAttributeNode("currency"),
                @NamedAttributeNode("marketQuoteDefinition")}
    )
})

public class RefRateIndex implements Serializable {

    @Id
    @SequenceGenerator(name = "ref_rate_index_seq", sequenceName = "ref_rate_index_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "ref_rate_index_seq")
    @Column(name = "ref_rate_index_id")
    private Integer refRateIndexId;

    @Column(name = "code")
    private String code;

    @Column(name = "description")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency", nullable = true)
    private Currency currency;

    @Convert(converter = DaycountConverter.class)
    @Column(name = "daycount")
    private DaycountBasis daycount;

    @Convert(converter = TenorConverter.class)
    @Column(name = "tenor")
    private Tenor tenor;

    // Serie storica dei fixing (market_quote, tasso in decimale), caricata da
    // Market Data Service (Reference Indexes)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "market_quote_definition_id", nullable = false)
    private MarketQuoteDefinition marketQuoteDefinition;

    // Curva di proiezione dell'indice (id di yield_curve), null = quella
    // collegata ad asset class e valuta (ac_dc_bcy_link). La usano swap e mutui.
    @Column(name = "projection_curve")
    private Integer projectionCurveId;

    public Integer getProjectionCurveId() {
        return projectionCurveId;
    }

    public void setProjectionCurveId(Integer projectionCurveId) {
        this.projectionCurveId = projectionCurveId;
    }

    public Integer getRefRateIndexId() {
        return refRateIndexId;
    }

    public void setRefRateIndexId(Integer refRateIndexId) {
        this.refRateIndexId = refRateIndexId;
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

        if (!(obj instanceof RefRateIndex that)) {
            return false;
        }

        return refRateIndexId != null
                && refRateIndexId.equals(that.getRefRateIndexId()); // getter: that puo' essere un proxy
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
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
     * @return the daycount
     */
    public DaycountBasis getDaycount() {
        return daycount;
    }

    /**
     * @param daycount the daycount to set
     */
    public void setDaycount(DaycountBasis daycount) {
        this.daycount = daycount;
    }

    /**
     * @return the tenor
     */
    public Tenor getTenor() {
        return tenor;
    }

    /**
     * @param tenor the tenor to set
     */
    public void setTenor(Tenor tenor) {
        this.tenor = tenor;
    }

    /**
     * @return the marketQuoteDefinition
     */
    public MarketQuoteDefinition getMarketQuoteDefinition() {
        return marketQuoteDefinition;
    }

    /**
     * @param marketQuoteDefinition the marketQuoteDefinition to set
     */
    public void setMarketQuoteDefinition(MarketQuoteDefinition marketQuoteDefinition) {
        this.marketQuoteDefinition = marketQuoteDefinition;
    }

    @Override
    public String toString() {
        return code;
    }
}
