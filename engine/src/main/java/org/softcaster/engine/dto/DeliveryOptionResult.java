package org.softcaster.engine.dto;

import java.util.List;

/**
 * Opzione di qualita' del venditore di un bond future con consegna fisica (modello a un fattore:
 * spostamento parallelo dei rendimenti del paniere fino alla consegna, distribuzione normale).
 *
 * @param normalVolatility volatilita' normale annua dei rendimenti (decimale: 0.009 = 90 bp)
 * @param horizonYears anni dalla valutazione alla consegna (ACT/365)
 * @param theoreticalNoOption prezzo teorico senza opzione: minimo dei prezzi teorici del paniere
 * @param expectedCheapest E[min_i P_i / CF_i]: valore atteso del titolo piu' conveniente
 * @param optionValue valore dell'opzione di qualita' in punti di prezzo del future (>= 0)
 * @param optionAdjustedPrice prezzo teorico al netto dell'opzione
 * @param optionAdjustedBasis prezzo quotato - prezzo corretto (null senza quotazione): positivo =
 * future caro rispetto al modello, negativo = a buon mercato
 * @param ctdProbabilities probabilita' che ciascun titolo sia il CTD alla consegna
 * @param dv01Ratio DV01 a termine del future con opzione / DV01 a termine del CTD attuale
 * @param futureDv01OptionAdjusted DV01 del future (come XRBForwardResult.futureDv01) corretto con
 * dv01Ratio
 */
public record DeliveryOptionResult(
        double normalVolatility,
        double horizonYears,
        double theoreticalNoOption,
        double expectedCheapest,
        double optionValue,
        double optionAdjustedPrice,
        Double optionAdjustedBasis,
        List<CtdProbability> ctdProbabilities,
        double dv01Ratio,
        double futureDv01OptionAdjusted) {

    public DeliveryOptionResult {
        ctdProbabilities = List.copyOf(ctdProbabilities);
    }

    public record CtdProbability(String isin, double probability) {
    }
}
