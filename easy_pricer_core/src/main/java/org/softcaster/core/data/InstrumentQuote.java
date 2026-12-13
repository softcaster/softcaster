package org.softcaster.core.data;

import java.io.Serializable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.sql.Types;
import org.hibernate.annotations.JdbcTypeCode;

@Entity
@Table(name = "instrument_quote")
@SuppressWarnings("PersistenceUnitPresent")

public class InstrumentQuote implements Serializable {

    @Id
    @SequenceGenerator(name = "instrument_quote_seq", sequenceName = "instrument_quote_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.AUTO, generator = "instrument_quote_seq")
    @Column(name = "id_instrument_quote", columnDefinition = "INTEGER")
    private Integer idInstrumentQuote;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "master_data", nullable = true)
    private MasterData masterData;

    @Column(name = "code")
    private String code;

    @Column(name = "provider")
    private String provider;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "bid")
    private Double bid;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "ask")
    private Double ask;

    // giorno (e ora, se nota) a cui si riferisce il prezzo: settlement, ultimo contratto,
    // data ufficiale per i prezzi inseriti a mano; null = non noto
    @Column(name = "price_date")
    private java.time.LocalDate priceDate;

    @Column(name = "price_time")
    private java.time.LocalTime priceTime;

    public java.time.LocalDate getPriceDate() {
        return priceDate;
    }

    public void setPriceDate(java.time.LocalDate priceDate) {
        this.priceDate = priceDate;
    }

    public java.time.LocalTime getPriceTime() {
        return priceTime;
    }

    public void setPriceTime(java.time.LocalTime priceTime) {
        this.priceTime = priceTime;
    }

    /**
     * Quando: "as of 2026-12-10", con l'ora se nota ("as of 2026-12-11 17:03:52").
     */
    public String describePriceDate() {
        if (priceDate == null) {
            return "date unknown";
        }
        return "as of " + priceDate + (priceTime == null ? "" : " " + priceTime);
    }

    public Integer getIdInstrumentQuote() {
        return idInstrumentQuote;
    }

    public void setIdInstrumentQuote(Integer idInstrumentQuote) {
        this.idInstrumentQuote = idInstrumentQuote;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public Double getBid() {
        return bid;
    }

    public void setBid(Double bid) {
        this.bid = bid;
    }

    public Double getAsk() {
        return ask;
    }

    public void setAsk(Double ask) {
        this.ask = ask;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (getIdInstrumentQuote() == null || obj == null || getClass() != obj.getClass()) {
            return false;
        }
        InstrumentQuote that = (InstrumentQuote) obj;
        return getIdInstrumentQuote().equals(that.getIdInstrumentQuote());
    }

    @Override
    public int hashCode() {
        return getIdInstrumentQuote() == null ? 0 : idInstrumentQuote.hashCode();
    }

    /**
     * @return the masterData
     */
    public MasterData getMasterData() {
        return masterData;
    }

    /**
     * @param masterData the masterData to set
     */
    public void setMasterData(MasterData masterData) {
        this.masterData = masterData;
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
}
