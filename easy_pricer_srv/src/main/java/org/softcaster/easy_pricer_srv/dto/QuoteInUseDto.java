package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;

/**
 * Prezzo proposto dalle finestre di pricing: quello ufficiale del giorno se e'
 * stato salvato, altrimenti l'ultimo del buffer.
 *
 * @param code      strumento quotato: quello richiesto o il suo sottostante
 * (opzioni, future su cambi)
 * @param price     prezzo usato dal calcolo, null se manca la quotazione
 * @param priceDate giorno a cui si riferisce il prezzo, null se non noto
 * @param official  prezzo ufficiale del giorno
 * @param source    descrizione per l'utente
 */
public record QuoteInUseDto(String code, Double price, LocalDate priceDate, boolean official, String source) {
}