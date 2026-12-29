package org.softcaster.easy_pricer_mds.view;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import org.softcaster.commons.ui.ZebraTable;
import org.softcaster.commons.ui.model.FndtTableModel;
import org.softcaster.commons.ui.view.FndtAbstactPanel;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.easy_pricer_mds.MDSFacade;
import org.softcaster.easy_pricer_mds.bean.ExpiredInstrumentBean;
import org.softcaster.easy_pricer_mds_core.batches.ExpiredInstrumentHelper;
import org.softcaster.easy_pricer_mds_core.batches.ExpiredInstrumentHelper.ExpiredInstrument;

/**
 * Strumenti scaduti prima della data ufficiale: elenco (all'apertura e con
 * Refresh) e cancellazione di quotazioni e anagrafica, dopo conferma. Restano
 * quelli con transazioni; le regole sono in ddl/purge_expired_instruments.sql.
 */
public class ExpiredInstrumentPanel extends FndtAbstactPanel {

    private static final String TITLE = "Expired Instruments";

    private final MDSFacade mDSFacade;
    private final JLabel lblHeader = new JLabel(TITLE, SwingConstants.CENTER);
    private final JTable table = new ZebraTable();
    private final JButton btnDelete = new JButton("Delete expired");
    private List<ExpiredInstrument> instruments = List.of();

    public ExpiredInstrumentPanel(MDSFacade mDSFacade) {
        this.mDSFacade = mDSFacade;
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        setLayout(new BorderLayout(10, 10));
        lblHeader.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblHeader.setForeground(new Color(50, 50, 50));
        add(lblHeader, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        btnDelete.setIcon(new ImageIcon(getClass().getResource("/images/angular/delete_16dp.png")));
        btnDelete.setEnabled(false);
        btnDelete.addActionListener(evt -> deleteAction());
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        south.setOpaque(false);
        south.add(btnDelete);
        add(south, BorderLayout.SOUTH);
        postInitComponents(table);
        // l'elenco si legge quando si apre il pannello, non all'avvio del programma
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent e) {
                SwingUtilities.invokeLater(() -> refreshAction());
            }
        });
    }

    @Override
    protected void fillModelList() {
        table.setModel(new FndtTableModel<>(new ExpiredInstrumentBean(null)) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 4 ? Integer.class : String.class;
            }
        });
    }

    @SuppressWarnings("unchecked")
    private void show(List<ExpiredInstrument> expired) {
        instruments = expired;
        ((FndtTableModel<ExpiredInstrumentBean>) table.getModel()).setData(expired.stream().map(ExpiredInstrumentBean::new).toList());
        int toDelete = ExpiredInstrumentHelper.toDelete(expired).size();
        lblHeader.setText(TITLE + " - " + toDelete + " to delete, " + (expired.size() - toDelete) + " kept");
        btnDelete.setEnabled(toDelete > 0);
        autoResizeColumns(table);
    }

    @Override
    public void refreshAction() {
        run("Checking expired instruments ... Please wait.", false);
    }

    private void deleteAction() {
        List<ExpiredInstrument> toDelete = ExpiredInstrumentHelper.toDelete(instruments);
        Object[] options = {"Delete", "Cancel"};
        int answer = JOptionPane.showOptionDialog(SwingUtilities.getWindowAncestor(this),
                "Delete " + toDelete.size() + " expired instruments and their "
                + toDelete.stream().mapToInt(ExpiredInstrument::quotes).sum() + " quotes?\n"
                + "This cannot be undone: back up the database first.", TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        if (answer == 0) {
            run("Deleting expired instruments ... Please wait.", true);
        }
    }

    private void run(String message, boolean delete) {
        final List<ExpiredInstrument> confirmed = instruments;
        final JDialog loadingDialog = createLoadingDialog(message);
        SwingWorker<List<ExpiredInstrument>, Void> worker = new SwingWorker<>() {

            private List<ExpiredInstrument> deleted;

            @Override
            protected List<ExpiredInstrument> doInBackground() {
                ExpiredInstrumentHelper helper = mDSFacade.getExpiredInstrumentHelper();
                if (delete) {
                    deleted = helper.purge(confirmed);
                }
                return helper.preview();
            }

            @Override
            protected void done() {
                loadingDialog.dispose();
                try {
                    ExpiredInstrumentPanel.this.show(get());
                } catch (InterruptedException | ExecutionException e) {
                    showError(e.getCause() == null ? e : e.getCause());
                }
                if (deleted != null) {
                    LoggerMgr.logInfo("Expired instruments deleted: "
                            + String.join(", ", deleted.stream().map(ExpiredInstrument::code).toList()));
                    JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(ExpiredInstrumentPanel.this),
                            deleted.size() + " expired instruments deleted.\n"
                            + "Refresh the other panels and restart the services to stop showing them.",
                            TITLE, JOptionPane.INFORMATION_MESSAGE);
                }
            }
        };
        worker.execute();
        loadingDialog.setVisible(true);
    }

    private void showError(Throwable e) {
        LoggerMgr.logError(e.getLocalizedMessage());
        JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(this),
                "Error: " + e.getLocalizedMessage(), TITLE, JOptionPane.ERROR_MESSAGE);
    }

    @Override
    protected void refreshModel(FndtTableModel model) {
        refreshAction();
    }

    @Override
    protected void updateModel(FndtTableModel model) {
    }

    @Override
    protected void initPopUp(JTable table) {
        // si cancella tutto l'elenco, non la singola riga
    }

    @Override
    protected void acNewActionPerformed(ActionEvent evt) {
    }

    @Override
    protected void acModActionPerformed(ActionEvent evt) {
    }

    @Override
    protected void acDelActionPerformed(ActionEvent evt) {
    }

    @Override
    public void downloadAction() {
    }

    @Override
    public void filterAction() {
    }
}