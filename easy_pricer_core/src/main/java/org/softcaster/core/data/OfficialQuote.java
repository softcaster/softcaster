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
 * Prezzo ufficiale di una quotazione (official_instrument_quote): uno per quotazione e
 * data ufficiale. Lo usano la chiusura di giornata e, se c'e', i calcoli
 * intraday; instrument_quote e' il buffer con l'ultimo prezzo scaricato.
 */
@Entity
@Table(name = "official_instrument_quote")
@SuppressWarnings("PersistenceUnitPresent")
public class OfficialQuote implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @SequenceGenerator(name = "official_instrument_quote_seq", sequenceName = "official_instrument_quote_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "official_instrument_quote_seq")
    @Column(name = "id_official_instrument_quote")
    private Integer idOfficialQuote;

    // id di instrument_quote, senza relazione: serve solo come chiave con official_date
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

    // giorno per cui il prezzo e' ufficiale (data ufficiale del sistema al salvataggio)
    @Column(name = "official_date", nullable = false)
    private LocalDate officialDate;

    // giorno a cui il prezzo si riferisce davvero: diverso da officialDate solo se
    // confermato dall'utente, null = non noto
    @Column(name = "price_date")
    private LocalDate priceDate;

    @Column(name = "price_time")
    private LocalTime priceTime;

    @Column(name = "saved_at", nullable = false)
    private LocalDateTime savedAt;

    protected OfficialQuote() {
    }

    /**
     * Prezzo ufficiale del giorno dalla quotazione del buffer.
     */
    OfficialQuote(InstrumentQuote quote, LocalDate officialDate) {
        this.instrumentQuote = quote.getIdInstrumentQuote();
        this.masterData = quote.getMasterData();
        this.officialDate = officialDate;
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
        this.priceDate = quote.getPriceDate();
        this.priceTime = quote.getPriceTime();
        this.savedAt = LocalDateTime.now();
    }

    boolean samePrice(InstrumentQuote quote) {
        return bid.equals(quote.getBid()) && ask.equals(quote.getAsk())
                && java.util.Objects.equals(priceDate, quote.getPriceDate())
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

    public Integer getIdOfficialQuote() {
        return idOfficialQuote;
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

    public LocalDate getOfficialDate() {
        return officialDate;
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
