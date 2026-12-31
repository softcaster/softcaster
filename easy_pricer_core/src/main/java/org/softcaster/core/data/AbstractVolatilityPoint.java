package org.softcaster.core.data;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.io.Serializable;
import java.sql.Types;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * Volatilita' implicita rilevata per una scadenza e uno strike (strike null =
 * at the money). Colonne comuni alla superficie corrente (VolatilityPoint,
 * senza data: la data e' in testata, volatility_surface.reference_date) e
 * allo storico (VolatilityPointHist, con la data).
 */
@MappedSuperclass
public abstract class AbstractVolatilityPoint implements Serializable {

    @Column(name = "volatility_surface", nullable = false)
    private Integer volatilitySurface;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "strike")
    private Double strike;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "volatility", nullable = false)
    private Double volatility;

    @Column(name = "source", nullable = false)
    private String source = "";

    protected AbstractVolatilityPoint() {
    }

    protected AbstractVolatilityPoint(Integer volatilitySurface, LocalDate expiryDate,
            Double strike, Double volatility, String source) {
        this.volatilitySurface = volatilitySurface;
        this.expiryDate = expiryDate;
        this.strike = strike;
        this.volatility = volatility;
        this.source = source == null ? "" : source;
    }

    /**
     * Stessi valori di un altro punto (corrente o storico), data esclusa.
     */
    protected AbstractVolatilityPoint(AbstractVolatilityPoint p) {
        this(p.volatilitySurface, p.expiryDate, p.strike, p.volatility, p.source);
    }

    /**
     * Data di rilevazione del punto.
     */
    public abstract LocalDate getReferenceDate();

    public Integer getVolatilitySurface() {
        return volatilitySurface;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public Double getStrike() {
        return strike;
    }

    public Double getVolatility() {
        return volatility;
    }

    public String getSource() {
        return source;
    }
}
