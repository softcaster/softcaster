package org.softcaster.engine.curve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.CurveNodeType;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;

/**
 * Curva dell'Euribor 3M dai future FEU3 (prezzi del 28/12/2026), allungata con
 * gli swap contro 6M.
 */
class CurveBootstrapperFutureTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);
    private static final double DEPO_3M = 0.02972;

    private static final String[] STARTS = {"2027-03-17", "2027-06-16", "2027-09-15", "2027-12-15", "2028-03-15",
        "2028-06-21", "2028-09-20", "2028-12-20", "2029-03-21", "2029-06-20", "2029-09-19", "2029-12-19"};
    private static final double[] PRICES = {96.93, 96.815, 96.785, 96.81, 96.84, 96.87, 96.885, 96.885, 96.88, 96.875,
        96.865, 96.865};

    private static MarketQuote deposit() {
        return new MarketQuote("3 Months", new Offset(3, OffsetType.MONTHS), DEPO_3M, DaycountBasis.ACT_360,
                Compounding.SIMPLE, CurveNodeType.MONEY_MARKET);
    }

    private static MarketQuote future(LocalDate valuationDate, int k) {
        LocalDate start = LocalDate.parse(STARTS[k]);
        return new MarketQuote("FEU3 " + STARTS[k], new Offset(ChronoUnit.DAYS.between(valuationDate, start), OffsetType.DAYS),
                (100. - PRICES[k]) / 100., DaycountBasis.ACT_360, Compounding.SIMPLE, CurveNodeType.FUTURE);
    }

    private static MarketQuote swap(int years, double rate) {
        return new MarketQuote(years + "Y", new Offset(years, OffsetType.YEARS), rate, DaycountBasis.NASD_30_360,
                Compounding.COMPOUNDED, CurveNodeType.SWAP);
    }

    private static List<MarketQuote> futures(LocalDate valuationDate) {
        List<MarketQuote> q = new ArrayList<>(List.of(deposit()));
        for (int k = 0; k < STARTS.length; k++) {
            q.add(future(valuationDate, k));
        }
        return q;
    }

    private static List<MarketQuote> withSwaps() {
        List<MarketQuote> q = futures(TODAY);
        q.addAll(List.of(swap(1, 0.0332), swap(2, 0.0327), swap(3, 0.0331), swap(4, 0.0330), swap(5, 0.0329),
                swap(10, 0.0337), swap(20, 0.0340)));
        return q;
    }

    private static YieldCurve curve(LocalDate valuationDate, List<MarketQuote> quotes) {
        return YieldCurve.fromDiscountFactors(valuationDate, Currency.getInstance("EUR"),
                CurveBootstrapper.bootstrap(valuationDate, quotes));
    }

    private static double forward(YieldCurve c, LocalDate from, LocalDate to) {
        return (c.getDiscountFactor(from) / c.getDiscountFactor(to) - 1.) * 360. / ChronoUnit.DAYS.between(from, to);
    }

    private static double par(YieldCurve c, int years) {
        double annuity = 0.;
        for (int n = 1; n <= years; n++) {
            annuity += c.getDiscountFactor(TODAY.plusYears(n));
        }
        return (1. - c.getDiscountFactor(TODAY.plusYears(years))) / annuity;
    }

    @Test
    void everyFutureIsRepriced() {
        for (YieldCurve c : List.of(curve(TODAY, futures(TODAY)), curve(TODAY, withSwaps()))) {
            for (int k = 0; k < STARTS.length; k++) {
                LocalDate start = LocalDate.parse(STARTS[k]);
                LocalDate end = k + 1 < STARTS.length ? LocalDate.parse(STARTS[k + 1]) : start.plusMonths(3);
                assertEquals((100. - PRICES[k]) / 100., forward(c, start, end), 1e-12, STARTS[k]);
            }
        }
    }

    @Test
    void theDepositRateHoldsUntilTheFirstFuture() {
        YieldCurve c = curve(TODAY, futures(TODAY));
        double spot3m = forward(c, TODAY, TODAY.plusMonths(3));
        // gli ultimi giorni del trimestre li da' il primo future
        assertEquals(DEPO_3M, spot3m, 2e-4);
        assertEquals(DEPO_3M, forward(c, TODAY, LocalDate.parse(STARTS[0])), 2e-5);
    }

    @Test
    void swapsKeepTheDifferenceOfTheLastCoveredYear() {
        YieldCurve c = curve(TODAY, withSwaps());
        double basis = 0.0331 - par(c, 3);
        assertEquals(0.0330 - basis, par(c, 4), 1e-12);
        assertEquals(0.0329 - basis, par(c, 5), 1e-12);
        assertEquals(0.0337 - basis, par(c, 10), 1e-12);
        // anno non quotato: tasso interpolato
        assertEquals(0.0329 + (0.0337 - 0.0329) * 2 / 5 - basis, par(c, 7), 1e-12);
        // gli swap non cambiano il tratto dei future
        assertEquals(par(curve(TODAY, futures(TODAY)), 3), par(c, 3), 1e-15);
        assertTrue(c.getNodes().stream().noneMatch(n -> n.mq() != null && n.mq().symbol().equals("3Y")));
    }

    @Test
    void aFutureAlreadyStartedIsIgnored() {
        LocalDate day = LocalDate.of(2027, 3, 17);
        YieldCurve c = curve(day, futures(day));
        assertEquals((100. - PRICES[1]) / 100., forward(c, LocalDate.parse(STARTS[1]), LocalDate.parse(STARTS[2])), 1e-12);
        assertTrue(c.getNodes().stream().noneMatch(n -> n.mq() != null && n.mq().symbol().equals("FEU3 " + STARTS[0])));
        assertTrue(c.getNodes().stream().allMatch(n -> n.days() >= 0));
    }

    @Test
    void wrongInputsAreRejected() {
        List<MarketQuote> noDeposit = futures(TODAY);
        noDeposit.remove(0);
        assertThrows(IllegalArgumentException.class, () -> CurveBootstrapper.bootstrap(TODAY, noDeposit));

        List<MarketQuote> hole = futures(TODAY);
        hole.remove(4);
        assertThrows(IllegalArgumentException.class, () -> CurveBootstrapper.bootstrap(TODAY, hole));

        List<MarketQuote> twice = futures(TODAY);
        twice.add(future(TODAY, 2));
        assertThrows(IllegalArgumentException.class, () -> CurveBootstrapper.bootstrap(TODAY, twice));

        List<MarketQuote> shortStrip = new ArrayList<>(List.of(deposit(), future(TODAY, 0), future(TODAY, 1), swap(5, 0.0329)));
        assertThrows(IllegalArgumentException.class, () -> CurveBootstrapper.bootstrap(TODAY, shortStrip));

        List<MarketQuote> withOis = futures(TODAY);
        withOis.add(new MarketQuote("5Y", new Offset(5, OffsetType.YEARS), 0.028, DaycountBasis.ACT_360,
                Compounding.COMPOUNDED, CurveNodeType.OIS));
        assertThrows(IllegalArgumentException.class, () -> CurveBootstrapper.bootstrap(TODAY, withOis));
    }
}
