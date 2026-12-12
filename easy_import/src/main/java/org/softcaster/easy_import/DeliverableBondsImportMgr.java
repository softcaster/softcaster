/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_import;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.softcaster.commons.imports.CsvImport;
import org.softcaster.commons.imports.ImportConfig;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.core.data.BondFutureMasterData;
import org.softcaster.core.data.BondFutureMasterDataDAO;
import org.softcaster.core.data.BondFutureProduct;
import org.softcaster.core.data.DeliverableBonds;
import org.softcaster.core.data.FutureProductDAO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Import del paniere consegnabile dei bond future da deliverable_bonds.csv.
 *
 * Formato rigido: separatore ';', punto decimale, date yyyyMMdd. Un file separato da virgole
 * ferma l'import; righe incomplete e numeri con la virgola sono segnalati come errore.
 *
 * Colonne (separatore ';', prima riga di intestazione): [0] codice testata
 * (es. MBTP) [1] ISIN della scadenza del future [2] ultimo giorno di
 * negoziazione (yyyyMMdd) [3] ISIN titolo [4] cedola [5] scadenza titolo
 * (yyyyMMdd) [6] fattore di conversione
 *
 * Le righe sono raggruppate per scadenza (ISIN del future). Le scadenze di
 * testate (future_product) non presenti in anagrafica sono ignorate; la
 * scadenza (BondFutureMasterData) viene creata se manca. Ogni scadenza
 * e' caricata una volta sola (con il paniere, tramite entity graph) e
 * aggiornata in una propria transazione: un errore su una scadenza non blocca
 * l'import delle altre.
 */
@Service("Deliverables")
public class DeliverableBondsImportMgr implements IImportMgr {

    private static final int COL_PRODUCT = 0;
    private static final int COL_FUTURE = 1;
    private static final int COL_EXPIRY = 2;
    private static final int COL_ISIN = 3;
    private static final int COL_COUPON = 4;
    private static final int COL_MATURITY = 5;
    private static final int COL_CF = 6;
    private static final int MIN_COLUMNS = 7;

    /**
     * true: il file contiene il paniere completo, i titoli non presenti nel
     * file vengono rimossi. false: si aggiungono solo i titoli nuovi, quelli
     * esistenti restano invariati.
     */
    private static final boolean REPLACE_BASKET = false;

    /**
     * Mese nella descrizione di una nuova scadenza (es. "Mini BTP 10y future Mar-2027").
     */
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("MMM-yyyy", Locale.ENGLISH);

    private final BondFutureMasterDataDAO bondFutureMasterDataDAO;
    private final FutureProductDAO futureProductDAO;
    private final TransactionTemplate transactionTemplate;

