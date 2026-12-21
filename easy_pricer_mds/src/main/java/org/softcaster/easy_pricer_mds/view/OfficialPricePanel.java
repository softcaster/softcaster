package org.softcaster.easy_pricer_mds.view;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import org.softcaster.commons.ui.ZebraTable;
import org.softcaster.commons.ui.model.FndtTableModel;
import org.softcaster.commons.ui.view.FndtAbstactPanel;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.OfficialQuote;
import org.softcaster.core.data.OfficialQuoteDAO;
import org.softcaster.core.data.OfficialYieldCurveItemDAO;
import org.softcaster.core.data.OfficialYieldCurveItemDAO.CurveStatus;
import org.softcaster.easy_pricer_mds.MDSFacade;
import org.softcaster.easy_pricer_mds.bean.OfficialCurveBean;
import org.softcaster.easy_pricer_mds.bean.OfficialPriceBean;

/**
 * Prezzi e curve ufficiali della data ufficiale: confronto con il buffer
 * (instrument_quote, yield_curve_item) e salvataggio (pulsante Save) in
 * official_instrument_quote e official_yield_curve_item, usati dai calcoli intraday e
 * dalla chiusura di giornata. I dati di un altro giorno o senza data entrano
 * solo se l'utente li conferma. Refresh rilegge le tabelle.
 */
public class OfficialPricePanel extends FndtAbstactPanel {

    private static final String TITLE = "Official Prices and Curves";

    private final MDSFacade mDSFacade;
    private final JLabel lblHeader = new JLabel(TITLE, SwingConstants.CENTER);
    private final JTable table = new ZebraTable();
    private final JTable curveTable = new ZebraTable();

