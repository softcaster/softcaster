package org.softcaster.core.data;

import jakarta.persistence.AssociationOverride;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.NamedAttributeNode;
import jakarta.persistence.NamedEntityGraph;
import jakarta.persistence.NamedSubgraph;
import jakarta.persistence.Table;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.softcaster.core.data.converters.DaycountConverter;
import org.softcaster.core.data.converters.FrequencyConverter;
import org.softcaster.core.data.converters.LegTypeConverter;
import org.softcaster.core.data.converters.RollConventionConverter;
import org.softcaster.core.data.converters.TypeOfInterestConverter;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;
import org.softcaster.engine.enums.LegType;
import org.softcaster.engine.enums.RollConvention;
import org.softcaster.engine.enums.TypeOfInterest;

/**
 * Interest rate swap OTC (asset class IRS): ogni contratto e' un'anagrafica.
 * Fisso/variabile o variabile/variabile (basis), nella stessa valuta.
 *
 * Gamba 1: i campi del livello cash flow (tipo di tasso, tasso, frequenza,
 * daycount, convenzione) e floatingTerms. Gamba 2: gli stessi campi con
 * suffisso Leg2. I metodi con LegType leggono l'una o l'altra. I flussi delle
 * due gambe stanno nella stessa lista cashFlows, distinti da legType.
 *
 * Il tasso di una gamba e' in punti percentuali; per una gamba variabile e' il
 * tasso dell'ultimo periodo fissato (indice + spread). In master_data:
 * issue_date = decorrenza, maturity_date = scadenza.
 *
 * Nozionale: notional e' quello iniziale. Con un piano di ammortamento
 * (amortizationSchedule francese o italiano, come nei mutui) scende a ogni
 * periodo di amortizationLeg, e ogni flusso ha il suo; il nozionale non si
 * scambia mai.
 */
@Entity
@Table(name = "irs_master_data")
@SuppressWarnings("PersistenceUnitPresent")
@NamedEntityGraph(
        name = "IrsMasterData.fullGraph",
        attributeNodes = {
            @NamedAttributeNode(value = "currency", subgraph = "currencyGraph"),
            @NamedAttributeNode("assetClass"),
            @NamedAttributeNode("cashFlows"),
            @NamedAttributeNode(value = "floatingTerms", subgraph = "floatingTerms"),
            @NamedAttributeNode(value = "floatingTermsLeg2", subgraph = "floatingTerms")
        },
        subgraphs = {
            @NamedSubgraph(name = "currencyGraph", attributeNodes = @NamedAttributeNode("calendar")),
            @NamedSubgraph(name = "floatingTerms", attributeNodes = @NamedAttributeNode("projectionIndex"))
        }
)
public class IrsMasterData extends CashFlowMasterData {

