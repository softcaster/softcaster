package org.softcaster.easy_pricer_srv.dto;

/**
 * Tasso corrente delle gambe variabili di uno swap; null per una gamba fissa.
 */
public record IrsCurrentRatesDto(CurrentRateDto leg1, CurrentRateDto leg2) {
}