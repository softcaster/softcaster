package org.softcaster.easy_pricer_mds.view;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import org.softcaster.commons.ui.DecimalRenderer;
import org.softcaster.commons.ui.ZebraTable;
import org.softcaster.commons.ui.model.FndtTableModel;
import org.softcaster.commons.ui.view.FndtAbstactPanel;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.core.data.MarketQuote;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.easy_pricer_mds.MDSFacade;
import org.softcaster.easy_pricer_mds.bean.RefIndexBean;
import org.softcaster.easy_pricer_mds.bean.RefIndexFixingBean;
import org.softcaster.market_data.core.MarketDataProviderService;

/**
 * Fixing degli indici di riferimento (ref_rate_index), usati dalla chiusura per
 * fissare i periodi a tasso variabile. Come per le curve: Refresh scarica dal
 * provider, Save salva in market_quote, Reload torna ai valori salvati.
 */
public class RefIndexPanel extends FndtAbstactPanel {

    private static final String TITLE = "Reference Indexes";

    private final MDSFacade mDSFacade;
    private final JTable table = new ZebraTable();
    private final JTable fixingTable = new ZebraTable();
    private final JLabel lblFixings = new JLabel(" ");
    // fixing scaricati e non ancora salvati, per id dell'indice
    private final Map<Integer, Map<LocalDate, BigDecimal>> downloaded = new HashMap<>();