    public static final String ASSET_CLASS = "IRS";

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "notional", nullable = false)
    private Double notional;

    // gamba su cui si calcola il piano del nozionale; null = nozionale costante
    @Convert(converter = LegTypeConverter.class)
    @Column(name = "amortization_leg")
    private LegType amortizationLeg;

    // periodi iniziali a nozionale costante, prima dell'ammortamento
    @Column(name = "pre_amortization_periods", nullable = false)
    private Integer preAmortizationPeriods = 0;

    @Embedded
    private FloatingRateTerms floatingTerms = new FloatingRateTerms();

    @Convert(converter = TypeOfInterestConverter.class)
    @Column(name = "type_of_interest_leg2", nullable = false)
    private TypeOfInterest typeOfInterestLeg2;

    @JdbcTypeCode(Types.NUMERIC)
    @Column(name = "interest_rate_leg2", nullable = false)
    private Double interestRateLeg2;

    @Convert(converter = FrequencyConverter.class)
    @Column(name = "frequency_leg2", nullable = false)
    private Frequency frequencyLeg2;

    @Convert(converter = DaycountConverter.class)
    @Column(name = "daycount_leg2", nullable = false)
    private DaycountBasis daycountLeg2;

    @Convert(converter = RollConventionConverter.class)
    @Column(name = "roll_convention_leg2", nullable = false)
    private RollConvention rollConventionLeg2;

    @Embedded
    @AttributeOverride(name = "spread", column = @Column(name = "spread_leg2"))
    @AttributeOverride(name = "floor", column = @Column(name = "floor_leg2"))
    @AttributeOverride(name = "cap", column = @Column(name = "cap_leg2"))
    @AttributeOverride(name = "projectionCurveId", column = @Column(name = "projection_curve_leg2"))
    @AttributeOverride(name = "couponPm", column = @Column(name = "coupon_pm_leg2"))
    @AttributeOverride(name = "fixingLagDays", column = @Column(name = "fixing_lag_days_leg2"))
    @AttributeOverride(name = "fixingDayType", column = @Column(name = "fixing_day_type_leg2"))
    @AssociationOverride(name = "projectionIndex", joinColumns = @JoinColumn(name = "projection_index_leg2"))
    private FloatingRateTerms floatingTermsLeg2 = new FloatingRateTerms();

    /**
     * Codice del contratto: asset class e id (IRS-123).
     */
    public String contractCode() {
        Objects.requireNonNull(getIdMasterData(), "Swap not saved yet");
        return getAssetClass().getCode() + "-" + getIdMasterData();
    }

    // ------------------------------------------------------------------------
    // -- Termini per gamba
    // ------------------------------------------------------------------------

    public TypeOfInterest typeOfInterest(LegType leg) {
        return leg == LegType.LEG_1 ? getTypeOfInterest() : typeOfInterestLeg2;
    }

    public boolean isFloating(LegType leg) {
        return typeOfInterest(leg) == TypeOfInterest.FLOATING;
    }

    public Double interestRate(LegType leg) {
        return leg == LegType.LEG_1 ? getInterestRate() : interestRateLeg2;
    }

    public Frequency frequency(LegType leg) {
        return leg == LegType.LEG_1 ? getFrequency() : frequencyLeg2;
    }

    public DaycountBasis daycount(LegType leg) {
        return leg == LegType.LEG_1 ? getDaycount() : daycountLeg2;
    }

    public RollConvention rollConvention(LegType leg) {
        return leg == LegType.LEG_1 ? getRollConvention() : rollConventionLeg2;
    }

    public FloatingRateTerms floatingTerms(LegType leg) {
        return leg == LegType.LEG_1 ? getFloatingTerms() : getFloatingTermsLeg2();
    }

    /**
     * Nozionale su cui matura l'interesse di un flusso.
     */
    public double notional(CashFlowItem item) {
        return item.getNotional() != null ? item.getNotional() : notional;
    }

    public boolean isAmortizing() {
        return amortizationLeg != null;
    }

    /**
     * Gamba variabile il cui piano francese si ricalcola a ogni fixing, come in
     * un mutuo; null = piano noto dall'inizio.
     */
    public LegType replannedLeg() {
        return isAmortizing() && getAmortizationSchedule() == AmortizationSchedule.SAS && isFloating(amortizationLeg)
                ? amortizationLeg : null;
    }

    /**
     * Flussi di una gamba, in ordine di scadenza.
     */
    public List<CashFlowItem> cashFlows(LegType leg) {
        return getCashFlows().stream()
                .filter(item -> item.getLegType() == leg)
                .sorted((a, b) -> a.getEnddate().compareTo(b.getEnddate()))
                .toList();
    }

    /**
     * Flussi delle due gambe con data di pagamento in (from, to].
     */
    public List<CashFlowItem> paymentsIn(LocalDate from, LocalDate to) {
        return getCashFlows().stream()
                .filter(item -> item.getPaymentDate().toLocalDate().isAfter(from) && !item.getPaymentDate().toLocalDate().isAfter(to))
                .sorted((a, b) -> a.getPaymentDate().compareTo(b.getPaymentDate()))
                .toList();
    }

    /**
     * Importo di un flusso per chi compra: incassa la gamba 2, paga la gamba 1.
     */
    public double buyerAmount(CashFlowItem item) {
        return item.getLegType() == LegType.LEG_1 ? -item.getInterest() : item.getInterest();
    }

    /**
     * Ultimo pagamento: con la scadenza in un giorno festivo e' dopo maturityDate.
     */
    public LocalDate lastPaymentDate() {
        return getCashFlows().stream().map(item -> item.getPaymentDate().toLocalDate()).max(LocalDate::compareTo)
                .orElseGet(() -> getMaturityDate().toLocalDate());
    }

    // ------------------------------------------------------------------------
    // -- Getter e setter
    // ------------------------------------------------------------------------

    public Double getNotional() {
        return notional;
    }

    public void setNotional(Double notional) {
        this.notional = notional;
    }

    public LegType getAmortizationLeg() {
        return amortizationLeg;
    }

    public void setAmortizationLeg(LegType amortizationLeg) {
        this.amortizationLeg = amortizationLeg;
    }

    public Integer getPreAmortizationPeriods() {
        return preAmortizationPeriods;
    }

    public void setPreAmortizationPeriods(Integer preAmortizationPeriods) {
        this.preAmortizationPeriods = preAmortizationPeriods;
    }

    public FloatingRateTerms getFloatingTerms() {
        // Hibernate lascia null un embeddable con tutte le colonne vuote (gamba fissa)
        if (floatingTerms == null) {
            floatingTerms = new FloatingRateTerms();
        }
        return floatingTerms;
    }

    public void setFloatingTerms(FloatingRateTerms floatingTerms) {
        this.floatingTerms = floatingTerms;
    }

    public TypeOfInterest getTypeOfInterestLeg2() {
        return typeOfInterestLeg2;
    }

    public void setTypeOfInterestLeg2(TypeOfInterest typeOfInterestLeg2) {
        this.typeOfInterestLeg2 = typeOfInterestLeg2;
    }

    public Double getInterestRateLeg2() {
        return interestRateLeg2;
    }

    public void setInterestRateLeg2(Double interestRateLeg2) {
        this.interestRateLeg2 = interestRateLeg2;
    }

    public Frequency getFrequencyLeg2() {
        return frequencyLeg2;
    }

    public void setFrequencyLeg2(Frequency frequencyLeg2) {
        this.frequencyLeg2 = frequencyLeg2;
    }

    public DaycountBasis getDaycountLeg2() {
        return daycountLeg2;
    }

    public void setDaycountLeg2(DaycountBasis daycountLeg2) {
        this.daycountLeg2 = daycountLeg2;
    }

    public RollConvention getRollConventionLeg2() {
        return rollConventionLeg2;
    }

    public void setRollConventionLeg2(RollConvention rollConventionLeg2) {
        this.rollConventionLeg2 = rollConventionLeg2;
    }

    public FloatingRateTerms getFloatingTermsLeg2() {
        if (floatingTermsLeg2 == null) {
            floatingTermsLeg2 = new FloatingRateTerms();
        }
        return floatingTermsLeg2;
    }

    public void setFloatingTermsLeg2(FloatingRateTerms floatingTermsLeg2) {
        this.floatingTermsLeg2 = floatingTermsLeg2;
    }

    @Override
    public String toString() {
        return getCode();
    }
}
