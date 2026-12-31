/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds;

import org.softcaster.core.data.AssetClass;
import org.softcaster.core.data.AssetClassDAO;
import org.softcaster.core.data.BondFutureMasterDataDAO;
import org.softcaster.core.data.CalendarDAO;
import org.softcaster.core.data.CalibrationProfileDAO;
import org.softcaster.core.data.CmdFutureMasterDataDAO;
import org.softcaster.core.data.CounterpartyDAO;
import org.softcaster.core.data.CountryDAO;
import org.softcaster.core.data.CurrencyDAO;
import org.softcaster.core.data.FltSecurityMasterDataDAO;
import org.softcaster.core.data.ForexMasterDataDAO;
import org.softcaster.core.data.FxFutureMasterDataDAO;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.core.data.OfficialQuoteDAO;
import org.softcaster.core.data.OfficialYieldCurveItemDAO;
import org.softcaster.core.data.IssuerDAO;
import org.softcaster.core.data.MarketQuoteDAO;
import org.softcaster.core.data.MarketQuoteDefinitionDAO;
import org.softcaster.core.data.MmFutureMasterDataDAO;
import org.softcaster.core.data.FutureOptionMasterDataDAO;
import org.softcaster.core.data.PositionMasterDataDAO;
import org.softcaster.core.data.RefRateIndexDAO;
import org.softcaster.core.data.SecurityMasterDataDAO;
import org.softcaster.core.data.SettlementTypeDAO;
import org.softcaster.core.data.SpreadCurveEntityDAO;
import org.softcaster.core.data.YieldCurveEntityDAO;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.batches.ExpiredInstrumentHelper;
import org.softcaster.easy_pricer_mds_core.batches.SecurityImportHelper;
import org.softcaster.easy_pricer_mds_core.batches.ZSpreadHelper;
import org.softcaster.easy_pricer_mds_core.calc.CashFlowInstrumentCalculator;
import org.softcaster.engine.analytics.XRBPricer;
import org.softcaster.market_data.core.MarketDataProviderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 *
 * @author ep
 */
@Service
public class MDSFacade {

    /**
     * @return the cmdFutureMasterDataDAO
     */
    public CmdFutureMasterDataDAO getCmdFutureMasterDataDAO() {
        return cmdFutureMasterDataDAO;
    }

    @Autowired
    private InstrumentQuoteDAO instrumentQuoteDAO;

    @Autowired
    private OfficialQuoteDAO officialQuoteDAO;

    @Autowired
    private RefRateIndexDAO refRateIndexDAO;
    @Autowired
    private MarketQuoteDAO marketQuoteDAO;
    @Autowired
    private MarketQuoteDefinitionDAO marketQuoteDefinitionDAO;

    @Autowired
    private OfficialYieldCurveItemDAO officialYieldCurveItemDAO;

    @Autowired
    private SecurityMasterDataDAO securityMasterDataDAO;
    @Autowired
    private FltSecurityMasterDataDAO fltSecurityMasterDataDAO;
    @Autowired
    private BondFutureMasterDataDAO bondFutureMasterDataDAO;
    @Autowired
    private ForexMasterDataDAO forexMasterDataDAO;
    @Autowired
    private FxFutureMasterDataDAO fxFutureMasterDataDAO;
    @Autowired
    private MmFutureMasterDataDAO mmFutureMasterDataDAO;
    @Autowired
    private CmdFutureMasterDataDAO cmdFutureMasterDataDAO;
    @Autowired
    private FutureOptionMasterDataDAO futureOptionMasterDataDAO;

    @Autowired
    private IssuerDAO issuerDAO;
    @Autowired
    private CounterpartyDAO counterpartyDAO;
    @Autowired
    private PositionMasterDataDAO positionMasterDataDAO;

    @Autowired
    private CurrencyDAO currencyDAO;
    @Autowired
    private CalendarDAO calendarDAO;
    @Autowired
    private CountryDAO countryDAO;
    @Autowired
    private SettlementTypeDAO settlementTypeDAO;
    @Autowired
    private AssetClassDAO assetClassDAO;
    @Autowired
    private YieldCurveEntityDAO yieldCurveDAO;
    @Autowired
    private SpreadCurveEntityDAO spreadCurveDAO;
    
