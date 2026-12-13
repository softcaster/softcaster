package mds.core.test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.batches.IndexVolatilityImportHelper;
import org.softcaster.easy_pricer_mds_core.batches.VolatilityImportHelper;
import org.softcaster.easy_pricer_mds_core.calc.BondForwardCalculator;
import org.softcaster.easy_pricer_mds_core.dto.PricingRequest;
import org.softcaster.easy_pricer_mds_core.dto.PricingResponse;
import org.softcaster.engine.enums.OptionType;
import org.softcaster.market_data.services.Eurext.EurexApiClient;
import org.softcaster.market_data.services.Eurext.OptionSeries;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Superficie FBTP-VOL dalla catena Eurex OBTP (come Volatility Update) e
 * pricing del FBTP marzo senza volatilita' nella richiesta. Da lanciare su
 * una copia del database (--spring.datasource.url=...).
 */
@SpringBootApplication
@ComponentScan(basePackages = {
    "org.softcaster.core.data",
    "org.softcaster.engine",
    "org.softcaster.market_data",
    "org.softcaster.easy_pricer_mds_core"
})
@EntityScan("org.softcaster.core.data")
@EnableJpaRepositories("org.softcaster.core.data")
public class TestBondFutureEurexVolatility implements CommandLineRunner {

    @Autowired
    private IndexVolatilityImportHelper indexVolatilityImportHelper;
    @Autowired
    private BondForwardCalculator bondForwardCalculator;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    public static void main(String[] args) {
        SpringApplication.run(TestBondFutureEurexVolatility.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        LocalDate today = LocalDate.now();
        List<OptionSeries> series = EurexApiClient.findSeriesBetween("OBTP", today, today.plusYears(2));
        List<IndexVolatilityImportHelper.OptionSettlement> settlements = new ArrayList<>();
        for (OptionSeries s : series) {
            if (s.versionNr() != 0 || s.settlementPrice() == null || s.settlementDate() == null || s.settlementDate().isBlank()) {
                continue;
            }
            settlements.add(new IndexVolatilityImportHelper.OptionSettlement(LocalDate.parse(s.settlementDate()),
                    LocalDate.parse(s.expirationDate()), s.strike(),
                    "C".equals(s.callPut()) ? OptionType.CALL : OptionType.PUT, s.settlementPrice()));
        }
        System.out.println("SERIES " + series.size() + ", with settlement " + settlements.size());
        VolatilityImportHelper.ImportResult r = indexVolatilityImportHelper.importSettlements("FBTP-VOL", settlements,
                0.02, 0.9, 1.1);
        System.out.println("IMPORT " + r.describe());

        marketDataService.reloadCurves(List.of("ESTR_OIS"));
        PricingRequest request = new PricingRequest();
        request.isin = "DE000F3VQC78";
        request.referenceDate = marketDataService.getOfficialDate();
        request.domesticRCurve = "ESTR_OIS";
        PricingResponse p = bondForwardCalculator.bondFwdValuation(request);
        System.out.println("PRICING theoretical " + p.theoreticalPrice + " quoted " + p.quotedFuturePrice
                + " vol bp " + p.yieldVolatilityBp + " price vol " + p.volatility + " delivery option " + p.deliveryOptionValue + " source " + p.volatilitySource);
    }
}
