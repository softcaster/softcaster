package org.softcaster.core.data;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.sql.Types;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * Contratto coperto da un gruppo di copertura: id del mutuo (loan_master_data)
 * e quota coperta in punti percentuali (100 = tutto).
 */
@Embeddable
public class HedgeGroupItem implements Serializable {

    @Column(name = "master_data", nullable = false)
    private Integer masterData;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "hedged_share", nullable = false)
    private Double hedgedShare;

    public HedgeGroupItem() {
    }

    public HedgeGroupItem(Integer masterData, double hedgedShare) {
        this.masterData = masterData;
        this.hedgedShare = hedgedShare;
    }

    public Integer getMasterData() {
        return masterData;
    }

    public Double getHedgedShare() {
        return hedgedShare;
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof HedgeGroupItem that && Objects.equals(masterData, that.masterData)
                && Objects.equals(hedgedShare, that.hedgedShare);
    }

    @Override
    public int hashCode() {
        return Objects.hash(masterData, hedgedShare);
    }
}