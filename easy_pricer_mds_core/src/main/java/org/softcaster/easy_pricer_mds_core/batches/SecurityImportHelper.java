/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core.batches;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.softcaster.commons.imports.CsvImport;
import org.softcaster.commons.imports.ImportConfig;
import org.softcaster.commons.utils.Converter;
import org.softcaster.core.data.InstrumentQuote;
import org.softcaster.core.data.InstrumentQuoteDAO;
import org.softcaster.market_data.core.Utils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service("securityImportHelper")
public class SecurityImportHelper {

    @Autowired
    private InstrumentQuoteDAO instrumentQuoteDAO;

    public void importFile(Path file, String countryCode) throws Exception {
        switch (countryCode) {
            case "IT" ->
                importFromSimpletoolsForInvestor(file);
            case "US" ->
                importFromFedInvest(file);
            default ->
                throw new UnsupportedOperationException("Country not supported");
        }

    }

    private InstrumentQuote getInstrumentQuote(String code) {

        InstrumentQuote instrumentQuote = instrumentQuoteDAO.findByMasterDataCode(code);
        return instrumentQuote;
    }

    private InstrumentQuote saveInstrumentQuote(InstrumentQuote iq) {
        InstrumentQuote instrumentQuote = instrumentQuoteDAO.saveOrUpdate(iq);
        return instrumentQuote;
    }

    private LocalDate getReferenceDate(Path file) {
        String path = file.toString();
        Pattern pattern = Pattern.compile("(\\d{8})\\.csv$", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(path);

        if (matcher.find()) {
            LocalDate date = LocalDate.parse(
                    matcher.group(1),
                    DateTimeFormatter.ofPattern("yyyyMMdd")
            );
            return date;
        } else {
            return null;
        }
    }

    private void importFromSimpletoolsForInvestor(Path file) throws Exception {
        ImportConfig config = new ImportConfig();
        config.setSeparator(';');
        config.setFilePath(file);
        config.setStartData(0);
        config.setCharset(StandardCharsets.UTF_8);

        CsvImport csvImport = new CsvImport();
        csvImport.startImport(config);
        List<String[]> buffer = csvImport.getBuffer();
        if (buffer == null || buffer.isEmpty()) {
            return;
        }

        // Ricavo data dal nome del file
        LocalDate referenceDate = getReferenceDate(file);
        System.out.println(referenceDate);

        for (int i = 1; i < buffer.size(); i++) {      // riga 0 = intestazione
            String[] s = buffer.get(i);
            if (s[0] != null && s[0].startsWith("IT")) {
                InstrumentQuote instrumentQuote = getInstrumentQuote(s[0]);
                if (instrumentQuote != null) {
                    String strValue = s[13].replace(',', '.');
                    instrumentQuote.setAsk(Converter.toDouble(strValue, false));
                    instrumentQuote.setBid(Converter.toDouble(strValue, false));
                    instrumentQuote.setPriceDate(referenceDate);
                    saveInstrumentQuote(instrumentQuote);
                }
            }
        }
    }

    private void importFromFedInvest(Path file) throws Exception {
        ImportConfig config = new ImportConfig();
        config.setSeparator(',');
        config.setFilePath(file);
        config.setStartData(0);
        config.setCharset(StandardCharsets.UTF_8);

        CsvImport csvImport = new CsvImport();
        csvImport.startImport(config);
        List<String[]> buffer = csvImport.getBuffer();
        if (buffer == null || buffer.isEmpty()) {
            return;
        }

        // Ricavo data dal nome del file
        LocalDate referenceDate = getReferenceDate(file);
        System.out.println(referenceDate);

        for (int i = 0; i < buffer.size(); i++) {
            String[] s = buffer.get(i);
            InstrumentQuote instrumentQuote = getInstrumentQuote(Utils.cusipToIsin(s[0]));
            if (instrumentQuote != null) {
                instrumentQuote.setAsk(Converter.toDouble(s[7], false));
                instrumentQuote.setBid(Converter.toDouble(s[7], false));
                instrumentQuote.setPriceDate(referenceDate);
                saveInstrumentQuote(instrumentQuote);
            }
        }
    }
}
