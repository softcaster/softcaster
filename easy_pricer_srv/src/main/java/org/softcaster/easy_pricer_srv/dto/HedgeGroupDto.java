package org.softcaster.easy_pricer_srv.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Gruppo di copertura per il client.
 *
 * @param endDate null = attivo
 */
public record HedgeGroupDto(Integer hedgeGroupId, String code, String description, String swapCode,
        LocalDate startDate, LocalDate endDate, List<HedgeGroupRequest.Item> items) {
}