package org.softcaster.core.data;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.softcaster.core.data.converters.CompoundingConverter;
import org.softcaster.core.data.converters.CurveNodeTypeConverter;
import org.softcaster.core.data.converters.DaycountConverter;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;

/**
 * Tasso ufficiale di una curva (official_yield_curve_item). La curva si salva
 * intera, una volta per data ufficiale; yield_curve_item e' il buffer con gli
 * ultimi tassi scaricati.
 */
@Entity
@Table(name = "official_yield_curve_item")
@SuppressWarnings("PersistenceUnitPresent")
public class OfficialYieldCurveItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @SequenceGenerator(name = "official_yield_curve_item_seq", sequenceName = "official_yield_curve_item_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "official_yield_curve_item_seq")
    @Column(name = "id_official_yield_curve_item")
    private Integer idOfficialYieldCurveItem;

    @Column(name = "yield_curve", nullable = false)
    private Integer yieldCurve;

    // giorno per cui il tasso e' ufficiale (data ufficiale del sistema al salvataggio)
    @Column(name = "official_date", nullable = false)
    private LocalDate officialDate;

    // giorno a cui il tasso si riferisce davvero: diverso da officialDate solo se
    // confermato dall'utente, null = non noto
    @Column(name = "price_date")
    private LocalDate priceDate;

    @Column(name = "ric", nullable = false)
    private String ric;

    @Column(name = "offset_type", nullable = false)
    private Short offsetType;

    @Column(name = "offset_value", nullable = false)
    private Short offsetValue;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "bid", nullable = false)
    private Double bid;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "ask", nullable = false)
    private Double ask;

    @Convert(converter = CompoundingConverter.class)
    @Column(name = "compounding", nullable = false)
    private Compounding compounding;

    @Convert(converter = DaycountConverter.class)
    @Column(name = "daycount", nullable = false)
    private DaycountBasis daycount;

    @Convert(converter = CurveNodeTypeConverter.class)
    @Column(name = "node_type", nullable = false)
    private CurveNodeType nodeType;

    @Column(name = "saved_at", nullable = false)
    private LocalDateTime savedAt;

    protected OfficialYieldCurveItem() {
    }

    OfficialYieldCurveItem(Integer yieldCurveId, YieldCurveItem item, LocalDate officialDate, LocalDateTime savedAt) {
        this.yieldCurve = yieldCurveId;
        this.officialDate = officialDate;
        this.priceDate = item.getPriceDate();
        this.ric = item.getRic();
        this.offsetType = item.getOffsetType();
        this.offsetValue = item.getOffsetValue();
        this.bid = item.getBid();
        this.ask = item.getAsk();
        this.compounding = item.getCompounding();
        this.daycount = item.getDaycount();
        this.nodeType = item.getNodeType();
        this.savedAt = savedAt;
    }

    boolean sameRate(YieldCurveItem item) {
        return item != null && Objects.equals(bid, item.getBid()) && Objects.equals(ask, item.getAsk())
                && Objects.equals(priceDate, item.getPriceDate())
                && Objects.equals(offsetType, item.getOffsetType()) && Objects.equals(offsetValue, item.getOffsetValue())
                && compounding == item.getCompounding() && daycount == item.getDaycount() && nodeType == item.getNodeType();
    }

    /**
     * Nodo non salvato con il tasso ufficiale, per chi costruisce le curve.
     */
    public YieldCurveItem toItem() {
        YieldCurveItem item = new YieldCurveItem();
        item.setYieldCurve(yieldCurve);
        item.setRic(ric);
        item.setOffsetType(offsetType);
        item.setOffsetValue(offsetValue);
        item.setBid(bid);
        item.setAsk(ask);
        item.setCompounding(compounding);
        item.setDaycount(daycount);
        item.setNodeType(nodeType);
        item.setPriceDate(priceDate);
        return item;
    }

    public Integer getIdOfficialYieldCurveItem() {
        return idOfficialYieldCurveItem;
    }

    public Integer getYieldCurve() {
        return yieldCurve;
    }

    public LocalDate getOfficialDate() {
        return officialDate;
    }

    public LocalDate getPriceDate() {
        return priceDate;
    }

    public String getRic() {
        return ric;
    }

    public Double getBid() {
        return bid;
    }

    public LocalDateTime getSavedAt() {
        return savedAt;
    }
}