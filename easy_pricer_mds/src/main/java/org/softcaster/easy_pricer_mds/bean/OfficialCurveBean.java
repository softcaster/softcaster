package org.softcaster.easy_pricer_mds.bean;

import java.time.LocalDate;
import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.core.data.OfficialYieldCurveItemDAO.CurveStatus;

/**
 * Riga delle curve ufficiali: una curva, la data dei tassi nel buffer e lo
 * stato per la data ufficiale.
 */
public class OfficialCurveBean implements IFndtModel {

    private final CurveStatus curve;
    private final LocalDate date;

    public OfficialCurveBean(CurveStatus curve, LocalDate date) {
        this.curve = curve;
        this.date = date;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        if (curve == null) {
            return null;
        }
        return switch (columnIndex) {
            case 0 ->
                curve.code();
            case 1 ->
                curve.provider();
            case 2 ->
                curve.priceDate() == null ? "" : curve.priceDate().toString();
            case 3 ->
                curve.nodes();
            case 4 ->
                curve.needed() ? "Yes" : "";
            case 5 ->
                status();
            default ->
                null;
        };
    }

    private String status() {
        String exclusion = curve.exclusion(date);
        if (!curve.official()) {
            return exclusion == null ? "To save" : "Missing: " + exclusion;
        }
        if (curve.changed()) {
            // con i tassi di un altro giorno nel buffer la curva ufficiale resta valida
            return exclusion == null ? "Official, changed since: save again" : "Official";
        }
        return exclusion == null ? "Official" : "Official, " + exclusion;
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Curve", "Provider", "Rates Date", "Nodes", "Needed for EOD", "Status"};
    }
}