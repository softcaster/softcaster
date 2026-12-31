package org.softcaster.easy_pricer_mds;

import java.time.LocalDate;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.market_data.core.Data;

/**
 * Data (e ora) a cui si riferisce un prezzo di instrument_quote.
 */
public final class QuoteDates {

    private QuoteDates() {
    }

    /**
     * Prezzo scaricato: data e ora indicate dal provider (settlement Eurex,
     * ultimo contratto di Borsa Italiana); null se il provider non le da'.
     */
    public static void fromProvider(InstrumentQuote quote, Data data) {
        quote.setPriceDate(data.priceDate());
        quote.setPriceTime(data.priceTime());
    }

    /**
     * Prezzo inserito a mano: vale per la data ufficiale, senza ora.
     */
    public static void manual(InstrumentQuote quote, LocalDate officialDate) {
        quote.setPriceDate(officialDate);
        quote.setPriceTime(null);
    }

    /**
     * Colonna "Price Date" delle view: vuota se la data non e' nota.
     */
    public static String text(InstrumentQuote quote) {
        return quote == null || quote.getPriceDate() == null ? "" : quote.getPriceDate().toString();
    }
}
