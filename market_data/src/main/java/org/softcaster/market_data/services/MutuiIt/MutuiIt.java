/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.market_data.services.MutuiIt;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.text.ParseException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.softcaster.commons.utils.Converter;
import org.softcaster.commons.utils.LoggerMgr;
import org.softcaster.engine.curve.Offset;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;
import org.softcaster.market_data.core.Data;
import org.softcaster.market_data.core.MarketDataManager;
import org.softcaster.market_data.core.Node;
import org.softcaster.market_data.core.enums.Market;

record Result(String symbol, double value, java.time.LocalDate date) {

}

public class MutuiIt implements MarketDataManager {

    private EurirsScraper scraper = null;
    
    public MutuiIt() {
        scraper = new EurirsScraper();
    }

    @Override
    public Node getQuote(String ticker, Market market) {
        return null;
    }

    @Override
    public List<Node> getRates(String curveId, LocalDate referenceDate) {
        return scraper.getRates(curveId, referenceDate);
    }
    
    @Override
    public List<Node> getRates(String curveId) {
        try {
            Document doc = Jsoup.connect("https://www.mutui.it/guida-mutui/tasso-irs-mutui-come-funziona.html").get();

            // 3. Seleziona tutti i tag <script>
            Elements scripts = doc.select("script");

            // Forza la chiusura immediata alla prima sequenza di "]]}"
            // ed esclude esplicitamente le altre label (Data, Fixing Pr., ecc.)
            String regex = "(\\{\"label\":\"(Descrizione|Fixing|Data)\",\"values\":\\[\\[.*?\\]\\]\\})";
            Pattern pattern = Pattern.compile(regex);

            String jsonDescrizione = null;
            String jsonFixing = null;
            String jsonDate = null; // colonna "Data": giorno del fixing (il titolo della pagina non e' affidabile)

            for (Element script : scripts) {
                String scriptText = script.data();
                Matcher matcher = pattern.matcher(scriptText);

                while (matcher.find()) {
                    String found = matcher.group(1);
                    String tipoLabel = matcher.group(2); // Cattura "Descrizione" o "Fixing"

                    if ("Descrizione".equals(tipoLabel)) {
                        jsonDescrizione = found;
                    } else if ("Fixing".equals(tipoLabel)) {
                        jsonFixing = found;
                    } else if ("Data".equals(tipoLabel) && jsonDate == null) {
                        // la prima colonna "Data" e' quella della tabella dei fixing (le altre: storici mensili)
                        jsonDate = found;
                    }
                }
            }
            List<Node> nodes = null;
            ObjectMapper om = new ObjectMapper();
            Root rootFixing = om.readValue(jsonFixing, Root.class);
            Root rootDescription = om.readValue(jsonDescrizione, Root.class);
            Root rootDate = jsonDate == null ? null : om.readValue(jsonDate, Root.class);
            List<Result> resultList = getResultList(rootDescription, rootFixing, rootDate);
            if (resultList != null && !resultList.isEmpty()) {
                nodes = new ArrayList<>();
                Node node = null;
                for (Result result : resultList) {
                    node = getNode(result);
                    if (node != null) {
                        nodes.add(node);
                    }
                }
            }
            return nodes;
        } catch (IOException ex) {
            LoggerMgr.logError(ex.getLocalizedMessage());
            return null;
        }
    }

    @Override
    public String getMarketDataServiceId() {
        return "MutuiIt";
    }

    @Override
    public List<Market> getMarkets() {
        List<Market> markets = new ArrayList<>();
        markets.add(Market.RATES);
        return markets;
    }

    private List<Result> getResultList(Root rootDescription, Root rootFixing, Root rootDate) {
        List<Result> resultList = null;

        if (rootDescription != null && rootDescription.values != null && !rootDescription.values.isEmpty()
                && rootFixing != null && rootFixing.values != null && !rootFixing.values.isEmpty()) {

            resultList = new ArrayList<>();

            // Determiniamo il numero di righe da ciclare (usiamo la dimensione minore per evitare IndexOutOfBoundsException)
            int size = Math.min(rootDescription.values.size(), rootFixing.values.size());

            for (int i = 0; i < size; i++) {
                // Estraiamo le liste interne (le righe) alla stessa posizione 'i'
                ArrayList<String> descRow = rootDescription.values.get(i);
                ArrayList<String> fixingRow = rootFixing.values.get(i);

                // Verifichiamo che le righe interne contengano effettivamente il valore (indice 0)
                if (!descRow.isEmpty() && !fixingRow.isEmpty()) {
                    try {
                        String descrizione = descRow.get(0);
                        String fixing = fixingRow.get(0);
                        double fixingValue = Converter.toDouble(fixing, false);
                        // Creiamo l'oggetto Result e lo aggiungiamo alla lista
                        Result result = new Result(descrizione, fixingValue, fixingDate(rootDate, i));
                        resultList.add(result);
                    } catch (ParseException ex) {
                        LoggerMgr.logError(ex.getLocalizedMessage());
                        return null;
                    }
                }
            }
        }
        return resultList;
    }

    /**
     * Giorno del fixing della riga i (colonna "Data", gg/mm/aaaa), null se
     * manca o non e' leggibile.
     */
    private static java.time.LocalDate fixingDate(Root rootDate, int i) {
        if (rootDate == null || rootDate.values == null || i >= rootDate.values.size() || rootDate.values.get(i).isEmpty()) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(rootDate.values.get(i).get(0).trim(),
                    java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    private OffsetType getOffsetType(String offsetTypeStr) {
        return switch (offsetTypeStr) {
            case "A" ->
                OffsetType.YEARS;
            case "M" ->
                OffsetType.MONTHS;
            case "D" ->
                OffsetType.DAYS;
            default ->
                OffsetType.NONE;
        };
    }

    private Offset getOffset(String symbol) {

        // Gruppo 1: (\\d+) cattura una o più cifre
        // Gruppo 2: ([a-zA-Z]) cattura una singola lettera subito dopo il numero
        Pattern pattern = Pattern.compile("(\\d+)([a-zA-Z])");
        Matcher matcher = pattern.matcher(symbol);

        if (matcher.find()) {
            String val1 = matcher.group(1);
            String val2 = matcher.group(2);

            long step = Integer.parseInt(val1);
            OffsetType offsetType = getOffsetType(val2);
            return new Offset(step, offsetType);
        } else {
            return null;
        }
    }

    private Node getNode(Result result) {
        Node node = new Node(
                result.symbol(),
                getOffset(result.symbol()),
                DaycountBasis.EUR_30_360,
                Compounding.COMPOUNDED,
                CurveNodeType.SWAP,
                new Data(result.value()/100., result.value()/100., result.date(), null));

        return node;
    }
}
