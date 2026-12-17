package mds.core.test;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.batches.VolatilityImportHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Superficie EURUSD-VOL dalle griglie QuikStrike Settlements delle opzioni EUU
 * (EURUSD-VOL_EUUH7_aaaammgg.txt) nella cartella del primo argomento. Da
 * lanciare su una copia del database (--spring.datasource.url=...).
 */
@SpringBootApplication
@ComponentScan(basePackages = {
    "org.softcaster.core.data",
    "org.softcaster.engine",
    "org.softcaster.easy_pricer_mds_core"
})
@EntityScan("org.softcaster.core.data")
@EnableJpaRepositories("org.softcaster.core.data")
public class TestFxSettlementVolatility implements CommandLineRunner {

    @Autowired
    private VolatilityImportHelper helper;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    public static void main(String[] args) {
        SpringApplication.run(TestFxSettlementVolatility.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        Path directory = Path.of(args.length > 0 && !args[0].startsWith("--") ? args[0]
                : "C:\\tools\\projects\\DEVELOP\\softcaster\\easy_pricer_mds\\csv");
        LocalDate official = marketDataService.getOfficialDate();
        List<Path> files = VolatilityImportHelper.settlementGridFiles(directory, "EURUSD-VOL");
        System.out.println("FILES " + files);
        VolatilityImportHelper.ImportResult r = helper.importSettlementGrids("EURUSD-VOL", files, "6E", official);
        System.out.println("IMPORT " + r.describe().replace("\n", " | "));
    }
}
