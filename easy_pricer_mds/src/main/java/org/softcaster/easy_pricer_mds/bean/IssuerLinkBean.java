/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds.bean;

import org.softcaster.commons.ui.model.IFndtModel;
import org.softcaster.core.data.Currency;
import org.softcaster.core.data.Issuer;
import org.softcaster.core.data.IssuerCurveLink;
import org.softcaster.core.data.SpreadCurveEntity;
import org.softcaster.core.data.YieldCurveEntity;
import org.softcaster.easy_pricer_mds.MDSFacade;

/**
 *
 * @author softc
 */
public class IssuerLinkBean implements IFndtModel {

    private final IssuerCurveLink issuerCurveLink;
    private final MDSFacade mDSFacade;

    public IssuerLinkBean(IssuerCurveLink issuerCurveLink, MDSFacade mDSFacade) {
        this.issuerCurveLink = issuerCurveLink;
        this.mDSFacade = mDSFacade;
    }

    /**
     * @return the issuerCurveLink
     */
    public IssuerCurveLink getIssuerCurveLink() {
        return issuerCurveLink;
    }

     
    @Override
    public Object getValueAt(int columnIndex) {
        return switch (columnIndex) {
            case 0 ->
                getIssuerCode();
            case 1 ->
                getCurrencyCode();
            case 2 ->
                getIssuerCurveLink().getCurveRole().getCode();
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
        return new String[]{"Issuer", "Currency", "Curve Role", "Yield Curve", "Spread Curve"};
    }

    public Issuer getIssuer() {
        return mDSFacade.getIssuerDAO().findByIdIssuer(getIssuerCurveLink().getIssuer());
    }
    private String getIssuerCode() {
        Issuer issuer = mDSFacade.getIssuerDAO().findByIdIssuer(getIssuerCurveLink().getIssuer());
        if (issuer != null) {
            return issuer.getShortIssuerName();
        } else {
            return "";
        }
    }

    public Currency getCurrency() {
        return mDSFacade.getCurrencyDAO().findByIdCurrency(getIssuerCurveLink().getCurrency());
    }
    private String getCurrencyCode() {
        Currency currency = mDSFacade.getCurrencyDAO().findByIdCurrency(getIssuerCurveLink().getCurrency());
        if (currency != null) {
            return currency.getIsoCode();
        } else {
            return "";
        }
    }

    private String getYieldCurveCode() {
        YieldCurveEntity yieldCurveEntity = mDSFacade.getYieldCurveDAO().findByIdYieldCurve(getIssuerCurveLink().getYieldCurve());
        if (yieldCurveEntity != null) {
            return yieldCurveEntity.getCode();
        } else {
            return "";
        }
    }
    public YieldCurveEntity getYieldCurve() {
        return mDSFacade.getYieldCurveDAO().findByIdYieldCurve(getIssuerCurveLink().getYieldCurve());
    }

    public SpreadCurveEntity getSpreadCurve() {
        return mDSFacade.getSpreadCurveDAO().findByIdWithBase(getIssuerCurveLink().getSpreadCurve());
    }
    private String getSpreadCurveCode() {
        SpreadCurveEntity spreadCurveEntity = mDSFacade.getSpreadCurveDAO().findByIdWithBase(getIssuerCurveLink().getSpreadCurve());
        if (spreadCurveEntity != null) {
            return spreadCurveEntity.getCode();
        } else {
            return "";
        }
    }
}
