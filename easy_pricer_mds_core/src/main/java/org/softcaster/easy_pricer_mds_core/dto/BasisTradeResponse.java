package org.softcaster.easy_pricer_mds_core.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Risultato del basis trade. Prezzi per 100 di nominale, P&L in valuta,
 * positivo = guadagno.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BasisTradeResponse implements Serializable {

    // date di regolamento
    public LocalDate entrySettlement;
    public LocalDate exitSettlement;
    public LocalDate rollSettlement;

    // titolo all'ingresso (yield e DV01 in convenzione semestrale, come il CTD)
    public String bondIsin;
    public Double bondEntryPrice;
    public Double bondEntryYield;
    public Double bondDv01;

    // future all'ingresso
    public String futureIsin;
    public Double futureEntryPrice;
    public Double futureTheoreticalPrice;
    // prezzo quotato - teorico: si assume che si annulli linearmente fino alla consegna
    public Double futureRichness;
    public String ctdIsin;
    public Double ctdNetBasis;
    public Double ctdImpliedRepo;
    public Double contractValue;
    // contratti venduti (positivo = vendita)
    public Long contracts;

    // rinnovo
    public String rollFutureIsin;
    public Double rollContractValue;
    public Long rollContracts;
    public Double rollFutureRichness;

    // repo semplice tra ingresso e uscita
    public Double termRepoRate;
    // prezzi di quotazione di un giorno diverso dalla data di ingresso (null se tutti coerenti)
    public List<String> quoteWarnings;
    // se il titolo e' il CTD e non c'e' rinnovo: -net basis x nominale / 100,
    // il P&L atteso a scadenza con rendimenti invariati
    public Double expectedPnlFromNetBasis;

    // costi di negoziazione (negativi), uguali in tutti gli scenari
    public Double bondTradingCost;
    public Double futureTradingCost;
    public Double feeCost;
    public Double totalCosts;

    public List<Scenario> scenarios = new ArrayList<>();

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Scenario implements Serializable {

        public Double yieldShiftBp;
        public Double spreadShiftBp;

        public Double bondExitPrice;
        public String exitCtdIsin;
        public Double futureExitPrice;
        public Double rollFutureEntryPrice;
        public Double rollFutureExitPrice;

        // titolo: variazione del prezzo secco, cedole e rateo, costo del repo
        public Double bondPricePnl;
        public Double couponIncome;
        public Double financingCost;
        public Double carry;
        public Double futurePnl;
        public Double rollFuturePnl;
        // al lordo dei costi
        public Double totalPnl;
        public Double costs;
        // totalPnl + costs
        public Double netPnl;
    }
}
