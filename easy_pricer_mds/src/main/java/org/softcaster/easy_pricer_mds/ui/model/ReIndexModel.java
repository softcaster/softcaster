/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds.ui.model;

import java.util.List;
import org.softcaster.commons.ui.model.FndtTableModel;
import org.softcaster.easy_pricer_mds.bean.RefIndexBean;

/**
 *
 * @author ep
 */
public class ReIndexModel extends FndtTableModel<RefIndexBean> {
    
    public ReIndexModel(RefIndexBean prototype) {
        super(prototype);
    }
    
    /**
     *
     * @param newData
     */
    @Override
    public void setData(List<RefIndexBean> newData) {
        
        super.setData(newData); // Questo chiama fireTableDataChanged()
    }
}
