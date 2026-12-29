package org.softcaster.easy_pricer_mds_core.dto;

import java.io.Serializable;
import java.time.LocalDate;
import org.softcaster.engine.enums.YieldConvention;

/**
 * Richiesta di pricing unica per tutti gli strumenti (bond, bond future, FX
 * future): l'endpoint REST sceglie il calcolatore, ogni calcolatore legge i
 * campi che gli servono e ignora gli altri.
 *
 * I campi numerici facoltativi sono Double: null = non indicato.
 *
 * @author softc
 */
public class PricingRequest implements Serializable {

    // -- comuni
    public String isin = "";
    // bond: prezzo secco; bond future: prezzo quotato del future (null o <= 0 = solo prezzo teorico);
    // FX future: cambio a pronti
    public Double referencePrice = null;
    // data di riferimento, nel JSON "yyyy-MM-dd"
    public LocalDate referenceDate = null;

    // -- bond
    // curva di sconto del prezzo teorico; vuota = quella collegata al titolo
    public String yieldCurve = "";
    public boolean fullCalc = false;
    // floating rate bond: curva delle cedole future; vuota = quella in anagrafica
    public String projectionCurve = "";
    // floating rate bond: livello corrente dell'indice (decimale) per il discount margin;
    // null = letto dalla curva di proiezione
    public Double referenceRate = null;
    // convenzione di yield / duration / DV01; null = ANNUAL (rendimento effettivo, come Borsa Italiana)
    public YieldConvention yieldConvention = null;

    // -- forward / future
    // bond future: tasso repo (decimale, ACT/360) se domesticRCurve non e' indicata
    public Double domesticRate = null;
    public String domesticRCurve = "";
    public Double foreignRate = null;
    public String foreignRCurve = "";
    public LocalDate maturityDate = null;
    // bond future: volatilita' normale annua dei rendimenti in punti base (es. 90) per l'opzione
    // di qualita' del venditore; null o 0 = nessun calcolo dell'opzione
    public Double yieldVolatilityBp = null;

    // -- bond future: copertura DV01 di una posizione in titoli (facoltativa)
    // titolo coperto; vuoto = nessuna copertura
    public String hedgeIsin = "";
    // nominale della posizione (positivo = lunga: future da vendere)
    public Double hedgeNominal = null;
    // prezzo secco del titolo; null o <= 0 = quotazione in anagrafica
    public Double hedgePrice = null;

    // -- opzioni
    // referencePrice: prezzo del sottostante (future per le opzioni su future);
    // domesticRCurve / domesticRate: curva o tasso (continuo, ACT/365) per scontare il premio
    // volatilita' annua in decimale (0.20 = 20%)
    public Double volatility = null;
    // premio di mercato unitario: se indicato si calcola la volatilita' implicita
    public Double optionPrice = null;
}
