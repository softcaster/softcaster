package org.softcaster.easy_pricer_mds_core.dto;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Valutazione di un gruppo di copertura dal punto di vista della banca: importi
 * con il segno della posizione, mutui per la quota coperta.
 */
public class HedgeGroupPricingResponse implements Serializable {

    public LocalDate valuationDate;
    public String currency;

    public List<Contract> contracts = new ArrayList<>();
    public Contract swap;

    public double valueBefore;             // solo contratti coperti
    public double valueAfter;              // con lo swap
    public double dv01Before;
    public double dv01After;
    public double floatingBefore;          // capitale a tasso variabile (alla partenza dello swap, se futura): > 0 incassato, < 0 pagato
    public double floatingAfter;
    public Double neutralNotional;         // nozionale dello swap che azzera il DV01: > 0 in acquisto, < 0 in vendita
    public double swapNotional;            // quello del periodo in corso in posizione, stesso segno
    public double uncoveredPrincipal;      // massima differenza, periodo per periodo, fra contratti e swap: segno
                                           // dei contratti = non coperta, opposto = swap in eccesso
    public LocalDate uncoveredDate;        // inizio del periodo della differenza massima; null = nessuna
    public double marginNextYear;          // interessi netti, swap compreso, dei prossimi 12 mesi
    public double marginToMaturity;

    public List<Flow> flows = new ArrayList<>();
    public List<String> warnings = new ArrayList<>();

    /**
     * @param principal debito residuo coperto (mutuo) o nozionale (swap), > 0 se
     *                  la banca presta o compra
     * @param share     quota coperta, punti percentuali
     * @param value     fair value, rateo compreso
     */
    public record Contract(String code, String description, String rateType, double principal, double share,
            double value, double dv01) {
    }

    /**
     * Flussi netti di una data; swap = netto delle due gambe.
     */
    public record Flow(LocalDate paymentDate, double principal, double interest, double swap, double total) {
    }
}