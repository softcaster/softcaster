package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;
import java.util.function.Function;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.engine.enums.LegType;

/**
 * Swap per il client: termini delle due gambe (flussi e valutazione sono in
 * IrsCashFlowDto e IrsPricingResponse).
 */
public record IrsDto(
        Integer masterDataId,
        String code,
        String description,
        String assetClass,
        String currency,
        double notional,
        String amortization,
        String amortizationLeg,
        int preAmortizationPeriods,
        LocalDate startDate,
        LocalDate maturityDate,
        int spotLag,
        Leg leg1,
        Leg leg2) {

    /**
     * @param rate            punti percentuali; per il variabile l'ultimo fissato, 0 se nessuno
     * @param projectionCurve codice della curva del contratto, null = quella di default
     */
    public record Leg(String rateType, double rate, String frequency, String daycount, String rollConvention,
            Double spread, String indexCode, Integer indexMonths, Integer fixingLagDays, String projectionCurve, int flows) {
    }

    /**
     * Da chiamare in transazione (valuta, indici e flussi LAZY).
     *
     * @param curveCode codice di una curva dal suo id
     */
    public static IrsDto of(IrsMasterData irs, Function<Integer, String> curveCode) {
        return new IrsDto(irs.getIdMasterData(), irs.getCode(), irs.getDescription(), irs.getAssetClass().getCode(),
                irs.getCurrency().getIsoCode(), irs.getNotional(), irs.getAmortizationSchedule().getCode(),
                irs.getAmortizationLeg() == null ? null : irs.getAmortizationLeg().getCode(), irs.getPreAmortizationPeriods(),
                irs.getIssueDate().toLocalDate(),
                irs.getMaturityDate().toLocalDate(), irs.getBusinessDays(), leg(irs, LegType.LEG_1, curveCode),
                leg(irs, LegType.LEG_2, curveCode));
    }

    private static Leg leg(IrsMasterData irs, LegType leg, Function<Integer, String> curveCode) {
        FloatingRateTerms terms = irs.floatingTerms(leg);
        return new Leg(irs.typeOfInterest(leg).getCode(), irs.interestRate(leg), irs.frequency(leg).getCode(),
                irs.daycount(leg).getCode(), irs.rollConvention(leg).getCode(), terms.getSpread(),
                terms.getProjectionIndex() == null ? null : terms.getProjectionIndex().getCode(),
                terms.getProjectionIndex() == null ? null : terms.indexMonths(), terms.getFixingLagDays(),
                terms.getProjectionCurveId() == null ? null : curveCode.apply(terms.getProjectionCurveId()), irs.cashFlows(leg).size());
    }
}
