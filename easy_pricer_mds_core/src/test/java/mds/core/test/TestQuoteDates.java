package mds.core.test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.BondForwardCalculator;
import org.softcaster.easy_pricer_mds_core.dto.PricingRequest;
import org.softcaster.easy_pricer_mds_core.dto.PricingResponse;
import org.softcaster.market_data.core.MarketDataProviderService;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.TokenItem;
import org.softcaster.market_data.core.enums.Market;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Prezzi del FBTP marzo e del suo paniere dai provider (Eurex, Borsa
 * Italiana) con la data del prezzo, salvati come fa easy_pricer_mds, e
 * valutazione del future alla data ufficiale: avvisi sui prezzi di un altro
 * giorno. Da lanciare su una copia del database (--spring.datasource.url=...).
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
public class TestQuoteDates implements CommandLineRunner {

    private static final String FUTURE = "DE000F3VQC78";

    @Autowired
    private InstrumentQuoteDAO instrumentQuoteDAO;
    @Autowired
    @Qualifier("MarketDataProviderService")
    private MarketDataProviderService providerService;
    @Autowired
    private BondForwardCalculator bondForwardCalculator;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    public static void main(String[] args) {
        SpringApplication.run(TestQuoteDates.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        List<String> codes = new ArrayList<>(List.of(FUTURE, "IT0005648149", "IT0005676504", "IT0005402117",
                "IT0005706285", "IT0005729931", "IT0005433195", "IT0005496770"));
        for (String code : codes) {
            InstrumentQuote q = instrumentQuoteDAO.findByMasterDataCode(code);
            Market market = code.equals(FUTURE) ? Market.FUTURES : Market.BONDS;
            Map<String, Node> nodes = providerService.getSpotPrices(List.of(new TokenItem(q.getCode(), q.getProvider())), market);
            Node node = nodes.get(q.getCode());
            if (node == null) {
                System.out.println("QUOTE " + code + " no price from " + q.getProvider());
                continue;
            }
            q.setBid(node.data().bid());
            q.setAsk(node.data().ask());
            q.setPriceDate(node.data().priceDate());
            q.setPriceTime(node.data().priceTime());
            instrumentQuoteDAO.saveOrUpdate(q);
            System.out.println("QUOTE " + code + " " + q.getProvider() + " " + q.getBid() + " " + q.describePriceDate());
        }

        LocalDate official = marketDataService.getOfficialDate();
        marketDataService.reloadCurves(List.of("ESTR_OIS"));
        PricingRequest request = new PricingRequest();
        request.isin = FUTURE;
        request.referenceDate = official;
        request.domesticRCurve = "ESTR_OIS";
        PricingResponse r = bondForwardCalculator.bondFwdValuation(request);
        System.out.println("PRICING " + official + " theoretical " + r.theoreticalPrice + " CTD " + r.ctd);
        System.out.println("WARNINGS " + r.quoteWarnings);
        // prezzo del future = quotazione in anagrafica (settlement Eurex del giorno prima)
        request.referencePrice = instrumentQuoteDAO.findByMasterDataCode(FUTURE).getBid();
        r = bondForwardCalculator.bondFwdValuation(request);
        System.out.println("WARNINGS with future quote " + request.referencePrice + ": " + r.quoteWarnings);
        // un giorno prima: tutti i BTP sono di un altro giorno
        request.referencePrice = null;
        request.referenceDate = official.minusDays(1);
        r = bondForwardCalculator.bondFwdValuation(request);
        System.out.println("WARNINGS at " + request.referenceDate + ": " + r.quoteWarnings);
    }
}
