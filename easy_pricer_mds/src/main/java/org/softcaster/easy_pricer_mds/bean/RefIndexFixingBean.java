package org.softcaster.easy_pricer_mds.bean;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.softcaster.commons.ui.model.IFndtModel;

/**
 * Fixing di un indice in un giorno: valore salvato (market_quote) e scaricato,
 * in decimale; a video in percento.
 */
public class RefIndexFixingBean implements IFndtModel {

    private final LocalDate date;
    private final BigDecimal saved;
    private final BigDecimal downloaded;

    /**
     * @param saved      null se il giorno non e' in market_quote
     * @param downloaded null se il giorno non e' stato scaricato
     */
    public RefIndexFixingBean(LocalDate date, BigDecimal saved, BigDecimal downloaded) {
        this.date = date;
        this.saved = saved;
        this.downloaded = downloaded;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        return switch (columnIndex) {
            case 0 ->
                date == null ? null : date.toString();
            case 1 ->
                getRate();
            case 2 ->
                !isToSave() ? "Saved" : saved == null ? "To save" : "To save, was " + percent(saved);
            default ->
                null;
        };
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Date", "Rate %", "Status"};
    }

    public LocalDate getDate() {
        return date;
    }

    /**
     * Tasso in percento, quello scaricato se c'e'.
     */
    public Double getRate() {
        BigDecimal rate = downloaded != null ? downloaded : saved;
        return rate == null ? null : percent(rate).doubleValue();
    }

    public boolean isToSave() {
        return downloaded != null && (saved == null || saved.compareTo(downloaded) != 0);
    }

    private static BigDecimal percent(BigDecimal rate) {
        return new BigDecimal(rate.movePointRight(2).stripTrailingZeros().toPlainString());
    }
}
