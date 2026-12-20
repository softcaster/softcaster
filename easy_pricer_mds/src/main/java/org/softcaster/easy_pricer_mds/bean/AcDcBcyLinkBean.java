/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds.bean;

import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.core.data.AcDcBcyLink;
import org.softcaster.core.data.AssetClass;
import org.softcaster.core.data.Currency;
import org.softcaster.core.data.SpreadCurveEntity;
import org.softcaster.core.data.YieldCurveEntity;
import org.softcaster.easy_pricer_mds.MDSFacade;

/**
 *
 * @author softc
 */
public class AcDcBcyLinkBean implements IFndtModel {

    private final AcDcBcyLink acDcBcyLink;
    private final MDSFacade mDSFacade;

    public AcDcBcyLinkBean(AcDcBcyLink acDcBcyLink, MDSFacade mDSFacade) {
        this.acDcBcyLink = acDcBcyLink;
        this.mDSFacade = mDSFacade;
    }

    @Override
    public Object getValueAt(int columnIndex) {
        return switch (columnIndex) {
            case 0 ->
                getAssetClassCode();
            case 1 ->
                getCurrencyCode();
            case 2 ->
                getAcDcBcyLink().getCurveRole().getCode();
            case 3 ->
                getYieldCurveCode();
            case 4 ->
                getSpreadCurveCode();
            default ->
                null;
        };
    }

    @Override
    public String[] getColumnNames() {
        return new String[]{"Asset Class", "Currency", "Curve Role", "Yield Curve", "Spread Curve"};
    }

    public AssetClass getAssetClass() {
        return mDSFacade.getAssetClassDAO().findByIdAssetClass(getAcDcBcyLink().getAssetClass());
    }

    public String getAssetClassCode() {
        AssetClass assetClass = getAssetClass();
        if (assetClass != null) {
            return assetClass.getCode() + "-" + assetClass.getDescription();
        } else {
            return "";
        }
    }

    public Currency getCurrency() {
        return mDSFacade.getCurrencyDAO().findByIdCurrency(getAcDcBcyLink().getCurrency());
    }

    public String getCurrencyCode() {
        Currency currency = getCurrency();
        if (currency != null) {
            return currency.getIsoCode();
        } else {
            return "";
        }
    }

    public String getYieldCurveCode() {
        YieldCurveEntity yieldCurveEntity = getYieldCurve();
        if (yieldCurveEntity != null) {
            return yieldCurveEntity.getCode();
        } else {
            return "";
        }
    }

    public YieldCurveEntity getYieldCurve() {
        return mDSFacade.getYieldCurveDAO().findByIdYieldCurve(getAcDcBcyLink().getYieldCurve());
    }

    public String getSpreadCurveCode() {
        SpreadCurveEntity spreadCurveEntity = getSpreadCurve();
        if (spreadCurveEntity != null) {
            return spreadCurveEntity.getCode();
        } else {
            return "";
        }
    }

    public SpreadCurveEntity getSpreadCurve() {
        return mDSFacade.getSpreadCurveDAO().findByIdWithBase(getAcDcBcyLink().getSpreadCurve());
    }

    /**
     * @return the acDcBcyLink
     */
    public AcDcBcyLink getAcDcBcyLink() {
        return acDcBcyLink;
    }
}
