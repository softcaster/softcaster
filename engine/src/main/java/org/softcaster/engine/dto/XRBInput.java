/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.engine.dto;

import java.time.LocalDate;
import org.softcaster.engine.enums.YieldConvention;

/**
 * @param yieldConvention convenzione di yield, duration modificata e DV01 del
 * risultato; null = ANNUAL (rendimento effettivo annuo, come Borsa Italiana)
 */
public record XRBInput(String code,
        LocalDate valuationDate,
        double cleanPrice,
        CashFlowSchedule schedule,
        YieldConvention yieldConvention) implements CashFlowInput {

    public XRBInput {
        if (yieldConvention == null) {
            yieldConvention = YieldConvention.ANNUAL;
        }
    }

    public XRBInput(String code, LocalDate valuationDate, double cleanPrice, CashFlowSchedule schedule) {
        this(code, valuationDate, cleanPrice, schedule, YieldConvention.ANNUAL);
    }
}
