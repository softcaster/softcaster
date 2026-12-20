package org.softcaster.easy_pricer_mds.bean;

import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.core.data.InstrumentQuote;

/**
 * Riga dei prezzi ufficiali: una quotazione, il suo prezzo ufficiale del
 * giorno (null se non salvato) e lo stato.
 */
public class OfficialPriceBean implements IFndtModel {

    private final String code;
    private final InstrumentQuote quote;
    private final Double officialPrice;
    private final boolean needed;
    private final String status;

    /**
     * @param code          codice della quotazione
     * @param quote         ultimo prezzo, null per uno strumento in posizione senza quotazione
     * @param officialPrice prezzo ufficiale del giorno, null se non salvato
     * @param needed        serve alla chiusura (strumento in posizione o collegato)
     * @param status        stato per l'operatore
     */
    public OfficialPriceBean(String code, InstrumentQuote quote, Double officialPrice, boolean needed, String status) {
        this.code = code;
        this.quote = quote;
        this.officialPrice = officialPrice;
        this.needed = needed;
        this.status = status;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        return switch (columnIndex) {
            case 0 ->
                code;
            case 1 ->
                quote == null ? "" : quote.getProvider();
            case 2 ->
                quote == null ? null : quote.getBid();
            case 3 ->
                quote == null || quote.getPriceDate() == null ? "" : quote.getPriceDate().toString();
            case 4 ->
                quote == null || quote.getPriceTime() == null ? "" : quote.getPriceTime().toString();
            case 5 ->
                officialPrice;
            case 6 ->
                needed ? "Yes" : "";
            case 7 ->
                status;
            default ->
                null;
        };
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Code", "Provider", "Latest Bid", "Price Date", "Price Time", "Official Bid", "Needed for EOD", "Status"};
    }
}
