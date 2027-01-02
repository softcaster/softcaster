package org.softcaster.easy_pricer_srv.dto;

import java.util.List;

/**
 * Swap proposto per coprire uno o piu' mutui: termini da controllare e
 * registrare nel form degli swap, non ancora salvati.
 *
 * @param notes cosa controllare prima di registrarlo
 */
public record HedgeProposalDto(IrsDealRequest swap, List<String> notes) {
}