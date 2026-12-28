/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.easy_pricer_incubator.euribor;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

public class EuriborScraper {

    private static final String URL = "https://www.euribor-rates.eu/en/current-euribor-rates/2/euribor-rate-3-months/";
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static Map<LocalDate, BigDecimal> fetchCurrentRates() throws IOException {
        Document doc = Jsoup.connect(URL)
                .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .header("Accept-Language", "en-US,en;q=0.9")
                .timeout(10_000)
                .get();

        // Isola esclusivamente la card "By day / Current rate"
        Element currentRateCard = doc.selectFirst(".card:has(.card-header:contains(Current rate))");
        if (currentRateCard == null) {
            throw new IllegalStateException("Sezione 'Current rate' non trovata nella pagina");
        }

        // LinkedHashMap mantiene l'ordine cronologico inverso della tabella
        Map<LocalDate, BigDecimal> rates = new LinkedHashMap<>();

        Elements rows = currentRateCard.select(".card-body table tbody tr");
        for (Element row : rows) {
            Elements cols = row.select("td");
            if (cols.size() < 2) {
                continue;
            }

            LocalDate date = LocalDate.parse(cols.get(0).text().trim(), DATE_FORMATTER);

            String rawRate = cols.get(1).text()
                    .replace("%", "")
                    .replace(",", ".")
                    .replace("\u00A0", "") // rimuove eventuali spazi non-breaking (&nbsp;)
                    .trim();

            rates.put(date, new BigDecimal(rawRate));
        }

        return rates;
    }

    public static void main(String[] args) {
        try {
            Map<LocalDate, BigDecimal> rates = fetchCurrentRates();
            rates.forEach((date, rate) -> System.out.println(date + " -> " + rate));
        } catch (IOException e) {
            System.err.println("Errore di connessione: " + e.getMessage());
        }
    }
}
