/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_mds_core.batches;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.softcaster.commons.imports.CsvImport;
import org.softcaster.commons.imports.ImportConfig;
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

    private void importFromSimpletoolsForInvestor(Path file) {
        throw new UnsupportedOperationException("Not supported yet.");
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

        for (int i = 0; i < buffer.size(); i++) {      // riga 0 = intestazione
            String[] s = buffer.get(i);
            InstrumentQuote instrumentQuote = getInstrumentQuote(Utils.cusipToIsin(s[0]));
            if (instrumentQuote != null) {
                System.out.println(instrumentQuote.getCode() + ":" + s[7]);
            }
        }

    }
}
