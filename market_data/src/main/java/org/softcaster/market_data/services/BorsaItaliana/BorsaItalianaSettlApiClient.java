/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.BorsaItaliana;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

record ReferenceData(
        double referencePrice,
        LocalDate referenceDate) {

}

public class BorsaItalianaSettlApiClient {

    private final String endpointTemplate = "https://www.borsaitaliana.it/borsa/obbligazioni/mot/btp/scheda/";
    private final String referer = "-MOTX.html?lang=it";
    private static final DateTimeFormatter DATE_FORMAT
            = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public BorsaItalianaSettlApiClient() {

    }

    public Node getQuote(String symbol, Market market) {
        try {
            String url = endpointTemplate + symbol + referer;
            Document doc = Jsoup.connect(url)
                    .userAgent("Mozilla/5.0")
                    .timeout(15000)
                    .get();
            ReferenceData data = extract(doc.html());
            Node node = new Node(symbol,
                    null,
                    null, // DaycountBasis
                    null, // Compounding
                    null, // CurveNodeType
                    new Data(data.referencePrice(), data.referencePrice(), data.referenceDate(), null));

            return node;
        } catch (Exception ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            return null;
        }
    }

    private ReferenceData extract(String html) {

        Document doc = Jsoup.parse(html);

        BigDecimal price = null;
        LocalDate date = null;

        Elements rows = doc.select("table.m-table tbody tr");
        for (Element row : rows) {
            Elements cells = row.select("td");

            if (cells.size() < 2) {
                continue;
            }

            String label = cells.get(0).text().trim();
            String value = cells.get(1).text().trim();

            if (label.equalsIgnoreCase("Prezzo di riferimento")) {

                price = new BigDecimal(
                        value.replace(".", "").replace(",", ".")
                );
            }

            if (label.equalsIgnoreCase("Data di riferimento")) {
                date = LocalDate.parse(value, DATE_FORMAT);
            }
        }

        if (price == null || date == null) {
            throw new IllegalStateException(
                    "Prezzo o data di riferimento non trovati"
            );
        }

        return new ReferenceData(price.doubleValue(), date);
    }
}
