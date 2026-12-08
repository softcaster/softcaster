package org.softcaster.engine.dto;

/**
 * Copertura DV01 di una posizione in titoli con un bond future (convenzione
 * Montreal Exchange): HR = BPV_titolo / BPV_CTD x CF.
 *
 * Importi in valuta del future, DV01 in valore assoluto per +1 bp di
 * rendimento. Il DV01 del titolo e quello del CTD devono essere nella stessa
 * YieldConvention.
 *
 * @param bondDv01 DV01 del titolo coperto per 100 di nominale
 * @param futureDv01 DV01 del future per 100 di nominale (DV01_CTD / CF)
 * @param hedgeRatio nominale del future per 1 di nominale del titolo
 * @param positionDv01 DV01 della posizione (bondDv01 / 100 x nominale)
 * @param contractDv01 DV01 di un contratto (futureDv01 / 100 x contract value)
 * @param exactContracts contratti esatti: positivi = da vendere (posizione
 * lunga nel titolo), negativi = da comprare
 * @param contracts contratti arrotondati all'intero, stesso segno
 * @param residualDv01 DV01 della posizione coperta: positionDv01 - contracts x
 * contractDv01
 */
public record BondFutureHedge(
        double bondDv01,
        double futureDv01,
        double hedgeRatio,
        double positionDv01,
        double contractDv01,
        double exactContracts,
        long contracts,
        double residualDv01) {
}
