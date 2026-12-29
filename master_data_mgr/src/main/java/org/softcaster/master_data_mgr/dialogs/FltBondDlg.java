/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.master_data_mgr.dialogs;

import java.time.LocalDate;
import java.util.List;
import javax.swing.DefaultComboBoxModel;
import org.softcaster.commons.utils.Converter;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.core.data.AssetClass;
import org.softcaster.core.data.CashFlowItem;
import org.softcaster.core.data.FltSecurityMasterData;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.CouponProjectionMethod;
import org.softcaster.engine.enums.FixingDayType;
import org.softcaster.engine.enums.TypeOfInterest;
import org.softcaster.master_data_mgr.MasterDataFacade;
import org.softcaster.master_data_mgr.models.beans.FltSecurityBean;

/**
 *
 * @author ep
 */
public final class FltBondDlg extends BondDlg {

    private LocalDate systemDate = null;
    private FltSecurityBean fltSecurityBean = null;

    public FltBondDlg(java.awt.Frame parent, boolean modal, FltSecurityBean bean, MasterDataFacade masterDataFacade) {
        super(parent, modal, bean, masterDataFacade);
        postInit();
    }

    @Override
    protected void postInit() {
        super.postInit();
        setUpFltCombos();
        if (bean != null) {
            if (bean instanceof FltSecurityBean fltBean) {
                fltSecurityBean = fltBean;
                cfRefIndex.setSelectedItem(fltSecurityBean.getSecurityMasterData().getProjectionIndex());
                txtSpread.setText(Converter.fromDouble(fltSecurityBean.getSecurityMasterData().getSpread()));
                cbProjectiooMethod.setSelectedItem(fltSecurityBean.getSecurityMasterData().getCouponPm());
                cfFixingDayType.setSelectedItem(fltSecurityBean.getSecurityMasterData().getFixingDayType());
                spinnerDaysB.setValue(fltSecurityBean.getSecurityMasterData().getFixingLagDays());
            }
        }
        cbToi.setSelectedItem(TypeOfInterest.FLOATING);
        cbToi.setEnabled(false);
        systemDate = masterDataFacade.getSystemBusinessCalendarDAO().findBySbcId(1).getOfficialDate();
    }

    @Override
    protected void removeTabIndex() {
    }

    private void setUpFltCombos() {
        setUpIndexCombo();
        setUpProjectionCombo();
        setUpFixingDayTypeCombo();
    }

    private void setUpIndexCombo() {
        List<RefRateIndex> indexes = masterDataFacade.getRefRateIndexDAO().findAll();

        // 2. Crea il modello partendo dalla lista
        DefaultComboBoxModel<RefRateIndex> model = new DefaultComboBoxModel<>(indexes.toArray(RefRateIndex[]::new));
        cfRefIndex.setModel(model);
    }

    private void setUpProjectionCombo() {
        List<CouponProjectionMethod> projectionMethods = List.of(CouponProjectionMethod.values());

        // Crea il modello partendo dalla lista
        DefaultComboBoxModel<CouponProjectionMethod> model = new DefaultComboBoxModel<>(projectionMethods.toArray(CouponProjectionMethod[]::new));
        cbProjectiooMethod.setModel(model);
    }

    private void setUpFixingDayTypeCombo() {
        List<FixingDayType> projectionMethods = List.of(FixingDayType.values());

        // Crea il modello partendo dalla lista
        DefaultComboBoxModel<FixingDayType> model = new DefaultComboBoxModel<>(projectionMethods.toArray(FixingDayType[]::new));
        cfFixingDayType.setModel(model);
    }

    @Override
    protected AssetClass getAssetClass() {
        return masterDataFacade.findAssetClass("FRB");
    }

    private FltSecurityBean getFltSecurityBean() {
        if (isInsert) {
            fltSecurityBean = new FltSecurityBean(new FltSecurityMasterData());
            fillDefaultFields();
            return fltSecurityBean;
        } else {
            return fltSecurityBean;
        }
    }

    @Override
    protected CashFlowStatus getCashFlowStatus(CashFlowItem item) {
        if (isPaid(item)) {
            return CashFlowStatus.PAID;
        }
        if (systemDate.isBefore(item.getStartDate().toLocalDate())) {
            return CashFlowStatus.ESTIMATED;
        } else {
            return CashFlowStatus.RECORDED;
        }
    }

    // Titoli variabili (CCT): cedola sui giorni effettivi, con il daycount del rateo
    @Override
    protected DaycountBasis couponDaycount() {
        return selectedAccrualDaycount();
    }

    @Override
    protected boolean saveBean() {

        try {

            FltSecurityMasterData smd = getFltSecurityBean().getSecurityMasterData();
            if (!fillSecurityMasterData(smd)) {
                return false;
            }

            RefRateIndex index = (RefRateIndex) cfRefIndex.getSelectedItem();
            smd.setProjectionIndex(index);
            smd.setSpread(Converter.toDouble(txtSpread.getText(), false));
            smd.setCouponPm((CouponProjectionMethod) cbProjectiooMethod.getSelectedItem());

            masterDataFacade.getFltSecurityMasterDataDAO().saveOrUpdate(smd);
            return true;
        } catch (Exception ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            return false;
        }
    }

}
