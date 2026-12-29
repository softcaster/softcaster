package org.softcaster.easy_pricer_mds.bean;

import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.easy_pricer_mds_core.batches.ExpiredInstrumentHelper.ExpiredInstrument;

/**
 * Riga degli strumenti scaduti: cosa si cancella e perche' gli altri restano.
 */
public class ExpiredInstrumentBean implements IFndtModel {

    private final ExpiredInstrument instrument;

    public ExpiredInstrumentBean(ExpiredInstrument instrument) {
        this.instrument = instrument;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        if (instrument == null) {
            return null;
        }
        return switch (columnIndex) {
            case 0 ->
                instrument.assetClass();
            case 1 ->
                instrument.code();
            case 2 ->
                instrument.description();
            case 3 ->
                instrument.maturityDate().toString();
            case 4 ->
                instrument.quotes();
            case 5 ->
                instrument.toDelete() ? "To delete" : "Kept: " + instrument.keepReason();
            default ->
                null;
        };
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Asset Class", "Code", "Description", "Maturity", "Quotes", "Status"};
    }
}