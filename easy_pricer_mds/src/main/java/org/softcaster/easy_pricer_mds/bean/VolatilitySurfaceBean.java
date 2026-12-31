package org.softcaster.easy_pricer_mds.bean;

import java.time.LocalDate;
import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.core.data.VolatilitySurfaceEntity;

/**
 * Riga del batch delle volatilita': una superficie (volatility_surface) con
 * la data dell'ultima rilevazione e, per i cambi, il future CME delle opzioni
 * (CME_VOL_SURFACES in conf/params.xml), null se non configurato.
 */
public class VolatilitySurfaceBean implements IFndtModel {

    private final VolatilitySurfaceEntity bean;
    private final String underlyingCode;
    private final LocalDate lastReferenceDate;
    private final String futureSymbol;

    public VolatilitySurfaceBean(VolatilitySurfaceEntity bean, String underlyingCode, LocalDate lastReferenceDate,
            String futureSymbol) {
        this.bean = bean;
        this.underlyingCode = underlyingCode;
        this.lastReferenceDate = lastReferenceDate;
        this.futureSymbol = futureSymbol;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        return switch (columnIndex) {
            case 0 ->
                bean.getDescription();
            case 1 ->
                bean.getCode();
            case 2 ->
                underlyingCode;
            case 3 ->
                lastReferenceDate;
            case 4 ->
                bean.getMaxAgeDays();
            case 5 ->
                futureSymbol == null ? "" : futureSymbol;
            default ->
                null;
        };
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Description", "Code", "Underlying", "Last Update", "Max Age (days)", "CME Future"};
    }

    public VolatilitySurfaceEntity getBean() {
        return bean;
    }

    public String getFutureSymbol() {
        return futureSymbol;
    }
}
