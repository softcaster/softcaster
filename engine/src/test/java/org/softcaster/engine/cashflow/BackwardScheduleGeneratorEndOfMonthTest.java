package org.softcaster.engine.cashflow;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.enums.BusinessDayConvention;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

/**
 * Regola di fine mese del generatore di piani cedolari (Treasury USA) e comportamento invariato
 * per i titoli che non la prevedono (BTP con scadenza 30/04).
 */
class BackwardScheduleGeneratorEndOfMonthTest {

    private static final double EPS = 1e-12;

    private final BackwardScheduleGenerator generator = new BackwardScheduleGenerator();
    private final BulletAmortizationStrategy bullet = new BulletAmortizationStrategy();

    private List<CashFlow> flows(LocalDate issue, LocalDate maturity, boolean endOfMonth) {
        List<PaymentPeriod> periods = generator.generate(issue, maturity, Frequency.SEMI_ANNUAL,
                BusinessDayConvention.FORWARD, DaycountBasis.ACT_ACT_ICMA, null, endOfMonth);
        return bullet.generateCashFlows(100, 0.04, periods, DaycountBasis.ACT_ACT_ICMA);
    }

    /** Ogni periodo deve essere una cedola intera (2,00 su 100 al 4%) e le date a fine mese. */
    private static void assertRegularEndOfMonth(List<CashFlow> flows, int expectedCoupons) {
        assertEquals(expectedCoupons, flows.size());
        for (CashFlow f : flows) {
            assertEquals(2.0, f.interest(), EPS, "interest " + f.accrualStart() + " -> " + f.accrualEnd());
            assertEquals(f.accrualEnd().lengthOfMonth(), f.accrualEnd().getDayOfMonth(),
                    "not at month end: " + f.accrualEnd());
        }
        for (int i = 1; i < flows.size(); i++) {
            assertEquals(flows.get(i - 1).accrualEnd(), flows.get(i).accrualStart());
        }
    }

    @Test
    void treasuryOctoberApril() {
        List<CashFlow> f = flows(LocalDate.of(2026, 10, 31), LocalDate.of(2031, 10, 31), true);
        assertRegularEndOfMonth(f, 10);
        assertEquals(LocalDate.of(2027, 4, 30), f.get(0).accrualEnd());
        assertEquals(LocalDate.of(2027, 10, 31), f.get(1).accrualEnd());
    }

    @Test
    void treasuryAugustFebruaryAcrossLeapYear() {
        List<CashFlow> f = flows(LocalDate.of(2026, 8, 31), LocalDate.of(2031, 8, 31), true);
        assertRegularEndOfMonth(f, 10);
        assertEquals(LocalDate.of(2027, 2, 28), f.get(0).accrualEnd());
        assertEquals(LocalDate.of(2027, 8, 31), f.get(1).accrualEnd());
        assertEquals(LocalDate.of(2028, 2, 29), f.get(2).accrualEnd());
    }

    @Test
    void treasuryNovemberMay() {
        List<CashFlow> f = flows(LocalDate.of(2026, 11, 30), LocalDate.of(2031, 11, 30), true);
        assertRegularEndOfMonth(f, 10);
        assertEquals(LocalDate.of(2027, 5, 31), f.get(0).accrualEnd());
    }

    @Test
    void shortFirstCouponKeepsIssueDate() {
        // emissione il 15/09: primo periodo corto 15/09 -> 28/02, poi stacchi a fine mese
        List<CashFlow> f = flows(LocalDate.of(2026, 9, 15), LocalDate.of(2031, 8, 31), true);
        assertEquals(10, f.size());
        assertEquals(LocalDate.of(2026, 9, 15), f.get(0).accrualStart());
        assertEquals(LocalDate.of(2027, 2, 28), f.get(0).accrualEnd());
        // 166 giorni su un periodo di riferimento 31/08/2026 - 28/02/2027 di 181 giorni
        assertEquals(2.0 * 166 / 181, f.get(0).interest(), EPS);
        assertEquals(2.0, f.get(1).interest(), EPS);
    }

    @Test
    void btpThirtiethOfAprilUnchanged() {
        // BTP 30/04: stacchi 30/04 - 30/10, nessuna regola di fine mese
        List<CashFlow> without = flows(LocalDate.of(2022, 10, 30), LocalDate.of(2035, 4, 30), false);
        assertEquals(LocalDate.of(2026, 10, 30), without.stream()
                .map(CashFlow::accrualEnd).filter(d -> d.getYear() == 2026 && d.getMonthValue() == 10)
                .findFirst().orElseThrow());
        without.forEach(c -> assertEquals(2.0, c.interest(), EPS));
    }

    @Test
    void flagIgnoredWhenMaturityNotAtMonthEnd() {
        LocalDate issue = LocalDate.of(2025, 4, 1);
        LocalDate maturity = LocalDate.of(2035, 10, 1);
        List<CashFlow> with = flows(issue, maturity, true);
        List<CashFlow> without = flows(issue, maturity, false);
        assertEquals(without, with);
    }
}