    @Autowired
    private CalibrationProfileDAO calibrationProfileDAO;
    @Autowired
    private ZSpreadHelper zSpreadHelper;
    @Autowired
    private org.softcaster.easy_pricer_mds_core.batches.VolatilityImportHelper volatilityImportHelper;
    @Autowired
    private org.softcaster.core.data.VolatilitySurfaceDAO volatilitySurfaceDAO;
    @Autowired
    private org.softcaster.easy_pricer_mds_core.batches.IndexVolatilityImportHelper indexVolatilityImportHelper;
    @Autowired
    private org.softcaster.easy_pricer_mds_core.batches.BondFutureVolatilityImportHelper bondFutureVolatilityImportHelper;
    @Autowired
    private org.softcaster.core.data.OptionProductDAO optionProductDAO;
    @Autowired
    private org.softcaster.core.data.IndexMasterDataDAO indexMasterDataDAO;
    @Autowired
    private org.softcaster.core.data.IndexFutureMasterDataDAO indexFutureMasterDataDAO;
    @Autowired
    private org.softcaster.core.data.SpotOptionMasterDataDAO spotOptionMasterDataDAO;
    @Autowired
    private org.softcaster.core.data.MasterDataDAO masterDataDAO;
    @Autowired
    private org.softcaster.core.data.IssuerCurveLinkDAO issuerCurveLinkDAO;
    @Autowired
    private org.softcaster.core.data.AcDcBcyLinkDAO acDcBcyLinkDAO;

    // batch delle volatilita' (conf/params.xml): cartella dei file CSV e superfici da caricare
    public static final String IMPORT_DIRECTORY = "IMPORT_DIRECTORY";
    public static final String CME_VOL_SURFACES = "CME_VOL_SURFACES";

    @Autowired
    @Qualifier("xRBPricer")
    private XRBPricer bondPricer;
    @Autowired
    @Qualifier("marketDataService") 
    private MarketDataService marketDataService;
    @Autowired
    @Qualifier("MarketDataProviderService") 
    private MarketDataProviderService providerService;

    @Autowired
    @Qualifier("cashFlowInstrumentCalculator")
    private CashFlowInstrumentCalculator bondCalculator;
    
    @Autowired
    @Qualifier("securityImportHelper")
    private SecurityImportHelper securityImportHelper;
    @Autowired
    private ExpiredInstrumentHelper expiredInstrumentHelper;

    /**
     * @return the securityMasterDataDAO
     */
    public SecurityMasterDataDAO getSecurityMasterDataDAO() {
        return securityMasterDataDAO;
    }

    /**
     * @return the currencyDAO
     */
    public CurrencyDAO getCurrencyDAO() {
        return currencyDAO;
    }

    /**
     * @return the bondFutureMasterDataDAO
     */
    public BondFutureMasterDataDAO getBondFutureMasterDataDAO() {
        return bondFutureMasterDataDAO;
    }

    /**
     * @return the assetClassDAO
     */
    public AssetClassDAO getAssetClassDAO() {
        return assetClassDAO;
    }
    public AssetClass findAssetClass(String code) {
        return assetClassDAO.findByCode(code);
    }

    /**
     * @return the issuerDAO
     */
    public IssuerDAO getIssuerDAO() {
        return issuerDAO;
    }

    /**
     * @return the forexMasterDataDAO
     */
    public ForexMasterDataDAO getForexMasterDataDAO() {
        return forexMasterDataDAO;
    }

    /**
     * @return the yieldCurveDAO
     */
    public YieldCurveEntityDAO getYieldCurveDAO() {
        return yieldCurveDAO;
    }

    /**
     * @return the counterparty
     */
    public CounterpartyDAO getCounterpartyDAO() {
        return counterpartyDAO;
    }
                                                                                            
    /**
     * @return the countryDAO
     */
    public CountryDAO getCountryDAO() {
        return countryDAO;
    }

    /**
     * @return the positionMasterDataDAO
     */
    public PositionMasterDataDAO getPositionMasterDataDAO() {
        return positionMasterDataDAO;
    }

    /**
     * @return the settlementTypeDAO
     */
    public SettlementTypeDAO getSettlementTypeDAO() {
        return settlementTypeDAO;
    }

    /**
     * @return the instrumentQuoteDAO
     */
    public InstrumentQuoteDAO getInstrumentQuoteDAO() {
        return instrumentQuoteDAO;
    }

    public OfficialQuoteDAO getOfficialQuoteDAO() {
        return officialQuoteDAO;
    }

    public RefRateIndexDAO getRefRateIndexDAO() {
        return refRateIndexDAO;
    }

    public MarketQuoteDAO getMarketQuoteDAO() {
        return marketQuoteDAO;
    }

    public MarketQuoteDefinitionDAO getMarketQuoteDefinitionDAO() {
        return marketQuoteDefinitionDAO;
    }

    public OfficialYieldCurveItemDAO getOfficialYieldCurveItemDAO() {
        return officialYieldCurveItemDAO;
    }

    /**
     * @return the fxFutureMasterDataDAO
     */
        public FxFutureMasterDataDAO getFxFutureMasterDataDAO() {
        return fxFutureMasterDataDAO;
    }

