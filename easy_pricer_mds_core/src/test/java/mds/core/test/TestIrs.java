package mds.core.test;

import java.time.LocalDate;
import org.softcaster.core.data.AssetClassDAO;
import org.softcaster.core.data.CurrencyDAO;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.IrsMasterData;
import org.softcaster.core.data.IrsMasterDataDAO;
import org.softcaster.core.data.RefRateIndexDAO;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.IrsCalculator;
import org.softcaster.easy_pricer_mds_core.dto.IrsPricingResponse;
import org.softcaster.engine.enums.AccrualScheduleType;
import org.softcaster.engine.enums.AmortizationSchedule;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CouponProjectionMethod;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.FixingDayType;
import org.softcaster.engine.enums.Form;
import org.softcaster.engine.enums.Frequency;
import org.softcaster.engine.enums.LegType;
import org.softcaster.engine.enums.RollConvention;
import org.softcaster.engine.enums.TypeOfInterest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * IRS: salva uno swap fisso/variabile e un basis, li rilegge e li valuta con le
 * curve del database; la transazione viene annullata. Da lanciare su una copia
 * del database con ddl/irs_migration.sql:
 * -Dspring.datasource.url=jdbc:postgresql://localhost:5432/sofie_irs_test
 */
@SpringBootApplication
@ComponentScan(basePackages = {
    "org.softcaster.core.data",
    "org.softcaster.engine",
    "org.softcaster.easy_pricer_mds_core"
})
@EntityScan("org.softcaster.core.data")
@EnableJpaRepositories("org.softcaster.core.data")
public class TestIrs implements CommandLineRunner {

    @Autowired
    private IrsCalculator irsCalculator;
    @Autowired
    private IrsMasterDataDAO irsDAO;
    @Autowired
    private AssetClassDAO assetClassDAO;
    @Autowired
    private CurrencyDAO currencyDAO;
    @Autowired
    private RefRateIndexDAO refRateIndexDAO;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    public static void main(String[] args) {
        SpringApplication.run(TestIrs.class, args);
    }

