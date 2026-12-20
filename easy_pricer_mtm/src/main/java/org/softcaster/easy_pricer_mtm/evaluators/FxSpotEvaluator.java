/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mtm.evaluators;

import org.softcaster.core.data.InstrumentValuation;
import org.softcaster.core.data.MasterData;
import org.softcaster.core.data.PositionDetail;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.IMtmDataHelper;
import org.softcaster.easy_pricer_mtm.context.ValuationContext;
import org.softcaster.easy_pricer_mtm.exceptions.MtmException;
import org.softcaster.engine.enums.RequestType;
import org.springframework.stereotype.Component;

@Component("FSP")
public class FxSpotEvaluator extends AbstractEvaluator implements IPositionEvaluator {

    @Override
    public void evaluate(PositionDetail position, MasterData masterData, IMtmDataHelper mtmHelper, ValuationContext context) {
        position.initializeMtmFields();

        // Chiamata thread-safe personalizzata
        // Il supplier gira una sola volta per strumento e per ciclo (context per ciclo):
        // prezzo e valuationDate si calcolano qui, senza flag di istanza.
        InstrumentValuation valuation = context.computeIfAbsentThreadSafe(masterData.getIdMasterData(), () -> {

            // Controlliamo se MasterData ha già una valutazione caricata dal database
            InstrumentValuation currentValuation = masterData.getInstrumentValuation();

            if (currentValuation == null) {
                // Se non esiste, la creiamo da zero (succederà solo la primissima volta)
                currentValuation = new InstrumentValuation();
                currentValuation.setMasterData(masterData);
                // Impostiamo l'ID esatto dell'anagrafica per renderlo immediatamente "not transient"
                currentValuation.setInstrumentValuationId(masterData.getIdMasterData());
                masterData.setInstrumentValuation(currentValuation); // Aggiorna il lato inverso
            }
            double px = mtmHelper.getSpotPrice(masterData.getCode(), RequestType.BID); // uniforme e documentato
            if (px <= 0.) {
                throw new MtmException("Missing quote for " + masterData.getCode());
            }
            currentValuation.setTheoreticalPrice(px);
            currentValuation.setMarketPrice(px);
            currentValuation.setYtm(0.);
            currentValuation.setDuration(0.);
            currentValuation.setModDuration(0.);
            currentValuation.setAccruedInterest(0.);
            currentValuation.setValuationDate(new Calendar(masterData.getCurrencyList())
                    .getNextBusinessDate(mtmHelper.getOfficialDate(), masterData.getBusinessDays()));
            return currentValuation;
        });

        // Allinea i campi della singola posizione leggendoli dall'oggetto condiviso
        position.setMarketPrice(valuation.getMarketPrice());
        position.setTheoreticalPrice(valuation.getTheoreticalPrice());

        // Calcola il P&L non realizzato (questo è specifico della singola posizione!)
        position.setUnrealizedPnl(calcUnrealizedPL(valuation.getMarketPrice() * masterData.getMultiplier(), position));

        // Aggiorna il legame bidirezionale nell'anagrafica (opzionale, utile per JPA)
        masterData.setInstrumentValuation(valuation);
    }
}