    public OfficialPricePanel(MDSFacade mDSFacade) {
        this.mDSFacade = mDSFacade;
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        setLayout(new BorderLayout(10, 10));
        lblHeader.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblHeader.setForeground(new Color(50, 50, 50));
        add(lblHeader, BorderLayout.NORTH);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), new JScrollPane(curveTable));
        split.setResizeWeight(0.7);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);
        // stesso aspetto della tabella dei prezzi (initTable la riempirebbe due volte)
        curveTable.setFillsViewportHeight(true);
        curveTable.setRowHeight(30);
        curveTable.setShowGrid(false);
        curveTable.setIntercellSpacing(new Dimension(0, 0));
        curveTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        postInitComponents(table);
    }

    /**
     * Quello che mostrano le tabelle, letto fuori dal thread grafico.
     */
    private record Content(LocalDate date, List<OfficialPriceBean> rows, List<OfficialCurveBean> curves, int missing) {
    }

    /**
     * Prezzi e curve di un altro giorno o senza data: li conferma l'utente.
     */
    private record ToConfirm(LocalDate date, List<InstrumentQuote> quotes, List<CurveStatus> curves) {

        boolean isEmpty() {
            return quotes.isEmpty() && curves.isEmpty();
        }
    }

    /**
     * Scelta dell'utente: id da salvare con la data ufficiale.
     */
    private record Confirmed(Set<Integer> quotes, Set<Integer> curves) {
    }

    @Override
    protected void fillModelList() {
        FndtTableModel<OfficialPriceBean> model
                = new FndtTableModel<>(new OfficialPriceBean(null, null, null, false, null)) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                // i prezzi della prima riga possono mancare: il tipo non si ricava dai dati
                return columnIndex == 2 || columnIndex == 5 ? Double.class : String.class;
            }
        };
        table.setModel(model);
        curveTable.setModel(new FndtTableModel<>(new OfficialCurveBean(null, null)) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 3 ? Integer.class : String.class;
            }
        });
        show(readContent());
    }

    private Content readContent() {
        // la data puo' essere cambiata dopo l'avvio (chiusura di giornata, modifica a mano)
        mDSFacade.getMarketDataService().refreshOfficialDate();
        LocalDate date = mDSFacade.getMarketDataService().getOfficialDate();
        OfficialQuoteDAO dao = mDSFacade.getOfficialQuoteDAO();
        Map<String, OfficialQuote> official = new HashMap<>();
        for (OfficialQuote h : dao.findByOfficialDate(date)) {
            official.put(h.getCode(), h);
        }
        Set<String> needed = new HashSet<>(dao.findCodesNeeded(date));
        Set<String> missing = new HashSet<>(dao.findMissing(date));

        List<OfficialPriceBean> first = new ArrayList<>();
        List<OfficialPriceBean> others = new ArrayList<>();
        Set<String> quoted = new HashSet<>();
        for (InstrumentQuote quote : mDSFacade.getInstrumentQuoteDAO().findAll()) {
            String code = quote.getCode();
            quoted.add(code);
            OfficialQuote h = official.get(code);
            (missing.contains(code) ? first : others).add(new OfficialPriceBean(code, quote,
                    h == null ? null : h.getBid(), needed.contains(code), status(quote, h, date)));
        }
        for (String code : missing) {
            if (!quoted.contains(code)) {
                first.add(new OfficialPriceBean(code, null, null, true, "Missing: no quote"));
            }
        }
        // in testa quello che blocca la chiusura
        first.addAll(others);

        List<OfficialCurveBean> curves = new ArrayList<>();
        int missingCurves = 0;
        for (CurveStatus status : mDSFacade.getOfficialYieldCurveItemDAO().findStatus(date)) {
            OfficialCurveBean bean = new OfficialCurveBean(status, date);
            if (status.needed() && !status.official()) {
                curves.add(missingCurves++, bean);
            } else {
                curves.add(bean);
            }
        }
        return new Content(date, first, curves, missing.size() + missingCurves);
    }

    private static String status(InstrumentQuote quote, OfficialQuote official, LocalDate date) {
        String exclusion = OfficialQuoteDAO.exclusion(quote, date);
        if (official == null) {
            return exclusion == null ? "To save" : "Missing: " + exclusion;
        }
        // il prezzo ufficiale resta valido anche quando l'ultimo prezzo e' di un giorno dopo
        if (exclusion == null && !official.getBid().equals(quote.getBid())) {
            return "Official, changed since: save again";
        }
        if (!date.equals(official.getPriceDate())) {
            // confermato dall'utente
            return "Official, " + (official.getPriceDate() == null ? "price date unknown" : "price of " + official.getPriceDate());
        }
        return "Official";
    }

    @SuppressWarnings("unchecked")
    private void show(Content content) {
        ((FndtTableModel<OfficialPriceBean>) table.getModel()).setData(content.rows());
        ((FndtTableModel<OfficialCurveBean>) curveTable.getModel()).setData(content.curves());
        lblHeader.setText(TITLE + " of " + content.date() + (content.missing() == 0
                ? "" : " - " + content.missing() + " missing for the end of day"));
        autoResizeColumns(table);
        autoResizeColumns(curveTable);
    }

    /**
     * Pulsante Save: salva come ufficiali prezzi e curve della data ufficiale;
     * per quelli di un altro giorno chiede prima conferma.
     */
    @Override
    public void downloadAction() {
        final ToConfirm toConfirm;
        try {
            toConfirm = findToConfirm();
        } catch (RuntimeException e) {
            showError(e);
            return;
        }
        Confirmed confirmed = toConfirm.isEmpty() ? new Confirmed(Set.of(), Set.of()) : askConfirmation(toConfirm);
        if (confirmed != null) {
            run("Saving official prices and curves ... Please wait.", confirmed);
        }
    }

    @Override
    public void refreshAction() {
        run("Reading prices and curves ... Please wait.", null);
    }

    private ToConfirm findToConfirm() {
        mDSFacade.getMarketDataService().refreshOfficialDate();
        LocalDate date = mDSFacade.getMarketDataService().getOfficialDate();
        return new ToConfirm(date, mDSFacade.getOfficialQuoteDAO().findToConfirm(date),
                mDSFacade.getOfficialYieldCurveItemDAO().findStatus(date).stream().filter(s -> s.toConfirm(date)).toList());
    }

    /**
     * Elenco dei dati di un altro giorno o senza data, nessuno gia' scelto:
     * prima le curve, poi i prezzi, nell'ordine delle due liste.
     */
    private static DefaultTableModel confirmationModel(ToConfirm toConfirm) {
        DefaultTableModel model = new DefaultTableModel(new Object[]{"Save", "Type", "Code", "Provider", "Bid", "Date"}, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 0 ? Boolean.class : columnIndex == 4 ? Double.class : String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 0;
            }
        };
        for (CurveStatus c : toConfirm.curves()) {
            model.addRow(new Object[]{false, "Curve", c.code(), c.provider(), null, describe(c.priceDate())});
        }
        for (InstrumentQuote q : toConfirm.quotes()) {
            model.addRow(new Object[]{false, "Price", q.getCode(), q.getProvider(), q.getBid(), describe(q.getPriceDate())});
        }
        return model;
    }

    private static Confirmed selected(ToConfirm toConfirm, DefaultTableModel model) {
        Set<Integer> quotes = new HashSet<>();
        Set<Integer> curves = new HashSet<>();
        int curveCount = toConfirm.curves().size();
        for (int i = 0; i < model.getRowCount(); i++) {
            if (Boolean.TRUE.equals(model.getValueAt(i, 0))) {
                if (i < curveCount) {
                    curves.add(toConfirm.curves().get(i).id());
                } else {
                    quotes.add(toConfirm.quotes().get(i - curveCount).getIdInstrumentQuote());
                }
            }
        }
        return new Confirmed(quotes, curves);
    }

    /**
     * @return gli id scelti, null se l'utente annulla
     */
    private Confirmed askConfirmation(ToConfirm toConfirm) {
        DefaultTableModel model = confirmationModel(toConfirm);
        JTable list = new ZebraTable();
        list.setModel(model);
        list.putClientProperty("terminateEditOnFocusLost", true);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(640, 360));
        JPanel panel = new JPanel(new BorderLayout(5, 10));
        panel.add(new JLabel("<html>These prices and curves are not of " + toConfirm.date() + ", or their date is unknown.<br>"
                + "Select the ones to save anyway as official of " + toConfirm.date()
                + " (e.g. market holiday); the others are left out.</html>"), BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        Object[] options = {"Save", "Cancel"};
        int answer = JOptionPane.showOptionDialog(SwingUtilities.getWindowAncestor(this), panel, TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        return answer == 0 ? selected(toConfirm, model) : null;
    }

    private static String describe(LocalDate date) {
        return date == null ? "unknown" : date.toString();
    }

    private void showError(Exception e) {
        LoggerMgr.logError(e.getLocalizedMessage());
        JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(this),
                "Error: " + e.getLocalizedMessage(), TITLE, JOptionPane.ERROR_MESSAGE);
    }

    /**
     * @param confirmed salva con le conferme dell'utente; null = solo lettura
     */
    private void run(String message, Confirmed confirmed) {
        final JDialog loadingDialog = createLoadingDialog(message);
        SwingWorker<Content, Void> worker = new SwingWorker<>() {

            private String summary;

            @Override
            protected Content doInBackground() {
                if (confirmed != null) {
                    LocalDate date = mDSFacade.getMarketDataService().getOfficialDate();
                    OfficialQuoteDAO quoteDAO = mDSFacade.getOfficialQuoteDAO();
                    OfficialYieldCurveItemDAO curveDAO = mDSFacade.getOfficialYieldCurveItemDAO();
                    summary = summary("Official prices", date, quoteDAO.saveOfficial(date, confirmed.quotes()), quoteDAO.findMissing(date))
                            + "\n\n" + summary("Official curves", date, curveDAO.saveOfficial(date, confirmed.curves()), curveDAO.findMissing(date));
                }
                return readContent();
            }

            @Override
            protected void done() {
                loadingDialog.dispose();
                try {
                    OfficialPricePanel.this.show(get());
                    if (summary != null) {
                        showSummary(summary);
                    }
                } catch (InterruptedException | ExecutionException e) {
                    showError(e);
                }
            }
        };
        worker.execute();
        loadingDialog.setVisible(true);
    }

    private static String summary(String what, LocalDate date, OfficialQuoteDAO.SaveResult result, List<String> missing) {
        StringBuilder sb = new StringBuilder(what).append(" of ").append(date).append(": ")
                .append(result.saved()).append(" saved, ").append(result.corrected()).append(" corrected, ")
                .append(result.unchanged()).append(" unchanged, ").append(result.excluded().size()).append(" excluded.");
        sb.append(missing.isEmpty() ? "\n\nNothing missing for the end of day."
                : "\n\nMissing for the end of day:\n- " + String.join("\n- ", missing));
        if (!result.excluded().isEmpty()) {
            sb.append("\n\nExcluded:\n- ").append(String.join("\n- ", result.excluded()));
        }
        return sb.toString();
    }

    private void showSummary(String summary) {
        JTextArea text = new JTextArea(summary);
        text.setEditable(false);
        text.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(text);
        scroll.setPreferredSize(new Dimension(560, 360));
        JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(this), scroll, TITLE, JOptionPane.INFORMATION_MESSAGE);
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
        // sola lettura: i prezzi si correggono nei pannelli degli strumenti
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
