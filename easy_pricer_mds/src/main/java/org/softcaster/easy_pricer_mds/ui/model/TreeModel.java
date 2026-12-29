/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds.ui.model;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import org.softcaster.commons.ui.model.FndtNode;
import org.softcaster.easy_pricer_mds.AppTreeItem;

/**
 *
 * @author ep
 */
public class TreeModel {

    public static DefaultTreeModel buildTree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Navigator");

        // Instrument
        DefaultMutableTreeNode instruments = new DefaultMutableTreeNode("Instruments");
        DefaultMutableTreeNode securities = new DefaultMutableTreeNode("Securities");
        // Foglie
        securities.add(new DefaultMutableTreeNode(new FndtNode<>("Bonds", AppTreeItem.BOND)));
        securities.add(new DefaultMutableTreeNode(new FndtNode<>("Flt Bonds", AppTreeItem.FLT_BOND)));
        securities.add(new DefaultMutableTreeNode(new FndtNode<>("Equities", AppTreeItem.EQUITY)));
        securities.add(new DefaultMutableTreeNode(new FndtNode<>("Equity Indices", AppTreeItem.INDEX)));
        instruments.add(securities);

        DefaultMutableTreeNode forex = new DefaultMutableTreeNode("Forex");
        forex.add(new DefaultMutableTreeNode(new FndtNode<>("Curr.Pairs", AppTreeItem.CURR_PAIR)));
        instruments.add(forex);

        DefaultMutableTreeNode derivatives = new DefaultMutableTreeNode("Derivatives");
        DefaultMutableTreeNode futures = new DefaultMutableTreeNode("Futures");
        futures.add(new DefaultMutableTreeNode(new FndtNode<>("Bond Futures", AppTreeItem.BOND_FUTURE)));
        futures.add(new DefaultMutableTreeNode(new FndtNode<>("MM Futures", AppTreeItem.MM_FUTURE)));
        futures.add(new DefaultMutableTreeNode(new FndtNode<>("Fx Futures", AppTreeItem.FX_FUTURE)));
        futures.add(new DefaultMutableTreeNode(new FndtNode<>("Cmd Futures", AppTreeItem.CMD_FUTURE)));
        futures.add(new DefaultMutableTreeNode(new FndtNode<>("Index Futures", AppTreeItem.INDEX_FUTURE)));
        derivatives.add(futures);

        DefaultMutableTreeNode options = new DefaultMutableTreeNode("Options");
        options.add(new DefaultMutableTreeNode(new FndtNode<>("Fx Options", AppTreeItem.FX_OPTION)));
        options.add(new DefaultMutableTreeNode(new FndtNode<>("Index Options", AppTreeItem.INDEX_OPTION)));
        options.add(new DefaultMutableTreeNode(new FndtNode<>("Bond Future Options", AppTreeItem.BOND_FUTURE_OPTION)));
        options.add(new DefaultMutableTreeNode(new FndtNode<>("Covered Warrants", AppTreeItem.COVERED_WARRANT)));
        derivatives.add(options);
        instruments.add(derivatives);
        root.add(instruments);

        // Curve e indici di riferimento
        DefaultMutableTreeNode ratesAndCurves = new DefaultMutableTreeNode("Indexes and Curves");
        DefaultMutableTreeNode ycurves = new DefaultMutableTreeNode("Yield Curves");
        ycurves.add(new DefaultMutableTreeNode(new FndtNode<>("Rates", AppTreeItem.YC_UPDATE)));
        ycurves.add(new DefaultMutableTreeNode(new FndtNode<>("Master Data", AppTreeItem.YC_DEFINE)));
        ratesAndCurves.add(ycurves);
        DefaultMutableTreeNode scurves = new DefaultMutableTreeNode("Spreaded Curves");
        scurves.add(new DefaultMutableTreeNode(new FndtNode<>("Rates", AppTreeItem.SC_UPDATE)));
        scurves.add(new DefaultMutableTreeNode(new FndtNode<>("Master Data", AppTreeItem.SC_DEFINE)));
        ratesAndCurves.add(scurves);
        DefaultMutableTreeNode indexes = new DefaultMutableTreeNode("Reference Indexes");
        indexes.add(new DefaultMutableTreeNode(new FndtNode<>("Rates", AppTreeItem.REF_INDEX)));
        indexes.add(new DefaultMutableTreeNode(new FndtNode<>("Master Data", AppTreeItem.REF_INDEX_DEFINE)));
        ratesAndCurves.add(indexes);
        root.add(ratesAndCurves);

        // Batches
        DefaultMutableTreeNode batches = new DefaultMutableTreeNode("Batches");
        batches.add(new DefaultMutableTreeNode(new FndtNode<>("ZSpreads Update", AppTreeItem.BATCH_ZSPREAD)));
        //batches.add(new DefaultMutableTreeNode(new FndtNode<>("Vol. File Import", AppTreeItem.BATCH_VOL_IMPORT)));
        batches.add(new DefaultMutableTreeNode(new FndtNode<>("Securities Quotes Import", AppTreeItem.BATCH_SEC_IMPORT)));
        batches.add(new DefaultMutableTreeNode(new FndtNode<>("Volatilities Update", AppTreeItem.BATCH_VOLATILITY)));
        batches.add(new DefaultMutableTreeNode(new FndtNode<>("Official Quotes", AppTreeItem.BATCH_OFFICIAL_PRICE)));
        batches.add(new DefaultMutableTreeNode(new FndtNode<>("Expired Instruments", AppTreeItem.BATCH_EXPIRED)));
        root.add(batches);

        // Links
        DefaultMutableTreeNode links = new DefaultMutableTreeNode("Links");
        links.add(new DefaultMutableTreeNode(new FndtNode<>("Issuer Link", AppTreeItem.ISSUER_CURVE_LINK)));
        links.add(new DefaultMutableTreeNode(new FndtNode<>("Asset Class Link", AppTreeItem.AC_DC_BCY_LINK)));
        root.add(links);

        // Utilities
        DefaultMutableTreeNode utilities = new DefaultMutableTreeNode("Utilities");
        utilities.add(new DefaultMutableTreeNode(new FndtNode<>("Treasury Price Converter", AppTreeItem.TP_CONVERTER)));
        root.add(utilities);

        DefaultTreeModel model = new DefaultTreeModel(root);
        return model;
    }
}
