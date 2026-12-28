package org.softcaster.easy_pricer_mtm.evaluators;

import java.time.LocalDate;
import org.softcaster.core.data.InstrumentValuation;
import org.softcaster.core.data.IrsMasterDataDAO;
import org.softcaster.core.data.MasterData;
import org.softcaster.core.data.PositionDetail;
import org.softcaster.easy_pricer_mds_core.IMtmDataHelper;
import org.softcaster.easy_pricer_mds_core.calc.IrsCalculator;
import org.softcaster.easy_pricer_mtm.context.ValuationContext;
import org.softcaster.easy_pricer_mtm.exceptions.MtmException;
import org.softcaster.engine.dto.SwapResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * MtM di un interest rate swap (mark to model): nessuna quotazione, prezzo di
 * mercato = valore attuale della gamba 2 - valore attuale della gamba 1, per
 * chi compra (IrsCalculator, curve dell'anagrafica o di default). Puo' essere
 * negativo; per uno swap venduto la posizione e' corta e il P&L cambia segno.
 *
 * Il valore comprende il rateo delle due gambe, quindi non ci sono eventi di
 * rateo; i flussi pagati alla data di valutazione non ci sono piu' (step
 * COUPON, IrsScheduler). accruedInterest e' solo informativo.
 */
@Component("IRS")
public class IrsEvaluator extends AbstractEvaluator implements IPositionEvaluator {

    @Autowired
    private IrsCalculator irsCalculator;
    @Autowired
    private IrsMasterDataDAO irsMasterDataDAO;

    @Override
    public void evaluate(PositionDetail position, MasterData masterData, IMtmDataHelper mtmHelper, ValuationContext context) {
        Integer masterDataId = masterData.getIdMasterData();

        InstrumentValuation valuation = context.computeIfAbsentThreadSafe(masterDataId, () -> {

            InstrumentValuation currentValuation = masterData.getInstrumentValuation();
            if (currentValuation == null) {
                currentValuation = new InstrumentValuation();
                currentValuation.setMasterData(masterData);
                currentValuation.setInstrumentValuationId(masterData.getIdMasterData());
                masterData.setInstrumentValuation(currentValuation);
            }

            LocalDate officialDate = mtmHelper.getOfficialDate();
            SwapResult result;
            try {
                result = irsCalculator.valuation(irsCalculator.getSwapInput(irsMasterDataDAO.getById(masterDataId),
                        officialDate, null, null, null));
            } catch (RuntimeException e) {
                throw new MtmException("Valuation of " + masterData.getCode() + " failed: " + e.getMessage());
            }

            currentValuation.setTheoreticalPrice(result.npv());
            currentValuation.setMarketPrice(result.npv());
            currentValuation.setYtm(0.);
            currentValuation.setDuration(0.);
            currentValuation.setModDuration(0.);
            currentValuation.setAccruedInterest(result.accruedInterest());
            currentValuation.setValuationDate(officialDate);
            return currentValuation;
        });

        position.setMarketPrice(valuation.getMarketPrice());
        position.setTheoreticalPrice(valuation.getTheoreticalPrice());

        // prezzo = valore per contratto
        position.setUnrealizedPnl(calcUnrealizedPL(valuation.getMarketPrice(), position));

        masterData.setInstrumentValuation(valuation);
    }
}
