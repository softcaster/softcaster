package org.softcaster.easy_pricer_mds_core.dto;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * Basis trade su bond future: acquisto del titolo finanziato al repo, vendita
 * dei future in copertura DV01, chiusura alla data di uscita, con eventuale
 * rinnovo (roll) della copertura su una scadenza successiva.
 *
 * Date: date di negoziazione (il regolamento e' calcolato dal server). Prezzi
 * facoltativi: null o <= 0 = quotazione in anagrafica. Tassi in decimale.
 */
public class BasisTradeRequest implements Serializable {

    // future di copertura (codice o ISIN della scadenza)
    public String futureIsin = "";
    // titolo acquistato
    public String bondIsin = "";
    // nominale del titolo (positivo = acquisto)
    public Double nominal = null;

    public LocalDate entryDate = null;
    public LocalDate exitDate = null;

    // repo: curva se indicata, altrimenti tasso semplice nella base della valuta
    public String repoCurve = "";
    public Double repoRate = null;

    public Double bondPrice = null;
    public Double futurePrice = null;

    // rinnovo della copertura: scadenza successiva e data del roll (entrambe o nessuna)
    public String rollFutureIsin = "";
    public LocalDate rollDate = null;
    // prezzo quotato - prezzo teorico della nuova scadenza al roll (0 = al fair value)
    public Double rollFutureRichness = null;

    // costi di negoziazione (null = 0). Prezzi indicati = mid: ogni compravendita paga meta' spread.
    // denaro/lettera del titolo e del future, in punti di prezzo (per 100 di nominale)
    public Double bondBidAsk = null;
    public Double futureBidAsk = null;
    // commissione per contratto e per lato (in valuta)
    public Double feePerContract = null;

    // scenari all'uscita (fino ad allora, roll compreso, rendimenti invariati): shift parallelo
    // dei rendimenti (bp, convenzione semestrale) e spread del titolo rispetto al paniere (bp)
    public List<Double> yieldShiftsBp = null;
    public List<Double> spreadShiftsBp = null;
}
