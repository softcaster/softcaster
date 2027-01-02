/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core.config;

import org.softcaster.core.data.AcDcBcyLinkDAO;
import org.softcaster.core.data.BondFutureMasterDataDAO;
import org.softcaster.core.data.FutureOptionMasterDataDAO;
import org.softcaster.core.data.FxFutureMasterDataDAO;
import org.softcaster.core.data.SecurityMasterDataDAO;
import org.softcaster.core.data.SpotOptionMasterDataDAO;
import org.softcaster.core.data.VolatilitySurfaceDAO;
import org.softcaster.easy_pricer_mds_core.calc.AccumulatorCalculator;
import org.softcaster.easy_pricer_mds_core.calc.HedgeGroupCalculator;
import org.softcaster.easy_pricer_mds_core.calc.IrsCalculator;
import org.softcaster.easy_pricer_mds_core.calc.LoanCalculator;
import org.softcaster.engine.analytics.LoanPricer;
import org.softcaster.engine.analytics.SwapPricer;
import org.softcaster.easy_pricer_mds_core.calc.VolatilityProvider;
import org.softcaster.engine.analytics.AccumulatorPricer;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.curve.YieldCurveBuilder;
import org.softcaster.easy_pricer_mds_core.calc.CashFlowInstrumentCalculator;
import org.softcaster.easy_pricer_mds_core.calc.BondForwardCalculator;
import org.softcaster.easy_pricer_mds_core.calc.FxForwardCalculator;
import org.softcaster.easy_pricer_mds_core.calc.OptionCalculator;
import org.softcaster.easy_pricer_mds_core.helpers.FltSecurityMasterDataHelper;
import org.softcaster.engine.analytics.Black76Pricer;
import org.softcaster.engine.analytics.CRRBinomialPricer;
import org.softcaster.engine.analytics.FRBPricer;
import org.softcaster.engine.analytics.FxForwardPricer;
import org.softcaster.engine.analytics.GarmanKohlhagenPricer;
import org.softcaster.engine.analytics.XRBForwardPricer;
import org.softcaster.engine.analytics.XRBPricer;
import org.softcaster.engine.config.EngineAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;

@AutoConfiguration(after = EngineAutoConfiguration.class)
@EnableCaching // Abilita il supporto alla cache di Spring
@ComponentScan(basePackages = "org.softcaster.easy_pricer_mds_core")
public class MdsCoreAutoConfiguration {

    @Bean(name = "marketDataService")
    @ConditionalOnMissingBean // caso in cui qualche libreria volesse creare un proprio bean
    public MarketDataService marketDataService() {
        // Qui hai il controllo totale: puoi passare parametri al costruttore,
        // settare variabili, o loggare l'inizializzazione.
        return new MarketDataService();
    }

    @Bean(name = "bondForwardCalculator")
    @ConditionalOnMissingBean
    public BondForwardCalculator bondForwardCalculator(BondFutureMasterDataDAO bondFutureMasterDataDAO,
            SecurityMasterDataDAO smdDAO,
            MarketDataService marketDataService,
            XRBForwardPricer bondForwardPricer,
            CashFlowInstrumentCalculator cashFlowInstrumentCalculator,
            VolatilityProvider volatilityProvider) {
        return new BondForwardCalculator(bondFutureMasterDataDAO,
                smdDAO,
                marketDataService,
                bondForwardPricer,
                cashFlowInstrumentCalculator,
                volatilityProvider);
    }

    @Bean(name = "fxForwardCalculator")
    @ConditionalOnMissingBean
    public FxForwardCalculator fxForwardCalculator(
            FxFutureMasterDataDAO fxFutureMasterDataDAO,
            MarketDataService marketDataService,
            FxForwardPricer fxForwardPricer) {
        return new FxForwardCalculator(fxFutureMasterDataDAO, marketDataService, fxForwardPricer);
    }

    @Bean(name = "optionCalculator")
    @ConditionalOnMissingBean
    public OptionCalculator optionCalculator(
            FutureOptionMasterDataDAO futureOptionMasterDataDAO,
            SpotOptionMasterDataDAO spotOptionMasterDataDAO,
            FxFutureMasterDataDAO fxFutureMasterDataDAO,
            BondForwardCalculator bondForwardCalculator,
            MarketDataService marketDataService,
            Black76Pricer black76Pricer,
            GarmanKohlhagenPricer garmanKohlhagenPricer,
            CRRBinomialPricer crrPricer,
            VolatilityProvider volatilityProvider,
            FxForwardCalculator fxForwardCalculator,
            AcDcBcyLinkDAO acDcBcyLinkDAO) {
        return new OptionCalculator(futureOptionMasterDataDAO, spotOptionMasterDataDAO, fxFutureMasterDataDAO,
                bondForwardCalculator, marketDataService, black76Pricer, garmanKohlhagenPricer, crrPricer,
                volatilityProvider, fxForwardCalculator, acDcBcyLinkDAO);
    }

    @Bean(name = "volatilityProvider")
    @ConditionalOnMissingBean
    public VolatilityProvider volatilityProvider(VolatilitySurfaceDAO volatilitySurfaceDAO) {
        return new VolatilityProvider(volatilitySurfaceDAO);
    }

    @Bean(name = "accumulatorCalculator")
    @ConditionalOnMissingBean
    public AccumulatorCalculator accumulatorCalculator(
            AcDcBcyLinkDAO acDcBcyLinkDAO,
            MarketDataService marketDataService,
            VolatilityProvider volatilityProvider,
            AccumulatorPricer accumulatorPricer) {
        return new AccumulatorCalculator(acDcBcyLinkDAO, marketDataService, volatilityProvider, accumulatorPricer);
    }

    @Bean(name = "loanCalculator")
    @ConditionalOnMissingBean
    public LoanCalculator loanCalculator(
            AcDcBcyLinkDAO acDcBcyLinkDAO,
            MarketDataService marketDataService,
            LoanPricer loanPricer) {
        return new LoanCalculator(acDcBcyLinkDAO, marketDataService, loanPricer);
    }

    @Bean(name = "irsCalculator")
    @ConditionalOnMissingBean
    public IrsCalculator irsCalculator(
            AcDcBcyLinkDAO acDcBcyLinkDAO,
            MarketDataService marketDataService,
            SwapPricer swapPricer) {
        return new IrsCalculator(acDcBcyLinkDAO, marketDataService, swapPricer);
    }

    @Bean(name = "hedgeGroupCalculator")
    @ConditionalOnMissingBean
    public HedgeGroupCalculator hedgeGroupCalculator(
            LoanCalculator loanCalculator,
            IrsCalculator irsCalculator,
            MarketDataService marketDataService) {
        return new HedgeGroupCalculator(loanCalculator, irsCalculator, marketDataService);
    }

    @Bean(name = "cashFlowInstrumentCalculator")
    @ConditionalOnMissingBean
    public CashFlowInstrumentCalculator cashFlowInstrumentCalculator(
            SecurityMasterDataDAO smdDAO,
            XRBPricer xrbPricer,
            FRBPricer frbPricer,
            FltSecurityMasterDataHelper fltHelper,
            MarketDataService marketDataService,
            AcDcBcyLinkDAO acDcBcyLinkDAO) {
        return new CashFlowInstrumentCalculator(smdDAO, xrbPricer, frbPricer, fltHelper,
                marketDataService, acDcBcyLinkDAO);
    }

    @Bean(name = "YieldCurveBuilder")
    @ConditionalOnMissingBean
    public YieldCurveBuilder yieldCurveBuilder() {
        return new YieldCurveBuilder();
    }

}
