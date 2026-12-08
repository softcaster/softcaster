package org.softcaster.engine.enums;

/**
 * Convenzione con cui si esprimono yield e duration modificata di un titolo.
 *
 * Il calcolo interno (CashFlowHelper) e' sempre a capitalizzazione annua; la
 * conversione avviene solo in uscita.
 *
 * - ANNUAL: rendimento effettivo annuo composto, MD = Macaulay / (1 + y). E'
 * la convenzione di Borsa Italiana / MOT ("rendimento effettivo a scadenza").
 *
 * - COUPON_FREQUENCY: yield capitalizzato con la frequenza cedolare del
 * titolo (semestrale per BTP, CGB, UST), MD = Macaulay / (1 + y_f / f). E' la
 * convenzione dei dealer e dei bond future (CTD).
 *
 * Il DV01 cambia di conseguenza (1 bp sul yield annuo e 1 bp sul yield
 * semestrale non sono la stessa variazione di prezzo): per confrontare due
 * DV01, ad esempio in un hedge ratio, i titoli devono usare la stessa
 * convenzione.
 */
public enum YieldConvention {
    ANNUAL,
    COUPON_FREQUENCY
}
