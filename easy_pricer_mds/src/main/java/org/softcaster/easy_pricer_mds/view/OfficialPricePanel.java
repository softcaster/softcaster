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
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import org.softcaster.commons.ui.ZebraTable;
import org.softcaster.commons.ui.model.FndtTableModel;
import org.softcaster.commons.ui.view.FndtAbstactPanel;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.InstrumentQuoteHist;
import org.softcaster.core.data.InstrumentQuoteHistDAO;
import org.softcaster.easy_pricer_mds.MDSFacade;
import org.softcaster.easy_pricer_mds.bean.OfficialPriceBean;

/**
 * Prezzi ufficiali della data ufficiale: confronto con gli ultimi prezzi e
 * salvataggio (pulsante Save) in instrument_quote_hist, da cui li legge la
 * chiusura di giornata. Refresh rilegge la tabella.
 */
public class OfficialPricePanel extends FndtAbstactPanel {

    private static final String TITLE = "Official Prices";

    private final MDSFacade mDSFacade;
    private final JLabel lblHeader = new JLabel(TITLE, SwingConstants.CENTER);
    private final JTable table = new ZebraTable();

    public OfficialPricePanel(MDSFacade mDSFacade) {
        this.mDSFacade = mDSFacade;
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        setLayout(new BorderLayout(10, 10));
        lblHeader.setFont(new Font("Segoe UI", Font.BOLD, 18));
        lblHeader.setForeground(new Color(50, 50, 50));
        add(lblHeader, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        postInitComponents(table);
    }

    /**
     * Quello che mostra la tabella, letto fuori dal thread grafico.
     */
    private record Content(LocalDate date, List<OfficialPriceBean> rows, int missing) {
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
        show(readContent());
    }

    private Content readContent() {
        // la data puo' essere cambiata dopo l'avvio (chiusura di giornata, modifica a mano)
        mDSFacade.getMarketDataService().refreshOfficialDate();
        LocalDate date = mDSFacade.getMarketDataService().getOfficialDate();
        InstrumentQuoteHistDAO dao = mDSFacade.getInstrumentQuoteHistDAO();
        Map<String, InstrumentQuoteHist> official = new HashMap<>();
        for (InstrumentQuoteHist h : dao.findByPriceDate(date)) {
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
            InstrumentQuoteHist h = official.get(code);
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
        return new Content(date, first, missing.size());
    }

    private static String status(InstrumentQuote quote, InstrumentQuoteHist official, LocalDate date) {
        String exclusion = InstrumentQuoteHistDAO.exclusion(quote, date);
        if (official == null) {
            return exclusion == null ? "To save" : "Missing: " + exclusion;
        }
        // il prezzo ufficiale resta valido anche quando l'ultimo prezzo e' di un giorno dopo
        if (exclusion == null && !official.getBid().equals(quote.getBid())) {
            return "Official, changed since: save again";
        }
        return "Official";
    }

    @SuppressWarnings("unchecked")
    private void show(Content content) {
        ((FndtTableModel<OfficialPriceBean>) table.getModel()).setData(content.rows());
        lblHeader.setText(TITLE + " of " + content.date() + (content.missing() == 0
                ? "" : " - " + content.missing() + " missing for the end of day"));
        autoResizeColumns(table);
    }

    /**
     * Pulsante Save: salva come ufficiali i prezzi della data ufficiale.
     */
    @Override
    public void downloadAction() {
        run("Saving official prices ... Please wait.", true);
    }

    @Override
    public void refreshAction() {
        run("Reading prices ... Please wait.", false);
    }

    private void run(String message, boolean save) {
        final JDialog loadingDialog = createLoadingDialog(message);
        SwingWorker<Content, Void> worker = new SwingWorker<>() {

            private String summary;

            @Override
            protected Content doInBackground() {
                if (save) {
                    mDSFacade.getMarketDataService().refreshOfficialDate();
                    LocalDate date = mDSFacade.getMarketDataService().getOfficialDate();
                    summary = summary(date, mDSFacade.getInstrumentQuoteHistDAO().saveOfficial(date),
                            mDSFacade.getInstrumentQuoteHistDAO().findMissing(date));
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
                    LoggerMgr.logError(e.getLocalizedMessage());
                    JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(OfficialPricePanel.this),
                            "Error: " + e.getLocalizedMessage(), TITLE, JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
        loadingDialog.setVisible(true);
    }

    private static String summary(LocalDate date, InstrumentQuoteHistDAO.SaveResult result, List<String> missing) {
        StringBuilder sb = new StringBuilder("Official prices of ").append(date).append(": ")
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