    @Override
    public void run(String... args) {
        marketDataService.reloadCurves();
        LocalDate today = marketDataService.getOfficialDate();
        System.out.println("DATE " + today);
        transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            for (int years : new int[]{1, 5, 10, 30}) {
                IrsMasterData irs = fixedFloating(today, years, 2.5);
                double par = roundTrip("FIX/FLT " + years + "Y", irs).leg1.parRate;
                // al tasso di parita' il valore deve essere zero
                IrsPricingResponse atPar = roundTrip("  at par", fixedFloating(today, years, par));
                check(Math.abs(atPar.npv) < 0.01, "npv at par " + atPar.npv);
            }
            // decorrenza a due giorni lavorativi
            IrsMasterData spot = fixedFloating(new Calendar(currencyDAO.findByIsoCode("EUR")).getNextBusinessDate(today, 2), 5, 2.5);
            print(roundTrip("FIX/FLT 5Y spot start", spot));

            // basis 6M contro 3M: senza indice sulle gambe le curve vanno indicate
            IrsMasterData basis = basis(today, 5);
            basis.getCashFlows().addAll(irsCalculator.generateCashFlows(basis, new Calendar(basis.getCurrency())));
            basis = irsDAO.create(basis);
            try {
                irsCalculator.irsValuation(basis, null, null, null, null);
                check(false, "basis on one curve accepted");
            } catch (IllegalArgumentException e) {
                System.out.println("OK rejected: " + e.getMessage());
            }
            print(irsCalculator.irsValuation(basis, null, null, "FMIRS", "EURIBOR_3M"));
        });
        System.out.println("TEST IRS OK");
        System.exit(0);
    }

    private IrsPricingResponse roundTrip(String label, IrsMasterData irs) {
        irs.getCashFlows().addAll(irsCalculator.generateCashFlows(irs, new Calendar(irs.getCurrency())));
        IrsPricingResponse before = irsCalculator.irsValuation(irs, null, null, null, null);
        String code = irsDAO.create(irs).getCode();
        entityManager.flush();
        entityManager.clear();
        IrsMasterData saved = irsDAO.getByCode(code);
        check(saved.cashFlows(LegType.LEG_1).size() + saved.cashFlows(LegType.LEG_2).size() == saved.getCashFlows().size(), "legs");
        IrsPricingResponse after = irsCalculator.irsValuation(saved, null, null, null, null);
        check(Math.abs(before.npv - after.npv) < 0.01, "npv before " + before.npv + " after reload " + after.npv);
        System.out.printf("%s %s: npv %.2f par %.6f%% dv01 %.2f (discount %.2f, projection %.2f) flows %d+%d %s/%s%n", label, code,
                after.npv, after.leg1.parRate, after.dv01, after.discountDv01, after.leg2.projectionDv01,
                after.leg1.flows.size(), after.leg2.flows.size(), after.discountCurve, after.leg2.projectionCurve);
        return after;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("FAILED: " + message);
        }
    }

    private static void print(IrsPricingResponse r) {
        System.out.printf("%s npv %.2f, leg 1 par rate %s spread %s, leg 2 par spread %s%n", r.code, r.npv,
                r.leg1.parRate, r.leg1.parSpread, r.leg2.parSpread);
        for (IrsPricingResponse.Leg leg : new IrsPricingResponse.Leg[]{r.leg1, r.leg2}) {
            System.out.println("  " + leg.typeOfInterest + " " + leg.projectionCurve + " pv " + leg.presentValue);
            leg.flows.stream().limit(4).forEach(f -> System.out.println("    " + f));
        }
    }

    private IrsMasterData fixedFloating(LocalDate start, int years, double rate) {
        IrsMasterData irs = swap(start, years);
        irs.setTypeOfInterest(TypeOfInterest.FIXED);
        irs.setInterestRate(rate);
        irs.setFrequency(Frequency.ANNUAL);
        irs.setDaycount(DaycountBasis.EUR_30_360);
        irs.setAccrualDaycount(DaycountBasis.EUR_30_360);
        irs.setTypeOfInterestLeg2(TypeOfInterest.FLOATING);
        irs.setInterestRateLeg2(0.);
        irs.setFrequencyLeg2(Frequency.SEMI_ANNUAL);
        irs.setDaycountLeg2(DaycountBasis.ACT_360);
        fill(irs.getFloatingTermsLeg2(), 6, 0.);
        irs.getFloatingTermsLeg2().setProjectionIndex(refRateIndexDAO.findByCodeAndTenor("EURIBOR", org.softcaster.engine.enums.Tenor.M6));
        return irs;
    }

    private IrsMasterData basis(LocalDate start, int years) {
        IrsMasterData irs = swap(start, years);
        irs.setTypeOfInterest(TypeOfInterest.FLOATING);
        irs.setInterestRate(0.);
        irs.setFrequency(Frequency.SEMI_ANNUAL);
        irs.setDaycount(DaycountBasis.ACT_360);
        irs.setAccrualDaycount(DaycountBasis.ACT_360);
        fill(irs.getFloatingTerms(), 6, 0.);
        irs.setTypeOfInterestLeg2(TypeOfInterest.FLOATING);
        irs.setInterestRateLeg2(0.);
        irs.setFrequencyLeg2(Frequency.QUARTERLY);
        irs.setDaycountLeg2(DaycountBasis.ACT_360);
        fill(irs.getFloatingTermsLeg2(), 3, 0.0005);
        return irs;
    }

    private static void fill(FloatingRateTerms terms, int indexMonths, double spread) {
        terms.setSpread(spread);
        terms.setIndexMonths(indexMonths);
        terms.setFixingLagDays(2);
        terms.setFixingDayType(FixingDayType.BUSINESS_DAYS);
        terms.setCouponPm(CouponProjectionMethod.FORWARD_CURVE);
    }

    private IrsMasterData swap(LocalDate start, int years) {
        IrsMasterData irs = new IrsMasterData();
        irs.setAssetClass(assetClassDAO.findByCode(IrsMasterData.ASSET_CLASS));
        irs.setCurrency(currencyDAO.findByIsoCode("EUR"));
        irs.setDescription("Test IRS");
        irs.setNotional(10_000_000.);
        irs.setIssueDate(java.sql.Date.valueOf(start));
        irs.setMaturityDate(java.sql.Date.valueOf(start.plusYears(years)));
        irs.setRollConvention(RollConvention.FORWARD_MODIFIED);
        irs.setRollConventionLeg2(RollConvention.FORWARD_MODIFIED);
        irs.setBusinessDays(2);
        irs.setMultiplier(1.);
        // campi del livello cash flow senza significato per uno swap
        irs.setForm(Form.REGISTERED);
        irs.setAccrualScheduleType(AccrualScheduleType.NONE);
        irs.setAmortizationSchedule(AmortizationSchedule.IOL);
        irs.setCompounding(Compounding.SIMPLE);
        irs.setIssuePrice(100.);
        irs.setRedempionPrice(100.);
        return irs;
    }
}
