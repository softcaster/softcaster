/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_incubator;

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

public class EurirsScraper {

    private static final String URL
            = "https://www.teleborsa.it/Quotazioni/Tassi/Eurirs";

    private static final DateTimeFormatter DATE_FORMAT
            = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private static final Pattern TENOR_PATTERN
            = Pattern.compile("(\\d+)\\s+(?:anno|anni|mesi)");

    public record EurirsRate(
            String description,
            Map<LocalDate, BigDecimal> values) {

    }

    public static int extractTenor(String description) {

        Matcher matcher = TENOR_PATTERN.matcher(description);

        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }

        throw new IllegalArgumentException(
                "Tenor non riconosciuto: " + description
        );
    }

    public static List<EurirsRate> download() throws IOException {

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

    public static void main(String[] args) throws IOException {

        List<EurirsRate> rates = download();

        for (EurirsRate rate : rates) {

            System.out.println("Years: " + extractTenor(rate.description()));

            rate.values().forEach((date, value)
                    -> System.out.println("  " + date + " = " + value)
            );
        }
    }
}
