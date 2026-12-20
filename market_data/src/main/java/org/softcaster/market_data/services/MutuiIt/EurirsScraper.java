/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.MutuiIt;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.Node;

record EurirsRate(
        String description,
        Map<LocalDate, BigDecimal> values) {

}

public class EurirsScraper {

    private static final String URL
            = "https://www.teleborsa.it/Quotazioni/Tassi/Eurirs";

    private static final DateTimeFormatter DATE_FORMAT
            = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private static final Pattern TENOR_PATTERN
            = Pattern.compile("(\\d+)\\s+(?:anno|anni)");

    private static final Pattern MONTHS_PATTERN
            = Pattern.compile("\\d+\\s+(?:mese|mesi)");

    private long extractTenor(String description) {

        Matcher matcher = TENOR_PATTERN.matcher(description);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }

        throw new IllegalArgumentException(
                "Tenor non riconosciuto: " + description
        );
    }

    private List<EurirsRate> download() throws IOException {

        Document doc = Jsoup.connect(URL)
                .userAgent("Mozilla/5.0")
                .timeout(15000)
                .get();

        // Individua la tabella Eurirs
        Element table = doc.selectFirst(
                "div#ctl00_phContents_pnlRates table"
        );

        if (table == null) {
            throw new IOException("Tabella Eurirs non trovata");
        }

        // Estrae le date dalla prima riga
        Elements headers = table.select("tr.table-primary th");

        List<LocalDate> dates = new ArrayList<>();

        for (int i = 1; i < headers.size(); i++) {
            String dateText = headers.get(i).text().trim();
            dates.add(LocalDate.parse(dateText, DATE_FORMAT));
        }

        List<EurirsRate> result = new ArrayList<>();

        // Scorre le righe dei tassi
        for (Element row : table.select("tr.row")) {

            Elements cells = row.select("td");

            if (cells.size() < 2) {
                continue;
            }

            // Intestazione della riga
            String description = cells.get(0).text().trim();

            // "18 mesi": la curva accetta solo swap ad anni interi
            if (MONTHS_PATTERN.matcher(description).find()) {
                continue;
            }

            Map<LocalDate, BigDecimal> values
                    = new LinkedHashMap<>();

            // Valori numerici
            for (int i = 1; i < cells.size(); i++) {

                String text = cells.get(i).text()
                        .replace("%", "")
                        .trim();

                BigDecimal value = null;

                if (!text.isEmpty() && !text.equals("-")) {
                    value = new BigDecimal(
                            text.replace(",", ".")
                    );
                }

                values.put(dates.get(i - 1), value);
            }

            result.add(new EurirsRate(description, values));
        }

        return result;
    }

    private Node getNode(String symbol, BigDecimal value, LocalDate date) {
        if (value != null) {
            Node node = new Node(
                    symbol,
                    new Offset(extractTenor(symbol), OffsetType.YEARS),
                    DaycountBasis.EUR_30_360,
                    Compounding.COMPOUNDED,
                    CurveNodeType.SWAP,
                    new Data(value.doubleValue() / 100., value.doubleValue() / 100., date, null));

            return node;
        } else {
            return null;
        }
    }

    public List<Node> getRates(String curveId, LocalDate referenceDate) {

        List<Node> nodes = new ArrayList<>();
        try {
            List<EurirsRate> rates = download();
            if (rates != null && !rates.isEmpty()) {
                for (EurirsRate rate : rates) {
                    rate.values().forEach((date, value) -> {
                        if (date.equals(referenceDate)) {
                            Node node = getNode(rate.description(), value, date);
                            if (node != null) {
                                nodes.add(node);
                            }
                        }
                    });
                }
            }
        } catch (IOException ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
        }

        return nodes;
    }
}
