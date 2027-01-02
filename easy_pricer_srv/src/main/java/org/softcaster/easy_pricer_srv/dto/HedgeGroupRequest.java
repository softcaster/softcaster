package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Gruppo di copertura da valutare o salvare.
 *
 * @param description vuota = generata dal codice dello swap
 * @param swapCode    swap di copertura
 * @param startDate   vuota = data ufficiale
 */
public record HedgeGroupRequest(String description, String swapCode, LocalDate startDate, List<Item> items) {

    /**
     * @param share quota coperta, punti percentuali; vuota = 100
     */
    public record Item(String code, Double share) {
    }
}