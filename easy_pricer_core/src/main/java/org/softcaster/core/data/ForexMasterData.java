package org.softcaster.core.data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.NamedAttributeNode;
import jakarta.persistence.NamedEntityGraph;
import jakarta.persistence.NamedEntityGraphs;
import jakarta.persistence.NamedSubgraph;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "forex_master_data")
@SuppressWarnings("PersistenceUnitPresent")
@NamedEntityGraph(
        name = "ForexMasterData.currenciesGraph",
        attributeNodes = {
            @NamedAttributeNode(value = "bcy", subgraph = "currency"),
            @NamedAttributeNode(value = "ccy", subgraph = "currency")
        },
        subgraphs = {
            @NamedSubgraph(name = "currency", attributeNodes = {
        @NamedAttributeNode(value = "calendar", subgraph = "calendar")
    }),
            @NamedSubgraph(name = "calendar", attributeNodes = {
        @NamedAttributeNode("holidays")
    })
        }
)
public class ForexMasterData extends MasterData {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bcy", nullable = true)
    private Currency bcy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ccy", nullable = true)
    private Currency ccy;

    @Column(name = "bcy_irc")
    private String bcyIrc;

    @Column(name = "ccy_irc")
    private String ccyIrc;

    /**
     * Coppia quotata come inversa: il provider da' la coppia diretta
     * (getDirectCode(), es. USDJPY per JPYUSD) e la quotazione e' il
     * reciproco. Per i provider che non hanno la coppia inversa (Cnbc).
     */
    @Column(name = "quote_inverse", nullable = false)
    private boolean quoteInverse;

    public boolean isQuoteInverse() {
        return quoteInverse;
    }

    public void setQuoteInverse(boolean quoteInverse) {
        this.quoteInverse = quoteInverse;
    }

    /**
     * Codice della coppia diretta (valuta quotata + valuta base, es. USDJPY
     * per JPYUSD), da chiedere al provider se la coppia e' quotata come
     * inversa.
     *
     * @return null se mancano le valute
     */
    public String getDirectCode() {
        return bcy == null || ccy == null ? null : ccy.getIsoCode() + bcy.getIsoCode();
    }

    /**
     * @return the bcy
     */
    public Currency getBcy() {
        return bcy;
    }

    /**
     * @param bcy the bcy to set
     */
    public void setBcy(Currency bcy) {
        this.bcy = bcy;
    }

    /**
     * @return the ccy
     */
    public Currency getCcy() {
        return ccy;
    }

    /**
     * @param ccy the ccy to set
     */
    public void setCcy(Currency ccy) {
        this.ccy = ccy;
    }

    /**
     * @return the bcyIrc
     */
    public String getBcyIrc() {
        return bcyIrc;
    }

    /**
     * @param bcyIrc the bcyIrc to set
     */
    public void setBcyIrc(String bcyIrc) {
        this.bcyIrc = bcyIrc;
    }

    /**
     * @return the ccyIrc
     */
    public String getCcyIrc() {
        return ccyIrc;
    }

    /**
     * @param ccyIrc the ccyIrc to set
     */
    public void setCcyIrc(String ccyIrc) {
        this.ccyIrc = ccyIrc;
    }

    @Override
    public String toString() {
        return getCode();
    }

    @Override
    public List<Currency> getCurrencyList() {
        List<Currency> currencies = null;
        if (bcy != null && ccy != null) {
            currencies = new ArrayList<>();
            currencies.add(bcy);
            currencies.add(ccy);
        }

        return currencies;
    }

    @Override
    public Currency getSettlementCcy() {
        return ccy;
    }

    @Override
    public Currency getMasterDataCcy() {
        return bcy;
    }
}
