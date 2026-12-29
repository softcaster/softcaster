/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds.ui;

import java.awt.Component;
import javax.swing.ImageIcon;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import org.softcaster.commons.ui.model.FndtNode;
import org.softcaster.easy_pricer_mds.AppTreeItem;
import static org.softcaster.easy_pricer_mds.AppTreeItem.AC_DC_BCY_LINK;
import static org.softcaster.easy_pricer_mds.AppTreeItem.BATCH_OFFICIAL_PRICE;
import static org.softcaster.easy_pricer_mds.AppTreeItem.BATCH_VOLATILITY;
import static org.softcaster.easy_pricer_mds.AppTreeItem.BATCH_VOL_IMPORT;
import static org.softcaster.easy_pricer_mds.AppTreeItem.BATCH_ZSPREAD;
import static org.softcaster.easy_pricer_mds.AppTreeItem.BOND_FUTURE;
import static org.softcaster.easy_pricer_mds.AppTreeItem.CMD_FUTURE;
import static org.softcaster.easy_pricer_mds.AppTreeItem.COVERED_WARRANT;
import static org.softcaster.easy_pricer_mds.AppTreeItem.FX_FUTURE;
import static org.softcaster.easy_pricer_mds.AppTreeItem.FX_OPTION;
import static org.softcaster.easy_pricer_mds.AppTreeItem.INDEX_FUTURE;
import static org.softcaster.easy_pricer_mds.AppTreeItem.INDEX_OPTION;
import static org.softcaster.easy_pricer_mds.AppTreeItem.BOND_FUTURE_OPTION;
import static org.softcaster.easy_pricer_mds.AppTreeItem.ISSUER_CURVE_LINK;
import static org.softcaster.easy_pricer_mds.AppTreeItem.MM_FUTURE;

/**
 *
 * @author softc
 */
public class MDSTreeCellRenderer extends DefaultTreeCellRenderer {

    ImageIcon securityIcon = new ImageIcon(getClass().getResource("/images/angular/post_add_16dp.png"));
    ImageIcon forexIcon = new ImageIcon(getClass().getResource("/images/angular/euro_16dp.png"));
    ImageIcon futureIcon = new ImageIcon(getClass().getResource("/images/angular/loyalty_16dp.png"));
    ImageIcon batchIcon = new ImageIcon(getClass().getResource("/images/angular/calendar_today_16dp.png"));
    ImageIcon optionIcon = new ImageIcon(getClass().getResource("/images/angular/subheader_16dp.png"));
    ImageIcon linkIcon = new ImageIcon(getClass().getResource("/images/angular/work_16dp.png"));
    ImageIcon utilIcon = new ImageIcon(getClass().getResource("/images/angular/near_me_16dp.png"));

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value,
            boolean sel, boolean expanded, boolean leaf, int row, boolean hasFocus) {

        // Chiama il super per mantenere lo stile standard (selezione, colori, ecc.)
        super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);

        DefaultMutableTreeNode node = (DefaultMutableTreeNode) value;
        Object userObject = node.getUserObject();

        if (leaf && userObject instanceof FndtNode data) {
            // Verifico il tipo esplicito
            if (data.getType() instanceof AppTreeItem item) {
                // Logica per cambiare l'icona in base al tipo
                switch (item) {
                    case CURR_PAIR ->
                        setIcon(forexIcon);
                    case BOND, EQUITY, FLT_BOND, INDEX ->
                        setIcon(securityIcon);
                    case YC_UPDATE, YC_DEFINE, SC_UPDATE, SC_DEFINE, REF_INDEX, REF_INDEX_DEFINE ->
                        setIcon(forexIcon);
                    case BOND_FUTURE, MM_FUTURE, FX_FUTURE, CMD_FUTURE, INDEX_FUTURE ->
                        setIcon(futureIcon);
                    case INDEX_OPTION, FX_OPTION, COVERED_WARRANT, BOND_FUTURE_OPTION ->
                        setIcon(optionIcon);
                    case BATCH_ZSPREAD, BATCH_VOLATILITY, BATCH_VOL_IMPORT, BATCH_OFFICIAL_PRICE, BATCH_SEC_IMPORT, BATCH_EXPIRED ->
                        setIcon(batchIcon);
                    case ISSUER_CURVE_LINK, AC_DC_BCY_LINK ->
                        setIcon(linkIcon);
                    case TP_CONVERTER ->
                        setIcon(utilIcon);
                    default -> {
                        setIcon(getDefaultLeafIcon()); // Torna al "pallino" o icona di default
                    }
                }
            }
        } else if (!leaf) {
            // Se vuoi mantenere le cartelle standard per i nodi padre
            // puoi non fare nulla o forzare setOpenIcon/setClosedIcon
        }

        return this;
    }

}