    /**
     * @return the mmFutureMasterDataDAO
     */
    public MmFutureMasterDataDAO getMmFutureMasterDataDAO() {
        return mmFutureMasterDataDAO;
    }

    /**
     * @return the bondPricer
     */
    public XRBPricer getBondPricer() {
        return bondPricer;
    }

    /**
     * @return the marketDataService
     */
    public MarketDataService getMarketDataService() {
        return marketDataService;
    }

    /**
     * @return the bondCalculator
     */
    public CashFlowInstrumentCalculator getBondCalculator() {
        return bondCalculator;
    }

    /**
     * @return the fltSecurityMasterDataDAO
     */
    public FltSecurityMasterDataDAO getFltSecurityMasterDataDAO() {
        return fltSecurityMasterDataDAO;
    }

    /**
     * @return the spreadCurveDAO
     */
    public SpreadCurveEntityDAO getSpreadCurveDAO() {
        return spreadCurveDAO;
    }

    /**
     * @return the calendarDAO
     */
    public CalendarDAO getCalendarDAO() {
        return calendarDAO;
    }

    /**
     * @return the futureOptionMasterDataDAO (serie delle opzioni su future)
     */
    public FutureOptionMasterDataDAO getFutureOptionMasterDataDAO() {
        return futureOptionMasterDataDAO;
    }

    /**
     * @return the providerService
     */
    public MarketDataProviderService getProviderService() {
        return providerService;
    }

    /**
     * @return the calibrationProfileDAO
     */
    public CalibrationProfileDAO getCalibrationProfileDAO() {
        return calibrationProfileDAO;
    }

    /**
     * @return the zSpreadHelper
     */
    public ZSpreadHelper getzSpreadHelper() {
        return zSpreadHelper;
    }

    public org.softcaster.easy_pricer_mds_core.batches.VolatilityImportHelper getVolatilityImportHelper() {
        return volatilityImportHelper;
    }

    public org.softcaster.core.data.VolatilitySurfaceDAO getVolatilitySurfaceDAO() {
        return volatilitySurfaceDAO;
    }

    public org.softcaster.easy_pricer_mds_core.batches.IndexVolatilityImportHelper getIndexVolatilityImportHelper() {
        return indexVolatilityImportHelper;
    }

    public org.softcaster.easy_pricer_mds_core.batches.BondFutureVolatilityImportHelper getBondFutureVolatilityImportHelper() {
        return bondFutureVolatilityImportHelper;
    }

    public org.softcaster.core.data.OptionProductDAO getOptionProductDAO() {
        return optionProductDAO;
    }

    public org.softcaster.core.data.IndexMasterDataDAO getIndexMasterDataDAO() {
        return indexMasterDataDAO;
    }

    public org.softcaster.core.data.IndexFutureMasterDataDAO getIndexFutureMasterDataDAO() {
        return indexFutureMasterDataDAO;
    }

    public org.softcaster.core.data.SpotOptionMasterDataDAO getSpotOptionMasterDataDAO() {
        return spotOptionMasterDataDAO;
    }

    public org.softcaster.core.data.MasterDataDAO getMasterDataDAO() {
        return masterDataDAO;
    }

    /**
     * Cartella dei file da importare, volatilita' e prezzi dei titoli (IMPORT_DIRECTORY in
     * conf/params.xml), vuota se l'import non e' configurato.
     * @return 
     */
    public String getImportDirectory() {
        return org.softcaster.commons.xml.ParamsMgr.getInstance().getParamValue(IMPORT_DIRECTORY);
    }

    /**
     * Future CME delle superfici su cambi (CME_VOL_SURFACES in
     * conf/params.xml): elenco separato da virgole di superficie:future, es.
     * EURUSD-VOL:6E.
     * @return 
     */
    public String getCmeSurfaces() {
        return org.softcaster.commons.xml.ParamsMgr.getInstance().getParamValue(CME_VOL_SURFACES);
    }

    /**
     * @return the issuerCurveLinkDAO
     */
    public org.softcaster.core.data.IssuerCurveLinkDAO getIssuerCurveLinkDAO() {
        return issuerCurveLinkDAO;
    }

    /**
     * @return the acDcBcyLinkDAO
     */
    public org.softcaster.core.data.AcDcBcyLinkDAO getAcDcBcyLinkDAO() {
        return acDcBcyLinkDAO;
    }

    /**
     * @return the securityImportHelper
     */
    public SecurityImportHelper getSecurityImportHelper() {
        return securityImportHelper;
    }

    /**
     * @return the expiredInstrumentHelper
     */
    public ExpiredInstrumentHelper getExpiredInstrumentHelper() {
        return expiredInstrumentHelper;
    }    
}