    public RefIndexPanel(MDSFacade mDSFacade) {
        this.mDSFacade = mDSFacade;
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        setLayout(new BorderLayout(10, 10));
        JLabel lblHeader = new JLabel(TITLE, SwingConstants.CENTER);
        lblHeader.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblHeader.setForeground(new Color(50, 50, 50));
        add(lblHeader, BorderLayout.NORTH);

        // stesso aspetto della tabella degli indici (initTable la riempirebbe due volte)
        fixingTable.setFillsViewportHeight(true);
        fixingTable.setRowHeight(30);
        fixingTable.setShowGrid(false);
        fixingTable.setIntercellSpacing(new Dimension(0, 0));
        fixingTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        fixingTable.setDefaultRenderer(Double.class, new DecimalRenderer());
        JScrollPane fixingScroll = new JScrollPane(fixingTable);
        lblFixings.setFont(new Font("Segoe UI", Font.BOLD, 12));
        javax.swing.JPanel fixingPanel = new javax.swing.JPanel(new BorderLayout(5, 5));
        fixingPanel.setBackground(Color.WHITE);
        fixingPanel.add(lblFixings, BorderLayout.NORTH);
        fixingPanel.add(fixingScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), fixingPanel);
        split.setResizeWeight(0.3);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);
        postInitComponents(table);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showFixings();
            }
        });
        selectFirst();
    }

    @Override
    protected void fillModelList() {
        table.setModel(new FndtTableModel<>(new RefIndexBean(null, null, List.of())) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                // il tasso della prima riga puo' mancare: il tipo non si ricava dai dati
                return columnIndex == 5 ? Double.class : columnIndex == 6 ? Integer.class : String.class;
            }
        });
        fixingTable.setModel(new FndtTableModel<>(new RefIndexFixingBean(null, null, null)) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 1 ? Double.class : String.class;
            }
        });
        indexModel().setData(readContent());
    }

    @SuppressWarnings("unchecked")
    private FndtTableModel<RefIndexBean> indexModel() {
        return (FndtTableModel<RefIndexBean>) table.getModel();
    }

    @SuppressWarnings("unchecked")
    private FndtTableModel<RefIndexFixingBean> fixingModel() {
        return (FndtTableModel<RefIndexFixingBean>) fixingTable.getModel();
    }

    /**
     * Indici con i fixing salvati e quelli scaricati, dal piu' recente.
     */
    private List<RefIndexBean> readContent() {
        List<RefIndexBean> beans = new ArrayList<>();
        for (RefRateIndex index : mDSFacade.getRefRateIndexDAO().findAll()) {
            Map<LocalDate, BigDecimal> saved = new HashMap<>();
            for (MarketQuote quote : mDSFacade.getMarketQuoteDAO().findQuotes(
                    index.getMarketQuoteDefinition().getMarketQuoteDefinitionId())) {
                saved.put(quote.getBusinessDate(), quote.getPrice());
            }
            Map<LocalDate, BigDecimal> fresh = downloaded.getOrDefault(index.getRefRateIndexId(), Map.of());
            TreeMap<LocalDate, RefIndexFixingBean> fixings = new TreeMap<>(Comparator.reverseOrder());
            saved.forEach((date, rate) -> fixings.put(date, new RefIndexFixingBean(date, rate, fresh.get(date))));
            fresh.forEach((date, rate) -> fixings.putIfAbsent(date, new RefIndexFixingBean(date, null, rate)));
            beans.add(new RefIndexBean(index, mDSFacade.getProviderService().getFixingProvider(index.getCode(), index.getTenor()),
                    new ArrayList<>(fixings.values())));
        }
        return beans;
    }

    /**
     * Aggiorna le tabelle tenendo l'indice selezionato.
     */
    private void show(List<RefIndexBean> beans) {
        RefIndexBean current = selected();
        indexModel().setData(beans);
        autoResizeColumns(table);
        for (int i = 0; current != null && i < beans.size(); i++) {
            if (beans.get(i).getIndex().equals(current.getIndex())) {
                int row = table.convertRowIndexToView(i);
                table.setRowSelectionInterval(row, row);
            }
        }
        if (selected() == null) {
            selectFirst();
        }
        showFixings();
    }

    private void selectFirst() {
        if (table.getRowCount() > 0) {
            table.setRowSelectionInterval(0, 0);
        }
    }

    private RefIndexBean selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : indexModel().getElementAt(table.convertRowIndexToModel(row));
    }

    private void showFixings() {
        RefIndexBean bean = selected();
        lblFixings.setText(bean == null ? " " : "Fixings of " + bean.getIndex().getDescription());
        fixingModel().setData(bean == null ? List.of() : bean.getFixings());
        autoResizeColumns(fixingTable);
    }

    /**
     * Pulsante Refresh: ultimi fixing dal provider, senza salvarli.
     */
    @Override
    public void refreshAction() {
        run("Downloading fixings ... Please wait.", this::downloadFixings);
    }

    /**
     * Pulsante Save.
     */
    @Override
    public void downloadAction() {
        run("Saving fixings ... Please wait.", this::saveFixings);
    }

    /**
     * Pulsante Reload: i fixing scaricati e non salvati si perdono.
     */
    @Override
    public void reloadAction() {
        run("Reading fixings ... Please wait.", () -> {
            downloaded.clear();
            return List.of();
        });
    }

    /**
     * @return problemi da mostrare all'utente; un indice che fallisce non ferma gli altri
     */
    private List<String> downloadFixings() {
        List<String> problems = new ArrayList<>();
        MarketDataProviderService providers = mDSFacade.getProviderService();
        for (RefRateIndex index : mDSFacade.getRefRateIndexDAO().findAll()) {
            if (providers.getFixingProvider(index.getCode(), index.getTenor()) == null) {
                problems.add(index.getDescription() + ": no provider for this index");
                continue;
            }
            try {
                Map<LocalDate, BigDecimal> fixings = providers.getFixings(index.getCode(), index.getTenor());
                if (fixings.isEmpty()) {
                    problems.add(index.getDescription() + ": no fixings from the provider");
                } else {
                    downloaded.put(index.getRefRateIndexId(), fixings);
                }
            } catch (RuntimeException e) {
                LoggerMgr.logError(index.getDescription() + ": " + e);
                problems.add(index.getDescription() + ": " + e.getLocalizedMessage());
            }
        }
        return problems;
    }

    private List<String> saveFixings() {
        for (RefRateIndex index : mDSFacade.getRefRateIndexDAO().findAll()) {
            Map<LocalDate, BigDecimal> fixings = downloaded.get(index.getRefRateIndexId());
            if (fixings != null) {
                mDSFacade.getMarketQuoteDefinitionDAO().saveQuotes(
                        index.getMarketQuoteDefinition().getMarketQuoteDefinitionId(), fixings);
                downloaded.remove(index.getRefRateIndexId());
            }
        }
        return List.of();
    }

    private void run(String message, java.util.function.Supplier<List<String>> action) {
        final JDialog loadingDialog = createLoadingDialog(message);
        SwingWorker<List<RefIndexBean>, Void> worker = new SwingWorker<>() {

            private List<String> problems = List.of();

            @Override
            protected List<RefIndexBean> doInBackground() {
                problems = action.get();
                return readContent();
            }

            @Override
            protected void done() {
                loadingDialog.dispose();
                try {
                    RefIndexPanel.this.show(get());
                    if (!problems.isEmpty()) {
                        showMessage(String.join("\n", problems), JOptionPane.WARNING_MESSAGE);
                    }
                } catch (InterruptedException | ExecutionException e) {
                    LoggerMgr.logError(e.getLocalizedMessage());
                    showMessage("Error: " + e.getLocalizedMessage(), JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
        loadingDialog.setVisible(true);
    }

    private void showMessage(String text, int type) {
        JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(this), text, TITLE, type);
    }

    @Override
    protected void refreshModel(FndtTableModel model) {
        reloadAction();
    }

    @Override
    protected void updateModel(FndtTableModel model) {
    }

    @Override
    protected void initPopUp(JTable table) {
        // sola lettura: i fixing arrivano dal provider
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
    public void filterAction() {
    }
}
