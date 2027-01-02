package org.softcaster.easy_pricer_mds_core.dto;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * Valutazione di uno swap nella sua valuta, per chi riceve la gamba 2 e paga
 * la gamba 1 (per l'altra controparte i segni si invertono).
 */
public class IrsPricingResponse implements Serializable {

    public String code;
    public LocalDate valuationDate;
    public String discountCurve;
    public double notional;

    public double npv;                 // rateo compreso
    public double accruedInterest;     // gia' dentro npv
    public double cleanValue;          // npv - rateo
    public double dv01;                // +1 punto base su tutte le curve
    public double discountDv01;        // solo curva di sconto

    public Leg leg1;
    public Leg leg2;

    /**
     * Una gamba, con importi positivi per chi la riceve.
     */
    public static class Leg implements Serializable {

        public String typeOfInterest;
        public String projectionCurve;     // null per una gamba fissa
        public double presentValue;
        public double accruedInterest;
        public Double parRate;             // gamba fissa: tasso che azzera npv, punti percentuali
        public Double parSpread;           // gamba variabile: spread che azzera npv, decimale
        public double projectionDv01;      // effetto su npv di +1 punto base della curva di proiezione
        public List<Flow> flows;
    }

    /**
     * Un flusso non ancora pagato; notional = quello del periodo, rate in punti
     * percentuali, spread compreso.
     */
    public record Flow(LocalDate startDate, LocalDate endDate, LocalDate paymentDate, String status,
            double notional, double rate, double interest, double discountFactor, double presentValue) {
    }
}
