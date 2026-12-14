package org.softcaster.market_data.services.FedInvest;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.market_data.core.Data;

/**
 * Prezzi dei titoli del Tesoro USA da FedInvest (Bureau of the Fiscal
 * Service, treasurydirect.gov), pagina Historical Prices.
 *
 * Per ogni giorno FedInvest pubblica Buy e Sell, rilevati durante la
 * giornata, e End of Day, il prezzo di chiusura, che compare solo dopo (il
 * giorno lavorativo successivo). Si usa la chiusura, piu' vicina al
 * settlement dei future CME: del giorno richiesto (data ufficiale), mai di
 * un altro; senza giorno, dell'ultimo che ce l'ha (e per un titolo senza
 * chiusura la media di Buy e Sell dello stesso giorno).
 *
 * Download in due passi: GET della pagina per il cookie di sessione e il
 * token _csrf del form, POST del form con la data e fileType=csv. Il file:
 * CUSIP, tipo, cedola (decimale), scadenza MM/DD/YYYY, data di call, Buy,
 * Sell, End of Day, senza intestazione.
 *
 * La tabella del giorno si tiene in memoria per CACHE_TTL: il provider si
 * crea per ogni titolo, il file e' uno solo per tutti.
 */
public class FedInvestClient {

    private static final String BASE_URL = "https://www.treasurydirect.gov/GA-FI/FedInvest";
    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    // giorni di calendario all'indietro per trovare una chiusura (fine settimana e festivi)
    private static final int MAX_DAYS_BACK = 7;
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    /**
     * Prezzi di un titolo in un giorno.
     */
    record Row(String cusip, double buy, double sell, double endOfDay) {
    }

    /**
     * Prezzi di tutti i titoli di un giorno, per CUSIP.
     */
    record Table(LocalDate date, Map<String, Row> rows) {
    }

    private static Table cached;
    private static Instant cachedAt;
    // tabelle dei giorni richiesti, per data: scaricate una volta per CACHE_TTL
    private static final Map<LocalDate, Table> BY_DATE = new HashMap<>();
    private static final Map<LocalDate, Instant> BY_DATE_AT = new HashMap<>();

    /**
     * Prezzo del titolo: ISIN (US + CUSIP + cifra di controllo) o CUSIP.
     *
     * @param ticker ISIN o CUSIP
     * @param referenceDate giorno della chiusura; null = ultimo giorno che ce l'ha
     * @return prezzo con la data a cui si riferisce, null se il titolo non
     * c'e' o, con referenceDate, se la chiusura di quel giorno non e' ancora
     * pubblicata (mai prezzi di un altro giorno o di giornata)
     */
    Data getQuote(String ticker, LocalDate referenceDate) {
        String cusip = cusip(ticker);
        Table table = referenceDate == null ? latestClose() : tableOf(referenceDate);
        if (table == null) {
            return null;
        }
        Row row = table.rows().get(cusip);
        if (row == null) {
            return null;
        }
        if (row.endOfDay() > 0) {
            return new Data(row.endOfDay(), row.endOfDay(), table.date(), null);
        }
        if (referenceDate != null) {
            LoggerMgr.logError("FedInvest " + ticker + ": no end of day price for " + referenceDate + " yet");
            return null;
        }
        // ultimo giorno con la chiusura, ma non per questo titolo: Buy/Sell dello stesso giorno
        double price = row.buy() > 0 && row.sell() > 0 ? (row.buy() + row.sell()) / 2. : Math.max(row.buy(), row.sell());
        return price > 0 ? new Data(price, price, table.date(), null) : null;
    }

    /**
     * Tabella di un giorno preciso; in memoria per CACHE_TTL.
     */
    static synchronized Table tableOf(LocalDate day) {
        Instant at = BY_DATE_AT.get(day);
        if (at != null && at.plus(CACHE_TTL).isAfter(Instant.now())) {
            return BY_DATE.get(day);
        }
        try {
            Table table = download(day);
            BY_DATE.put(day, table);
            BY_DATE_AT.put(day, Instant.now());
            return table;
        } catch (IOException | RuntimeException e) {
            LoggerMgr.logError("FedInvest " + day + ": " + e.getMessage());
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    static String cusip(String ticker) {
        String t = ticker.trim().toUpperCase();
        return t.length() == 12 && t.startsWith("US") ? t.substring(2, 11) : t;
    }

    /**
     * Ultimo giorno con i prezzi di chiusura, dalla data di oggi a New York
     * all'indietro; in memoria per CACHE_TTL.
     */
    static synchronized Table latestClose() {
        if (cached != null && cachedAt.plus(CACHE_TTL).isAfter(Instant.now())) {
            return cached;
        }
        LocalDate day = LocalDate.now(NEW_YORK);
        for (int i = 0; i <= MAX_DAYS_BACK; i++, day = day.minusDays(1)) {
            if (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }
            try {
                Table table = download(day);
                if (table.rows().values().stream().anyMatch(r -> r.endOfDay() > 0)) {
                    cached = table;
                    cachedAt = Instant.now();
                    return table;
                }
            } catch (IOException | InterruptedException | RuntimeException e) {
                LoggerMgr.logError("FedInvest " + day + ": " + e.getMessage());
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
        LoggerMgr.logError("FedInvest: no end of day prices in the last " + MAX_DAYS_BACK + " days");
        return null;
    }

    /**
     * File CSV dei prezzi di un giorno.
     */
    static Table download(LocalDate day) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        HttpResponse<String> page = client.send(HttpRequest.newBuilder(URI.create(BASE_URL + "/selectSecurityPriceDate"))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        if (page.statusCode() != 200) {
            throw new IOException("FedInvest page: HTTP " + page.statusCode());
        }
        Matcher m = CSRF.matcher(page.body());
        if (!m.find()) {
            throw new IOException("FedInvest page: no _csrf token");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("priceDateDay", String.valueOf(day.getDayOfMonth()));
        form.put("priceDateMonth", String.valueOf(day.getMonthValue()));
        form.put("priceDateYear", String.valueOf(day.getYear()));
        form.put("fileType", "csv");
        form.put("csv", "CSV FORMAT");
        form.put("_csrf", m.group(1));
        String body = form.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpResponse<String> csv = client.send(HttpRequest.newBuilder(URI.create(BASE_URL + "/securityPriceDetail"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.ISO_8859_1));
        if (csv.statusCode() != 200) {
            throw new IOException("FedInvest CSV of " + day + ": HTTP " + csv.statusCode());
        }
        return new Table(day, parse(csv.body()));
    }

    /**
     * Righe CUSIP,tipo,cedola,scadenza,call,Buy,Sell,End of Day; le altre
     * (pagina HTML se non ci sono prezzi) si ignorano.
     */
    static Map<String, Row> parse(String text) {
        Map<String, Row> rows = new HashMap<>();
        for (String line : text.split("\\r?\\n")) {
            String[] c = line.split(",", -1);
            if (c.length < 8 || !c[0].matches("[0-9A-Z]{9}")) {
                continue;
            }
            try {
                rows.put(c[0], new Row(c[0], Double.parseDouble(c[5]), Double.parseDouble(c[6]),
                        Double.parseDouble(c[7])));
            } catch (NumberFormatException e) {
                // riga senza prezzi
            }
        }
        return rows;
    }
}
