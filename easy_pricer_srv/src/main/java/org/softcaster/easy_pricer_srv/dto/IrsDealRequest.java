package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;

/**
 * Deal capture di un interest rate swap: termini delle due gambe, dati
 * dell'operazione e parametri di valutazione. La stessa richiesta serve a
 * prezzare (/otc/irs/price) e a registrare (/otc/irs/deal).
 *
 * Codici come nel database: rateType FIXED / FLOATING, frequency ANNUAL /
 * SEMI-ANNUAL / QUARTERLY / MONTHLY, daycount EUR_30_360 / ACT_360...,
 * rollConvention FORWARD-MODIFIED / FORWARD / UNADJUSTED...
 */
public class IrsDealRequest {

    // -- termini
    public String currency = "EUR";
    public Double notional;
    // piano del nozionale, come nei mutui: IOL = costante, SLP = italiano, SAS = francese
    public String amortization = "IOL";
    // gamba da cui dipende il piano (LEG_1 / LEG_2), obbligatoria se il nozionale scende:
    // periodi e, per il francese, tasso; con una gamba variabile si ricalcola a ogni fixing
    public String amortizationLeg;
    // periodi iniziali a nozionale costante
    public Integer preAmortizationPeriods;
    // vuota = data operazione + spotLag giorni lavorativi
    public LocalDate startDate;
    // vuota = partenza + tenorMonths
    public LocalDate maturityDate;
    public Integer tenorMonths;
    public Integer spotLag = 2;
    public String description;
    public Leg leg1;
    public Leg leg2;

    // -- operazione (solo per la registrazione): BUY = la banca paga la gamba 1 e
    //    riceve la gamba 2; upfront = importo pagato da chi compra (negativo: incassato)
    public LocalDate tradeDate;
    public String side = "BUY";
    public Integer counterpartyId;
    public Integer positionMdId;
    public Double upfront = 0.;

    // -- valutazione (vuoti = data ufficiale e curva di ac_dc_bcy_link)
    public LocalDate valuationDate;
    public String discountCurve;

    public static class Leg {

        public String rateType;
        // punti percentuali (3.2 = 3,2%). Gamba variabile: tasso del periodo in corso, spread
        // compreso; vuoto = dal fixing dell'indice
        public Double rate;
        public String frequency;
        public String daycount;
        public String rollConvention = "FORWARD-MODIFIED";

        // -- gamba variabile: spread in decimale (0.0005 = 5 bp)
        public Double spread;
        // indice obbligatorio, per codice e scadenza (EURIBOR, 6)
        public String indexCode;
        public Integer indexMonths;
        public Integer fixingLagDays = 2;
        // curva di proiezione del contratto; vuota = PROJECTION di ac_dc_bcy_link
        public String projectionCurve;
    }
}
