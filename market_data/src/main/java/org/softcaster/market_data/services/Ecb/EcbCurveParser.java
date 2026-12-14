/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.Ecb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

public class EcbCurveParser {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // Regex 1: Identifica gli anni interi (es: "Yield curve spot rate, 10-year maturity")
    private final Pattern regexAnniInteri = Pattern.compile(
            "^Yield curve spot rate, \\d+-year maturity$"
    );

    // Regex 2: Identifica i mesi brevi puri (es: "Yield curve spot rate, 3-month maturity")
    private final Pattern regexMesiPuri = Pattern.compile(
            "^Yield curve spot rate, \\d+-month maturity$"
    );

    /**
     * Tasso di una scadenza e giorno della rilevazione (TIME_PERIOD).
     */
    public record EcbPoint(double rate, java.time.LocalDate date) {
    }

    /**
     * Parsa il JSON della BCE e restituisce una mappa filtrata solo con anni
     * interi e mesi puri.
     * @param fullJsonFromEcb
     * @return
     */
    public Map<String, EcbPoint> parseAndFilterCurve(String fullJsonFromEcb) {
        Map<String, EcbPoint> filteredCurve = new LinkedHashMap<>();

        try {
            JsonNode root = objectMapper.readTree(fullJsonFromEcb);
            // giorni delle osservazioni (TIME_PERIOD, es. 2026-12-11): la chiave dell'osservazione e' l'indice
            JsonNode periods = root.path("structure").path("dimensions").path("observation").path(0).path("values");

            // 1. Recupera il dizionario dei metadati delle scadenze
            JsonNode valuesNode = root.path("structure")
                    .path("dimensions")
                    .path("series")
                    .get(6)
                    .path("values");

            // 2. Entra nel blocco dei dati reali
            JsonNode seriesNode = root.path("dataSets").get(0).path("series");

            var fields = seriesNode.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                String key = field.getKey(); // Es: "0:0:0:0:0:0:6"
                JsonNode content = field.getValue();

                // Estrae l'indice posizionale della scadenza
                String[] parts = key.split(":");
                int maturityIndex = Integer.parseInt(parts[parts.length - 1]);

                if (maturityIndex < valuesNode.size()) {
                    String maturityName = valuesNode.get(maturityIndex).path("name").asText().trim();

                    // APPLICAZIONE DEI FILTRI:
                    // Deve essere uno "spot rate" ed essere un ANNO INTERO oppure un MESE PURO
                    boolean isAnnoIntero = regexAnniInteri.matcher(maturityName).matches();
                    boolean isMesePuro = regexMesiPuri.matcher(maturityName).matches();

                    if (isAnnoIntero || isMesePuro) {
                        // Preleva il valore del tasso percentuale
                        JsonNode observations = content.path("observations");
                        if (observations.size() > 0) {
                            var obs = observations.fields().next();
                            double yieldValue = obs.getValue().get(0).asDouble();
                            java.time.LocalDate date = null;
                            try {
                                String period = periods.path(Integer.parseInt(obs.getKey())).path("id").asText("");
                                date = period.length() >= 10 ? java.time.LocalDate.parse(period.substring(0, 10)) : null;
                            } catch (RuntimeException e) {
                                date = null; // data non leggibile: nessun controllo
                            }

                            // Formatta la chiave in modo più leggibile (opzionale, es: "10-year maturity")
                            String cleanKey = maturityName.replace("Yield curve spot rate, ", "");

                            filteredCurve.put(cleanKey, new EcbPoint(yieldValue, date));
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Errore nel parsing filtrato: " + e.getMessage());
        }

        return filteredCurve;
    }
}
