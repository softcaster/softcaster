package org.softcaster.easy_pricer_mds_core.curve;

import java.time.LocalDate;
import org.softcaster.easy_pricer_mds_core.MarketDataNotFoundException;

/**
 * La curva non ha i tassi ufficiali del giorno e il buffer non e' ammesso
 * (chiusura di giornata).
 */
public class OfficialRatesMissingException extends MarketDataNotFoundException {

    public OfficialRatesMissingException(String curveCode, LocalDate date) {
        super("No official rates of " + date + " for curve " + curveCode);
    }
}