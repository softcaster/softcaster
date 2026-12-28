package org.softcaster.easy_pricer_srv.dto;

import org.softcaster.core.data.RefRateIndex;

/**
 * Indice di un tasso variabile per i client. L'entita' non si serializza: la
 * valuta e' LAZY.
 */
public record RefRateIndexDto(Integer refRateIndexId, String code, String description, String currency, String daycount,
        String tenor, Integer marketQuoteDefinitionId) {

    public static RefRateIndexDto of(RefRateIndex index) {
        return new RefRateIndexDto(index.getRefRateIndexId(), index.getCode(), index.getDescription(),
                index.getCurrency() == null ? null : index.getCurrency().getIsoCode(),
                index.getDaycount() == null ? null : index.getDaycount().getCode(),
                index.getTenor() == null ? null : index.getTenor().getCode(), 
                index.getMarketQuoteDefinition().getMarketQuoteDefinitionId());
    }
}