    public DeliverableBondsImportMgr(BondFutureMasterDataDAO bondFutureMasterDataDAO,
            FutureProductDAO futureProductDAO,
            PlatformTransactionManager transactionManager) {
        this.bondFutureMasterDataDAO = bondFutureMasterDataDAO;
        this.futureProductDAO = futureProductDAO;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public void start(IProgressInfo progressInfo) {
        Path path = Paths.get(IMPORT_PATH + "/deliverable_bonds.csv");

        ImportConfig config = new ImportConfig();
        config.setSeparator(';');
        config.setFilePath(path);
        config.setStartData(0);
        config.setCharset(StandardCharsets.UTF_8);

        try {
            CsvImport csvImport = new CsvImport();
            csvImport.startImport(config);
            List<String[]> buffer = csvImport.getBuffer();
            checkSeparator(buffer);

            List<Integer> skippedRows = new ArrayList<>();
            Map<String, List<String[]>> rowsByFuture = groupByFuture(buffer, skippedRows);

            int total = rowsByFuture.size();
            int current = 0;
            List<String> errors = new ArrayList<>();
            if (!skippedRows.isEmpty()) {
                errors.add(skippedRows.size() + " incomplete rows ignored (expected " + MIN_COLUMNS
                        + " fields separated by ';'): rows " + skippedRows);
            }

            for (Map.Entry<String, List<String[]>> entry : rowsByFuture.entrySet()) {
                String futureCode = entry.getKey();
                current++;
                progressInfo.updateProgress("Importing " + futureCode + " (" + current + "/" + total + ")",
                        (int) (current * 100.0 / total));
                try {
                    // una transazione per future: la sessione resta aperta mentre si modifica il paniere
                    transactionTemplate.executeWithoutResult(status
                            -> importFuture(futureCode, entry.getValue()));
                } catch (RuntimeException ex) {
                    String error = futureCode + ": " + ex.getLocalizedMessage();
                    LoggerMgr.logError("Error importing deliverables of " + error);
                    errors.add(error);
                }
            }

            if (errors.isEmpty()) {
                progressInfo.updateProgress("Import terminated successfully", 100);
            } else {
                progressInfo.showError("Import terminated with " + errors.size() + " errors: " + errors);
            }

        } catch (Exception ex) {
            String error = "Error importing deliverable bonds [" + ex.getLocalizedMessage() + "]";
            LoggerMgr.logError(error);
            progressInfo.showError(error);
        } finally {
            terminate();
        }
    }

    @Override
    public void terminate() {
    }

    // ------------------------------------------------------------------------
    // -- Import di un singolo future (eseguito dentro la transazione)
    // ------------------------------------------------------------------------
    private void importFuture(String futureIsin, List<String[]> rows) {
        BondFutureMasterData bfmd = loadOrCreateFuture(futureIsin, rows.get(0));
        if (bfmd == null) {
            return;
        }

        if (REPLACE_BASKET) {
            bfmd.getDeliverables().clear();          // orphanRemoval cancella le righe vecchie
        }

        Set<String> existing = new HashSet<>();
        bfmd.getDeliverables().forEach(d -> existing.add(d.getIsin()));

        for (String[] s : rows) {
            String isin = s[COL_ISIN].trim();
            if (!existing.add(isin)) {
                continue;                                // gia' nel paniere
            }
            DeliverableBonds deliverable = new DeliverableBonds();
            // la FK master_data e' valorizzata da Hibernate tramite il @JoinColumn della scadenza
            deliverable.setIsin(isin);
            deliverable.setBondCf(decodeNumber(s[COL_CF], "conversion factor of " + isin));
            deliverable.setExpirationDate(decodeDate(s[COL_EXPIRY].trim()));
            deliverable.setCouponRate(decodeNumber(s[COL_COUPON], "coupon of " + isin));
            deliverable.setBondMaturity(decodeDate(s[COL_MATURITY].trim()));
            bfmd.getDeliverables().add(deliverable);
            // nessun save esplicito: l'entity e' gestita e le modifiche vengono scritte al commit
        }
    }

    /**
     * Scadenza del future per ISIN; se manca la crea in master_data sotto la
     * testata indicata nella colonna [0]: codice standard (MBTPZ6), ultimo
     * giorno di negoziazione dalla colonna [2], valori di default dalla
     * testata.
     *
     * @return null se la testata non e' in anagrafica (future non gestito)
     */
    private BondFutureMasterData loadOrCreateFuture(String futureIsin, String[] row) {
        BondFutureMasterData existing = bondFutureMasterDataDAO.findByIsin(futureIsin).orElse(null);
        if (existing != null) {
            return existing;
        }

        String productCode = row[COL_PRODUCT].trim();
        BondFutureProduct product = futureProductDAO.findByCode(productCode, BondFutureProduct.class).orElse(null);
        if (product == null) {
            return null;                                 // testata non gestita: si passa alla successiva
        }

        LocalDate lastTrading = decodeDate(row[COL_EXPIRY].trim()).toLocalDate();
        bondFutureMasterDataDAO.findByProductAndContractMonth(product, lastTrading).ifPresent(other -> {
            throw new IllegalStateException("la scadenza " + other.getCode() + " di " + productCode
                    + " esiste gia' con ISIN " + other.getIsin());
        });
        BondFutureMasterData bfmd = BondFutureMasterData.of(product);
        bfmd.setCode(product.contractCode(lastTrading));
        bfmd.setDescription(product.getDescription() + " " + MONTH_FORMAT.format(lastTrading));
        bfmd.setIsin(futureIsin);
        bfmd.setLastTradingLocalDate(lastTrading);
        bfmd.setIssueDate(java.sql.Date.valueOf(LocalDate.now()));
        bfmd.setMaturityDate(java.sql.Date.valueOf(lastTrading));
        return bondFutureMasterDataDAO.saveOrUpdate(bfmd);
    }

    // ------------------------------------------------------------------------
    // -- Helper
    // ------------------------------------------------------------------------
    /**
     * Salta l'intestazione e le righe incomplete, raggruppa per codice future
     * mantenendo l'ordine del file.
     */
    private static Map<String, List<String[]>> groupByFuture(List<String[]> rows, List<Integer> skippedRows) {
        Map<String, List<String[]>> result = new LinkedHashMap<>();
        for (int i = 1; i < rows.size(); i++) {      // riga 0 = intestazione
            String[] s = rows.get(i);
            if (isBlankRow(s)) {
                continue;                                // riga vuota (es. a fine file): non e' un errore
            }
            if (s.length < MIN_COLUMNS || s[COL_FUTURE].isBlank() || s[COL_ISIN].isBlank()) {
                LoggerMgr.logError("deliverable_bonds.csv: riga " + (i + 1) + " incompleta, ignorata");
                skippedRows.add(i + 1);
                continue;
            }
            result.computeIfAbsent(s[COL_FUTURE].trim(), k -> new ArrayList<>()).add(s);
        }
        return result;
    }

    private static boolean isBlankRow(String[] s) {
        for (String field : s) {
            if (field != null && !field.isBlank()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Il file deve essere separato da ';' con il punto decimale. Un'intestazione letta come
     * campo unico che contiene virgole indica un file risalvato con la virgola come separatore
     * (es. da un foglio di calcolo in italiano): l'import si ferma senza caricare nulla.
     */
    private static void checkSeparator(List<String[]> rows) {
        if (rows.isEmpty()) {
            throw new IllegalStateException("deliverable_bonds.csv is empty");
        }
        String[] header = rows.get(0);
        if (header.length < MIN_COLUMNS) {
            throw new IllegalStateException("deliverable_bonds.csv: header has " + header.length
                    + " fields, expected " + MIN_COLUMNS + " separated by ';'"
                    + (String.join("", header).contains(",") ? " (the file looks comma-separated)" : ""));
        }
    }

    /**
     * Numero con il punto decimale (0.9317). La virgola e' rifiutata: con il parser in Locale.US
     * "0,9317" verrebbe letto come 9317 senza errori. Un valore non valido interrompe l'import del
     * future.
     */
    private static double decodeNumber(String value, String what) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty() || v.contains(",")) {
            throw new IllegalArgumentException("invalid " + what + " '" + v + "' (use '.' as decimal separator)");
        }
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("invalid " + what + " '" + v + "'", ex);
        }
    }

    /**
     * Data nel formato yyyyMMdd; un valore non valido interrompe l'import del
     * future.
     */
    private static java.sql.Date decodeDate(String date) {
        try {
            return java.sql.Date.valueOf(LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE));
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("data non valida '" + date + "'", ex);
        }
    }
}
