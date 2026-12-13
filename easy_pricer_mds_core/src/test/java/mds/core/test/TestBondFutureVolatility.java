package mds.core.test;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.batches.BondFutureVolatilityImportHelper;
import org.softcaster.easy_pricer_mds_core.batches.VolatilityImportHelper;
import org.softcaster.easy_pricer_mds_core.calc.BondForwardCalculator;
import org.softcaster.easy_pricer_mds_core.dto.PricingRequest;
import org.softcaster.easy_pricer_mds_core.dto.PricingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Superficie FV-VOL (sottostante ZFH7) dai file QuikVol nella cartella del
 * primo argomento e valutazione di ZFH7 senza volatilita' nella request:
 * l'opzione di consegna usa la superficie. Da lanciare su una copia del
 * database (--spring.datasource.url=...).
 */
@SpringBootApplication
@ComponentScan(basePackages = {
    "org.softcaster.core.data",
    "org.softcaster.engine",
    "org.softcaster.easy_pricer_mds_core"
})
@EntityScan("org.softcaster.core.data")
@EnableJpaRepositories("org.softcaster.core.data")
public class TestBondFutureVolatility implements CommandLineRunner {

    @Autowired
    private BondFutureVolatilityImportHelper helper;
    @Autowired
    private BondForwardCalculator bondForwardCalculator;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    public static void main(String[] args) {
        SpringApplication.run(TestBondFutureVolatility.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        Path directory = Path.of(args.length > 0 && !args[0].startsWith("--") ? args[0]
                : "C:\\tools\\projects\\DEVELOP\\softcaster\\easy_pricer_mds\\csv");
        LocalDate official = marketDataService.getOfficialDate();
        List<Path> files = BondFutureVolatilityImportHelper.surfaceFiles(directory, "FV-VOL");
        System.out.println("FILES " + files);
        VolatilityImportHelper.ImportResult r = helper.importFiles("FV-VOL", files, official);
        System.out.println("IMPORT " + r.describe());

        marketDataService.reloadCurves(List.of("SOFR_OIS"));
        PricingRequest request = new PricingRequest();
        request.isin = "ZFH7";
        request.referenceDate = official;
        request.domesticRCurve = "SOFR_OIS";
        PricingResponse response = bondForwardCalculator.bondFwdValuation(request);
        System.out.printf("PRICING theoretical %.5f futureDv01 %.5f vol %.1f bp source %s option %.5f adjusted %.5f%n",
                response.theoreticalPrice, response.futureDv01, response.yieldVolatilityBp, response.volatilitySource,
                response.deliveryOptionValue, response.optionAdjustedPrice);
    }
}
