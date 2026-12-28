package org.softcaster.easy_pricer_mds.bean;

import java.util.List;
import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.core.data.RefRateIndex;

/**
 * Indice di riferimento con i suoi fixing, salvati e scaricati, dal piu'
 * recente.
 */
public class RefIndexBean implements IFndtModel {

    private final RefRateIndex index;
    private final String provider;
    private final List<RefIndexFixingBean> fixings;

    /**
     * @param provider provider che ha i fixing dell'indice, null se nessuno
     */
    public RefIndexBean(RefRateIndex index, String provider, List<RefIndexFixingBean> fixings) {
        this.index = index;
        this.provider = provider;
        this.fixings = fixings;
    }
    
    public RefIndexBean(RefRateIndex index, String provider) {
        this.index = index;
        this.provider = provider;
        this.fixings = null;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        if (index == null) {
            return null;
        }
        return switch (columnIndex) {
            case 0 ->
                index.getCode();
            case 1 ->
                index.getDescription();
            case 2 ->
                index.getTenor().getCode();
            case 3 ->
                provider == null ? "None" : provider;
            default ->
                null;
        };
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Code", "Description", "Tenor", "Provider"};
    }

    public RefRateIndex getIndex() {
        return index;
    }

    public String getProvider() {
        return provider;
    }

    public List<RefIndexFixingBean> getFixings() {
        return fixings;
    }
}
