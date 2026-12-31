package org.softcaster.easy_pricer_mds_core.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;
import org.softcaster.engine.cashflow.AmortizedCostPeriod;
import org.softcaster.engine.dto.DeliveryOptionResult;

/**
 * Risposta di pricing unica per tutti gli strumenti. Ogni calcolatore
 * valorizza solo i campi che calcola: gli altri restano null e non compaiono
 * nel JSON.
 *
 * Valori per 100 di nominale, tassi in decimale.
 *
 * @author softc
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PricingResponse implements Serializable {

    // -- bond
    public Double accruedInterest = null;
    public Double yieldToMaturity = null;
    public Double macaulayDuration = null;
    public Double modifiedDuration = null;
    public Double convexity = null;
    public Double presentValue = null;
    public Double yieldToMaturityPV = null;
    public Double dv01 = null;
    // curva usata per theoreticalPrice (indicata o collegata al titolo)
    public String discountCurve = null;
    // prezzo indicato - teorico: > 0 titolo caro, < 0 a buon mercato
    public Double priceDifference = null;
    // floating rate bond
    public Double discountMargin = null;
    public Double shortBondYield = null;
    public Double marginDuration = null;
    // sensibilita' ai tassi: cedole e sconto si muovono insieme (circa il tempo al prossimo fixing)
    public Double realMarginDuration = null;
    // metodo usato per le cedole future (CouponProjectionMethod.code)
    public String projectionMethod = null;
    // curva delle cedole future e livello dell'indice usati (indicati o del titolo)
    public String projectionCurve = null;
    public Double referenceRate = null;
    // CURRENT_INDEX: data del fixing usato, null se il livello e' nella request
    public LocalDate indexFixingDate = null;
    public List<AmortizedCostPeriod> acpList = null;

    // -- forward / future
    public Double theoreticalPrice = null;
    // FX future: cambio forward - spot
    public Double forwardPoints = null;
    // bond future: tasso repo a termine fino alla consegna
    public Double termRepoRate = null;
    // bond future: analisi del CTD al prezzo a pronti
    public String ctd = null;
    public Double ctdYield = null;
    public Double ctdModifiedDuration = null;
    public Double ctdDv01 = null;
    // null se la request non ha il prezzo quotato del future
    public Double ctdNetBasis = null;
    public Double ctdImpliedRepo = null;
    // DV01 del future (DV01 del CTD / CF)
    public Double futureDv01 = null;
    // formato del prezzo dello strumento (PriceDisplay.code: "DECIMAL" o "32NDS")
    public String priceDisplay = null;
    // bond future: opzione di qualita' del venditore (solo con yieldVolatilityBp nella request)
    public Double yieldVolatilityBp = null;
    // valore dell'opzione in punti di prezzo del future
    public Double deliveryOptionValue = null;
    // prezzo teorico al netto dell'opzione
    public Double optionAdjustedPrice = null;
    // prezzo quotato - prezzo corretto: > 0 future caro, < 0 a buon mercato (null senza quotazione)
    public Double optionAdjustedBasis = null;
    // DV01 del future corretto per i possibili cambi di CTD
    public Double futureDv01OptionAdjusted = null;
    // probabilita' di ciascun titolo del paniere di essere il CTD alla consegna
    public List<DeliveryOptionResult.CtdProbability> ctdProbabilities = null;
    // bond future: copertura DV01 del titolo hedgeIsin (convenzione semestrale come il CTD)
    public String hedgeIsin = null;
    public Double hedgePrice = null;
    public Double hedgeYield = null;
    public Double hedgeModifiedDuration = null;
    // per 100 di nominale
    public Double hedgeDv01 = null;
    public Double hedgeRatio = null;
    // importi: DV01 della posizione, di un contratto, residuo dopo la copertura
    public Double hedgePositionDv01 = null;
    public Double contractDv01 = null;
    public Double contractValue = null;
    // positivi = contratti da vendere, negativi = da comprare
    public Double hedgeContractsExact = null;
    public Long hedgeContracts = null;
    public Double hedgeResidualDv01 = null;

    // -- opzioni (premio unitario, per 1 unita' di sottostante)
    public String optionModel = null;
    public Double optionPremium = null;
    // premio x contract value x multiplier
    public Double optionValue = null;
    // volatilita' usata: quella della request o l'implicita del premio di mercato
    public Double volatility = null;
    // provenienza della volatilita': request, implied, superficie e data di rilevazione
    public String volatilitySource = null;
    // bond future: prezzi di quotazione (paniere, titolo coperto) di un giorno diverso dalla data di riferimento
    public List<String> quoteWarnings = null;
    // bond future: prezzo del future usato (indicato nella request o quotazione in anagrafica), null = solo teorico
    public Double quotedFuturePrice = null;
    public Double underlyingForward = null;
    public Double discountFactor = null;
    // anni ACT/365
    public Double timeToExpiry = null;
    // vega per punto di volatilita', theta per giorno, rho per punto di tasso
    public Double delta = null;
    public Double gamma = null;
    public Double vega = null;
    public Double theta = null;
    public Double rho = null;
}
