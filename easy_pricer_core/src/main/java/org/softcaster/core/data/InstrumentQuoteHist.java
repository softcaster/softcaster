package org.softcaster.core.data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * Prezzo ufficiale di fine giornata di una quotazione (instrument_quote_hist):
 * uno per quotazione e giorno. Lo usano la chiusura di giornata e il suo MtM;
 * instrument_quote resta l'ultimo prezzo scaricato, anche intraday.
 */
@Entity
@Table(name = "instrument_quote_hist")
@SuppressWarnings("PersistenceUnitPresent")
public class InstrumentQuoteHist implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @SequenceGenerator(name = "instrument_quote_hist_seq", sequenceName = "instrument_quote_hist_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "instrument_quote_hist_seq")
    @Column(name = "id_instrument_quote_hist")
    private Integer idInstrumentQuoteHist;

    // id di instrument_quote, senza relazione: serve solo come chiave con price_date
    @Column(name = "instrument_quote", nullable = false)
    private Integer instrumentQuote;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "master_data", nullable = false)
    private MasterData masterData;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "provider")
    private String provider;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "bid", nullable = false)
    private Double bid;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "ask", nullable = false)
    private Double ask;

    @Column(name = "price_date", nullable = false)
    private LocalDate priceDate;

    @Column(name = "price_time")
    private LocalTime priceTime;

    @Column(name = "saved_at", nullable = false)
    private LocalDateTime savedAt;

    protected InstrumentQuoteHist() {
    }

    /**
     * Prezzo ufficiale del giorno a cui si riferisce la quotazione.
     */
    InstrumentQuoteHist(InstrumentQuote quote) {
        this.instrumentQuote = quote.getIdInstrumentQuote();
        this.masterData = quote.getMasterData();
        this.priceDate = quote.getPriceDate();
        update(quote);
    }

    /**
     * Prezzo corretto dello stesso giorno.
     */
    final void update(InstrumentQuote quote) {
        this.code = quote.getCode();
        this.provider = quote.getProvider();
        this.bid = quote.getBid();
        this.ask = quote.getAsk();
        this.priceTime = quote.getPriceTime();
        this.savedAt = LocalDateTime.now();
    }

    boolean samePrice(InstrumentQuote quote) {
        return bid.equals(quote.getBid()) && ask.equals(quote.getAsk())
                && java.util.Objects.equals(priceTime, quote.getPriceTime())
                && java.util.Objects.equals(provider, quote.getProvider());
    }

    /**
     * Quotazione non salvata con il prezzo ufficiale, per i calcoli che leggono
     * un InstrumentQuote.
     */
    public InstrumentQuote toQuote() {
        InstrumentQuote quote = new InstrumentQuote();
        quote.setIdInstrumentQuote(instrumentQuote);
        quote.setCode(code);
        quote.setProvider(provider);
        quote.setBid(bid);
        quote.setAsk(ask);
        quote.setPriceDate(priceDate);
        quote.setPriceTime(priceTime);
        return quote;
    }

    public Integer getIdInstrumentQuoteHist() {
        return idInstrumentQuoteHist;
    }

    public Integer getInstrumentQuote() {
        return instrumentQuote;
    }

    public MasterData getMasterData() {
        return masterData;
    }

    public String getCode() {
        return code;
    }

    public String getProvider() {
        return provider;
    }

    public Double getBid() {
        return bid;
    }

    public Double getAsk() {
        return ask;
    }

    public LocalDate getPriceDate() {
        return priceDate;
    }

    public LocalTime getPriceTime() {
        return priceTime;
    }

    public LocalDateTime getSavedAt() {
        return savedAt;
    }
}
