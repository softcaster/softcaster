/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.engine.cashflow;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

public class BackwardScheduleGenerator implements ScheduleGenerator {

    @Override
    public List<PaymentPeriod> generate(LocalDate effectiveDate, LocalDate terminationDate,
            Frequency frequency, BusinessDayConvention bdc,DaycountBasis daycount,
            HolidayCalendar calendar) {
        return generate(effectiveDate, terminationDate, frequency, bdc, daycount, calendar, false);
    }

    /**
     * Come {@link #generate(LocalDate, LocalDate, Frequency, BusinessDayConvention, DaycountBasis, HolidayCalendar)},
     * con la regola di fine mese facoltativa.
     *
     * @param endOfMonth true: se la scadenza e' l'ultimo giorno del mese, tutte le date di stacco
     * intermedie cadono a fine mese (Treasury USA: 30/04 - 31/10, 31/08 - 28/02). false: le date
     * restano quelle ottenute sottraendo i mesi (BTP con scadenza 30/04: stacchi 30/04 - 30/10).
     * Data di emissione e scadenza non vengono mai spostate.
     */
    public List<PaymentPeriod> generate(LocalDate effectiveDate, LocalDate terminationDate,
            Frequency frequency, BusinessDayConvention bdc, DaycountBasis daycount,
            HolidayCalendar calendar, boolean endOfMonth) {
        List<PaymentPeriod> periods = generatePeriods(effectiveDate, terminationDate, frequency, bdc, daycount, calendar);
        if (periods == null || !endOfMonth || !isEndOfMonth(terminationDate)) {
            return periods;
        }
        return applyEndOfMonth(periods, effectiveDate, terminationDate, frequency, bdc, daycount, calendar);
    }

    /**
     * Sposta le date intermedie a fine mese e ricalcola frazione d'anno e data di pagamento dei
     * periodi. Il primo periodo, che con le date troncate risultava "corto", torna regolare.
     */
    private static List<PaymentPeriod> applyEndOfMonth(List<PaymentPeriod> periods, LocalDate effectiveDate,
            LocalDate terminationDate, Frequency frequency, BusinessDayConvention bdc, DaycountBasis daycount,
            HolidayCalendar calendar) {
        List<PaymentPeriod> result = new ArrayList<>(periods.size());
        for (PaymentPeriod p : periods) {
            LocalDate start = toEndOfMonth(p.accrualStart(), effectiveDate, terminationDate);
            LocalDate end = toEndOfMonth(p.accrualEnd(), effectiveDate, terminationDate);
            double yearFraction = daycount == DaycountBasis.ACT_ACT_ICMA
                    ? icmaEndOfMonth(start, end, frequency)
                    : daycount.calculate(start, end, frequency);
            result.add(new PaymentPeriod(start, end, bdc.adjust(end, calendar), yearFraction));
        }
        return result;
    }

    /**
     * ACT/ACT ICMA con periodi di riferimento a fine mese. Il calcolatore standard ancora i periodi
     * con minusMonths, che con fine mese sbaglia (31/08 - 6 mesi = 28/02, ma 28/02 - 6 mesi = 28/08):
     * qui ogni data di riferimento e' riportata all'ultimo giorno del mese.
     */
    private static double icmaEndOfMonth(LocalDate start, LocalDate end, Frequency frequency) {
        int perYear = frequency.getYearFraction();
        int months = 12 / perYear;
        int whole = 0;
        while (!referenceDate(end, (whole + 1) * months).isBefore(start)) {
            whole++;
        }
        LocalDate stubEnd = referenceDate(end, whole * months);
        if (stubEnd.isEqual(start)) {
            return whole / (double) perYear;
        }
        LocalDate refStart = referenceDate(end, (whole + 1) * months);
        double stub = (double) ChronoUnit.DAYS.between(start, stubEnd)
                / ChronoUnit.DAYS.between(refStart, stubEnd);
        return (whole + stub) / perYear;
    }

    private static LocalDate referenceDate(LocalDate end, int monthsBack) {
        return end.minusMonths(monthsBack).with(TemporalAdjusters.lastDayOfMonth());
    }

    private static LocalDate toEndOfMonth(LocalDate date, LocalDate effectiveDate, LocalDate terminationDate) {
        if (date.equals(effectiveDate) || date.equals(terminationDate)) {
            return date;
        }
        return date.with(TemporalAdjusters.lastDayOfMonth());
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }

    private List<PaymentPeriod> generatePeriods(LocalDate effectiveDate, LocalDate terminationDate,
            Frequency frequency, BusinessDayConvention bdc, DaycountBasis daycount,
            HolidayCalendar calendar) {

        // Non puo generare un cash flow (alla scadenza, custom, settimanale, giornaliera)
        if(!frequency.isCouponFrequency())
            return null;
        
        List<PaymentPeriod> periods = new ArrayList<>();
        LocalDate currentEnd = terminationDate;
        int monthsToSubtract = 12 / frequency.getYearFraction();

        // Generazione all'indietro
        while (currentEnd.isAfter(effectiveDate)) {
            // Calcolo l'inizio teorico del periodo sottraendo i mesi della frequenza
            LocalDate theoreticalStart = currentEnd.minusMonths(monthsToSubtract);

            // Se andando indietro supero la data di emissione, mi fermo a effectiveDate
            // Questo crea automaticamente lo "Short First Coupon"
            LocalDate actualStart = theoreticalStart.isBefore(effectiveDate) ? effectiveDate : theoreticalStart;

            // La data di pagamento effettiva segue le regole dei mercati (festivi)
            LocalDate adjustedPayment = bdc.adjust(currentEnd, calendar);
            
           // Aggiungiamo il periodo (la frazione d'anno verrà calcolata dalla strategia di pricing)
            periods.add(new PaymentPeriod(actualStart, currentEnd, adjustedPayment, daycount.calculate(actualStart, currentEnd,frequency)));

            // Per il ciclo successivo, la fine del periodo diventa l'inizio di quello appena creato
            currentEnd = actualStart;
        }

        // Invertiamo la lista per averla in ordine cronologico (da emissione a scadenza)
        Collections.reverse(periods);
        return periods;
    }
}
