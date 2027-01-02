package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;

/**
 * Tasso corrente di un mutuo o di una gamba variabile di uno swap, calcolato dal fixing dell'indice.
 *
 * @param annualRate   indice + spread entro floor e cap, in punti percentuali
 * @param index        indice con la scadenza (EURIBOR 3M)
 * @param indexFixing  fixing usato, in decimale
 * @param fixingDate   giorno del fixing
 * @param estimated    true se nessun periodo e' ancora fissato: ultimo fixing
 *                     pubblicato, da sostituire alla chiusura
 */
public record CurrentRateDto(double annualRate, String index, double indexFixing, LocalDate fixingDate, boolean estimated) {
}