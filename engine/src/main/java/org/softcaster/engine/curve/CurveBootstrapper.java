package org.softcaster.engine.curve;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.OffsetType;

/**
 * Builds (days, DF) nodes from market quotes.
 *
 * Short end: deposits (MONEY_MARKET, simple rate). Long end: exactly ONE of the
 * following families per curve: - SWAP par swap rates, annual fixed leg 30/360
 * (tau = 1) - OIS par overnight-index swap rates (EUR €STR, USD SOFR: annual
 * fixed leg ACT/360; GBP SONIA: ACT/365). Fixed-leg accrual is the actual
 * number of days of each year divided by 360 (or 365): DF_n = (1 - S * A_{n-1})
 * / (1 + S * tau_n), A = sum of tau_k * DF_k - PAR_YIELD par yields of coupon
 * bonds, semiannual coupons (e.g. BTP benchmarks) - ZERO_RATES zero rates,
 * converted with their own compounding / day count
 *
 * Swap and OIS tenors are keyed by months (15M and 15Y are different
 * quotes); the bootstrap runs on the annual grid, so OIS tenors that are not
 * whole years (15M, 18M, 21M) only feed the interpolation of the par rate
 * on unquoted years. When the first OIS tenor is beyond one year, the years
 * before it are interpolated from the longest deposit, not held flat.
 *
 * FUTURE: three-month rate futures (e.g. FEU3 on the 3M Euribor). The offset
 * is the START of the period, the rate is 100 - price in decimals, simple
 * ACT/360. Deposits give the discount factor at the first start, the futures
 * are chained from there; par swaps, optional, only extend the curve beyond
 * the last future (see futureNodes and swapsBeyondFutures).
 *
 * Simplifications: no spot lag, no business-day adjustment, regular coupon
 * periods, single-curve, no convexity adjustment on futures.
 */
public final class CurveBootstrapper {

    /**
     * How a PAR_YIELD quote is expressed by the data source.
     */
    public enum ParYieldConvention {
        /**
         * Annual effective yield: periodic (semiannual) coupon = (1 + y)^(1/2)
         * - 1.
         */
        ANNUAL_EFFECTIVE,
        /**
         * Nominal yield compounded semiannually: periodic coupon = y / 2.
         */
        SEMIANNUAL_NOMINAL
    }

    private static final int PAR_STEP_MONTHS = 6;

    // durata del tasso di un future
    private static final int FUTURE_MONTHS = 3;
    // tra la fine di un future e l'inizio del successivo passa al piu' qualche giorno
    private static final int FUTURE_MAX_GAP_DAYS = 15;

    private CurveBootstrapper() {
    }

    public static List<CurveNode> bootstrap(LocalDate valuationDate, List<MarketQuote> quotes) {
        return bootstrap(valuationDate, quotes, ParYieldConvention.ANNUAL_EFFECTIVE);
    }

    public static List<CurveNode> bootstrap(LocalDate valuationDate, List<MarketQuote> quotes,
            ParYieldConvention parConvention) {
        Objects.requireNonNull(valuationDate, "valuationDate must not be null");
        Objects.requireNonNull(parConvention, "parConvention must not be null");
        if (quotes == null || quotes.isEmpty()) {
            throw new IllegalArgumentException("No quotes provided.");
        }

        // 1. Split quotes by type
        List<MarketQuote> depos = new ArrayList<>();
        List<MarketQuote> zeroRates = new ArrayList<>();
        List<MarketQuote> futures = new ArrayList<>();
        // tutte le scadenze in mesi: con gli anni 15M e 15Y (o 1M e 1Y) avrebbero la stessa chiave
        TreeMap<Integer, MarketQuote> swaps = new TreeMap<>();        // months -> quote
        TreeMap<Integer, MarketQuote> oisSwaps = new TreeMap<>();     // months -> quote
        TreeMap<Integer, MarketQuote> parYields = new TreeMap<>();    // months -> quote

        for (MarketQuote q : quotes) {
            switch (q.nodeType()) {
                case MONEY_MARKET ->
                    depos.add(q);
                case ZERO_RATES ->
                    zeroRates.add(q);
                case FUTURE ->
                    futures.add(q);
                case SWAP -> {
                    Offset o = q.tenorOffset();
                    if (o.offsetType() != OffsetType.YEARS || o.step() <= 0) {
                        throw new IllegalArgumentException("Swap tenor must be a positive number of years: " + q.symbol());
                    }
                    if (q.daycount() != DaycountBasis.NASD_30_360 && q.daycount() != DaycountBasis.EUR_30_360) {
                        throw new IllegalArgumentException("Swap fixed leg must be 30/360: " + q.symbol());
                    }
                    if (swaps.put(tenorInMonths(q), q) != null) {
                        throw new IllegalArgumentException("Duplicate swap: " + q.symbol());
                    }
                }
                case OIS -> {
                    Offset o = q.tenorOffset();
                    if (!isValidOisTenor(o)) {
                        throw new IllegalArgumentException("OIS tenor must be a positive number of months or years: "
                                + q.symbol());
                    }
                    if (q.daycount() != DaycountBasis.ACT_360 && q.daycount() != DaycountBasis.ACT_365) {
                        throw new IllegalArgumentException("OIS fixed leg must be ACT/360 or ACT/365: " + q.symbol());
                    }
                    if (!oisSwaps.isEmpty() && oisSwaps.firstEntry().getValue().daycount() != q.daycount()) {
                        throw new IllegalArgumentException("OIS quotes of one curve must share the day count: " + q.symbol());
                    }
                    if (oisSwaps.put(tenorInMonths(q), q) != null) {
                        throw new IllegalArgumentException("Duplicate OIS: " + q.symbol());
                    }
                }
                case PAR_YIELD -> {
                    int months = tenorInMonths(q);
                    if (months <= 0 || months % PAR_STEP_MONTHS != 0) {
                        throw new IllegalArgumentException(
                                "Par-yield tenor must be a positive multiple of 6 months: " + q.symbol());
                    }
                    if (parYields.put(months, q) != null) {
                        throw new IllegalArgumentException("Duplicate par yield: " + q.symbol());
                    }
                }
                default ->
                    throw new IllegalArgumentException("Unsupported node type: " + q.nodeType());
            }
        }

        int families = (swaps.isEmpty() ? 0 : 1) + (oisSwaps.isEmpty() ? 0 : 1)
                + (parYields.isEmpty() ? 0 : 1) + (zeroRates.isEmpty() ? 0 : 1);
        if (families > 1) {
            throw new IllegalArgumentException(
                    "Swaps, OIS, par yields and zero rates cannot be mixed in the same curve.");
        }

        List<CurveNode> result = new ArrayList<>();

        if (!futures.isEmpty()) {
            if (!oisSwaps.isEmpty() || !parYields.isEmpty() || !zeroRates.isEmpty()) {
                throw new IllegalArgumentException("Futures can be extended only by par swaps.");
            }
            result.addAll(futureNodes(valuationDate, futures, depositNodes(valuationDate, depos, Integer.MAX_VALUE)));
            if (!swaps.isEmpty()) {
                result.addAll(swapsBeyondFutures(valuationDate, swaps, result));
            }
            result.sort(Comparator.comparingInt(CurveNode::days));
            return result;
        }

        // 2. Swaps or OIS (annual grid), then deposits shorter than the first swap
        int firstSwapDays = Integer.MAX_VALUE;
        if (!swaps.isEmpty() || !oisSwaps.isEmpty()) {
            List<CurveNode> swapNodes;
            if (!swaps.isEmpty()) {
                swapNodes = bootstrapSwaps(valuationDate, swaps, 0.0);                 // tau = 1 (30/360)
            } else {
                double basisDays = oisSwaps.firstEntry().getValue().daycount() == DaycountBasis.ACT_365 ? 365.0 : 360.0;
                swapNodes = bootstrapSwaps(valuationDate, withDepositAnchor(oisSwaps, depos), basisDays);
            }
            result.addAll(swapNodes);
            firstSwapDays = swapNodes.get(0).days();
        }
        List<CurveNode> depoNodes = depositNodes(valuationDate, depos, firstSwapDays);
        result.addAll(depoNodes);

        // 3. Long end beyond the last deposit
        int cutoffDays = depoNodes.stream().mapToInt(CurveNode::days).max().orElse(0);
        if (!parYields.isEmpty()) {
            result.addAll(bootstrapParYields(valuationDate, parYields, depoNodes, cutoffDays, parConvention));
        }
        if (!zeroRates.isEmpty()) {
            result.addAll(zeroRateNodes(valuationDate, zeroRates, cutoffDays));
        }

        result.sort(Comparator.comparingInt(CurveNode::days));
        return result;
    }

    /**
     * Scadenza OIS in mesi o anni. Il bootstrap e' sulla griglia annuale: le
     * scadenze non intere (15M, 18M, 21M) non diventano nodi (servirebbe lo
     * schedule con il periodo spezzato), entrano solo nell'interpolazione del
     * tasso par sugli anni non quotati.
     */
    private static boolean isValidOisTenor(Offset o) {
        return o.step() > 0 && (o.offsetType() == OffsetType.MONTHS || o.offsetType() == OffsetType.YEARS);
    }
    /**
     * OIS quotate solo da oltre l'anno (es. USD: depositi fino a 3M, OIS dal
     * 3Y): per gli anni prima del primo OIS il tasso par si interpola tra il
     * deposito piu' lungo (in mesi o anni) e il primo OIS, invece di restare
     * piatto sul primo OIS. Fino a un anno un OIS paga una volta sola: il suo
     * tasso e' un tasso semplice come quello del deposito, quindi confrontabile.
     * Il deposito serve solo all'interpolazione (nodo solo se cade su un anno).
     */
    private static TreeMap<Integer, MarketQuote> withDepositAnchor(TreeMap<Integer, MarketQuote> oisSwaps,
            List<MarketQuote> depos) {
        if (oisSwaps.firstKey() <= 12) {
            return oisSwaps;
        }
        MarketQuote anchor = null;
        int anchorMonths = 0;
        for (MarketQuote d : depos) {
            OffsetType t = d.tenorOffset().offsetType();
            if (t != OffsetType.MONTHS && t != OffsetType.YEARS) {
                continue;
            }
            int months = tenorInMonths(d);
            if (months > anchorMonths && months < oisSwaps.firstKey()) {
                anchor = d;
                anchorMonths = months;
            }
        }
        if (anchor == null || oisSwaps.containsKey(anchorMonths)) {
            return oisSwaps;
        }
        TreeMap<Integer, MarketQuote> grid = new TreeMap<>(oisSwaps);
        grid.put(anchorMonths, anchor);
        return grid;
    }

    // ------------------------------------------------------------------ futures
    /**
     * Depositi prima del primo future, poi un nodo a ogni inizio di periodo:
     * il tasso di un future vale dal suo inizio a quello del successivo, per
     * l'ultimo fino a tre mesi dopo. Un future gia' iniziato non si usa.
     *
     * Il nodo di fine periodo porta la quotazione del future; quello del primo
     * inizio viene dai depositi (interpolato, o oltre l'ultimo a tasso
     * costante) e non ha quotazione.
     */
    private static List<CurveNode> futureNodes(LocalDate valuationDate, List<MarketQuote> futures, List<CurveNode> depoNodes) {
        if (depoNodes.isEmpty()) {
            throw new IllegalArgumentException("Futures need at least a deposit for the period before the first one.");
        }
        TreeMap<LocalDate, MarketQuote> byStart = new TreeMap<>();
        for (MarketQuote f : futures) {
            if (f.daycount() != DaycountBasis.ACT_360 || f.compounding() != Compounding.SIMPLE) {
                throw new IllegalArgumentException("Future rate must be simple ACT/360: " + f.symbol());
            }
            LocalDate start = YieldCurve.addOffset(valuationDate, f.tenorOffset());
            if (!start.isAfter(valuationDate)) {
                continue;
            }
            if (byStart.put(start, f) != null) {
                throw new IllegalArgumentException("Duplicate future: " + f.symbol());
            }
        }
        if (byStart.isEmpty()) {
            throw new IllegalArgumentException("All the futures have already started.");
        }

        int firstDays = (int) ChronoUnit.DAYS.between(valuationDate, byStart.firstKey());
        List<CurveNode> out = new ArrayList<>(depoNodes.stream().filter(n -> n.days() < firstDays).toList());
        double df = discountFactor(valuationDate, depoNodes, firstDays);
        out.add(new CurveNode(firstDays, df));
        for (Map.Entry<LocalDate, MarketQuote> e : byStart.entrySet()) {
            LocalDate start = e.getKey();
            LocalDate end = start.plusMonths(FUTURE_MONTHS);
            LocalDate next = byStart.higherKey(start);
            if (next != null) {
                if (Math.abs(ChronoUnit.DAYS.between(end, next)) > FUTURE_MAX_GAP_DAYS) {
                    throw new IllegalArgumentException("Futures are not consecutive after " + e.getValue().symbol()
                            + ": next start " + next);
                }
                end = next;
            }
            df *= YieldCurve.discountFactorFromRate(e.getValue().rate(),
                    YieldCurve.yearFraction(start, end, DaycountBasis.ACT_360), Compounding.SIMPLE);
            out.add(new CurveNode((int) ChronoUnit.DAYS.between(valuationDate, end), df, e.getValue()));
        }
        return out;
    }

    /**
     * Anni oltre l'ultimo future, dai tassi par di swap su un altro indice
     * (es. 6M per una curva a 3M): ai tassi si toglie la differenza con il
     * tasso par della curva dei future all'ultimo anno coperto, tenuta
     * costante. A quell'anno la curva resta quindi quella dei future.
     */
    private static List<CurveNode> swapsBeyondFutures(LocalDate valuationDate, TreeMap<Integer, MarketQuote> swaps,
            List<CurveNode> futureNodes) {
        int lastDays = futureNodes.stream().mapToInt(CurveNode::days).max().orElseThrow();
        double annuity = 0.0;
        double lastDf = 1.0;
        int year = 0;
        while (ChronoUnit.DAYS.between(valuationDate, valuationDate.plusYears(year + 1L)) <= lastDays) {
            year++;
            lastDf = discountFactor(valuationDate, futureNodes,
                    (int) ChronoUnit.DAYS.between(valuationDate, valuationDate.plusYears(year)));
            annuity += lastDf;                                                  // tau = 1 (30/360)
        }
        if (year == 0) {
            throw new IllegalArgumentException("Futures must cover at least one year to be extended with swaps.");
        }
        double basis = interpolateRate(swaps, 12 * year) - (1.0 - lastDf) / annuity;

        List<CurveNode> out = new ArrayList<>();
        for (int n = year + 1; n <= swaps.lastKey() / 12; n++) {
            double s = interpolateRate(swaps, 12 * n) - basis;
            double df = (1.0 - s * annuity) / (1.0 + s);
            if (!(df > 0.0)) {
                throw new IllegalStateException("Swap bootstrap failed at " + n + "Y: DF=" + df);
            }
            annuity += df;
            out.add(new CurveNode((int) ChronoUnit.DAYS.between(valuationDate, valuationDate.plusYears(n)), df,
                    swaps.get(12 * n)));                                        // null on interpolated years
        }
        return out;
    }

    /**
     * Stessa interpolazione della curva finita.
     */
    private static double discountFactor(LocalDate valuationDate, List<CurveNode> nodes, int days) {
        return YieldCurve.fromDiscountFactors(valuationDate, Currency.getInstance("EUR"), nodes).getDiscountFactor(days);
    }

    // ------------------------------------------------------------------ swaps
    /**
     * DF_n = (1 - S_n * A_{n-1}) / (1 + S_n * tau_n), A = sum of tau_k * DF_k
     * over the previous annual dates. basisDays = 0: tau = 1 for every year
     * (par swap, 30/360). basisDays = 360 or 365: tau = actual days of the year
     * / basisDays (OIS, fixed leg ACT/360 or ACT/365). Quotes are keyed by
     * months: year n reads the rate at 12 n months (quoted or interpolated).
     */
    private static List<CurveNode> bootstrapSwaps(LocalDate valuationDate, TreeMap<Integer, MarketQuote> swaps,
            double basisDays) {
        List<CurveNode> out = new ArrayList<>();
        int maxYears = swaps.lastKey() / 12;
        if (maxYears < 1) {
            throw new IllegalArgumentException("Swap/OIS quotes need at least a 1Y tenor");
        }
        double annuity = 0.0;
        LocalDate previous = valuationDate;
        for (int n = 1; n <= maxYears; n++) {
            LocalDate date = valuationDate.plusYears(n);
            double tau = basisDays > 0.0 ? ChronoUnit.DAYS.between(previous, date) / basisDays : 1.0;
            double s = interpolateRate(swaps, 12 * n);
            double df = (1.0 - s * annuity) / (1.0 + s * tau);
            if (!(df > 0.0)) {
                throw new IllegalStateException("Swap bootstrap failed at " + n + "Y: DF=" + df);
            }
            annuity += tau * df;
            int days = (int) ChronoUnit.DAYS.between(valuationDate, date);
            out.add(new CurveNode(days, df, swaps.get(12 * n)));     // null on interpolated years
            previous = date;
        }
        return out;
    }

    // ------------------------------------------------------------------ deposits
    private static List<CurveNode> depositNodes(LocalDate valuationDate, List<MarketQuote> depos, int dropFromDays) {
        List<CurveNode> out = new ArrayList<>();
        for (MarketQuote d : depos) {
            if (d.daycount() != DaycountBasis.ACT_360 && d.daycount() != DaycountBasis.ACT_365) {
                throw new IllegalArgumentException("Unsupported deposit day count: " + d.symbol());
            }
            if (d.compounding() != Compounding.SIMPLE) {
                throw new IllegalArgumentException("Deposit must use SIMPLE compounding: " + d.symbol());
            }
            LocalDate mat = YieldCurve.addOffset(valuationDate, d.tenorOffset());
            int days = (int) ChronoUnit.DAYS.between(valuationDate, mat);
            if (days <= 0) {
                throw new IllegalArgumentException("Deposit maturity must be positive: " + d.symbol());
            }
            if (days >= dropFromDays) {
                continue;   // covered by the long end
            }
            double tau = YieldCurve.yearFraction(valuationDate, mat, d.daycount());
            out.add(new CurveNode(days, YieldCurve.discountFactorFromRate(d.rate(), tau, Compounding.SIMPLE), d));
        }
        out.sort(Comparator.comparingInt(CurveNode::days));
        return out;
    }

    // ------------------------------------------------------------------ par yields
    /**
     * Semiannual grid 6M, 12M, ... up to the last quoted tenor. A par bond with
     * periodic coupon c satisfies: DF_n = (1 - c * A_{n-1}) / (1 + c), where
     * A_{n-1} is the sum of the DFs of all previous coupon dates. Grid dates up
     * to the last deposit use the deposit DFs (log-linear), so the join is
     * consistent. Par yields are interpolated linearly in tenor between quotes
     * (flat before the first quote).
     */
    private static List<CurveNode> bootstrapParYields(LocalDate valuationDate,
            TreeMap<Integer, MarketQuote> parYields,
            List<CurveNode> depoNodes, int cutoffDays,
            ParYieldConvention convention) {
        List<CurveNode> out = new ArrayList<>();
        int maxMonths = parYields.lastKey();
        double annuity = 0.0;

        for (int months = PAR_STEP_MONTHS; months <= maxMonths; months += PAR_STEP_MONTHS) {
            int days = (int) ChronoUnit.DAYS.between(valuationDate, valuationDate.plusMonths(months));

            if (days <= cutoffDays) {                       // covered by deposits
                annuity += interpolateDf(depoNodes, days);
                continue;
            }
            double y = interpolateRate(parYields, months);
            double c = (convention == ParYieldConvention.ANNUAL_EFFECTIVE)
                    ? Math.pow(1.0 + y, 0.5) - 1.0
                    : y / 2.0;
            double df = (1.0 - c * annuity) / (1.0 + c);
            if (!(df > 0.0)) {
                throw new IllegalStateException("Par-yield bootstrap failed at " + months + "M: DF=" + df);
            }
            annuity += df;
            out.add(new CurveNode(days, df, parYields.get(months)));   // null on interpolated grid points
        }
        return out;
    }

    // ------------------------------------------------------------------ zero rates
    private static List<CurveNode> zeroRateNodes(LocalDate valuationDate, List<MarketQuote> zeroRates, int cutoffDays) {
        List<CurveNode> out = new ArrayList<>();
        for (MarketQuote zr : zeroRates) {
            if (zr.daycount() != DaycountBasis.ACT_360 && zr.daycount() != DaycountBasis.ACT_365) {
                throw new IllegalArgumentException("Unsupported zero-rate day count: " + zr.symbol());
            }
            if (zr.compounding() != Compounding.COMPOUNDED && zr.compounding() != Compounding.CONTINUOUS) {
                throw new IllegalArgumentException(
                        "Zero rates must use COMPOUNDED or CONTINUOUS compounding: " + zr.symbol());
            }
            LocalDate mat = YieldCurve.addOffset(valuationDate, zr.tenorOffset());
            int days = (int) ChronoUnit.DAYS.between(valuationDate, mat);
            if (days <= 0) {
                throw new IllegalArgumentException("Zero-rate maturity must be positive: " + zr.symbol());
            }
            if (days <= cutoffDays) {
                continue;   // covered by deposits
            }
            double tau = YieldCurve.yearFraction(valuationDate, mat, zr.daycount());
            out.add(new CurveNode(days, YieldCurve.discountFactorFromRate(zr.rate(), tau, zr.compounding()), zr));
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers
    private static int tenorInMonths(MarketQuote q) {
        Offset o = q.tenorOffset();
        return switch (o.offsetType()) {
            case MONTHS ->
                (int) o.step();
            case YEARS ->
                (int) (12 * o.step());
            default ->
                throw new IllegalArgumentException("Tenor must be in months or years: " + q.symbol());
        };
    }

    /**
     * Quote at 'key' if present, otherwise linear interpolation (flat outside
     * the quoted range).
     */
    private static double interpolateRate(TreeMap<Integer, MarketQuote> quotes, int key) {
        MarketQuote exact = quotes.get(key);
        if (exact != null) {
            return exact.rate();
        }

        Map.Entry<Integer, MarketQuote> lo = quotes.floorEntry(key);
        Map.Entry<Integer, MarketQuote> hi = quotes.ceilingEntry(key);
        if (lo == null) {
            return hi.getValue().rate();
        }
        if (hi == null) {
            return lo.getValue().rate();
        }

        double w = (double) (key - lo.getKey()) / (hi.getKey() - lo.getKey());
        return lo.getValue().rate() + w * (hi.getValue().rate() - lo.getValue().rate());
    }

    /**
     * Log-linear DF between sorted nodes, with DF(0) = 1. 'days' must not
     * exceed the last node.
     */
    private static double interpolateDf(List<CurveNode> sorted, int days) {
        int prevDays = 0;
        double prevDf = 1.0;
        for (CurveNode n : sorted) {
            if (n.days() == days) {
                return n.df();
            }
            if (n.days() > days) {
                double w = (double) (days - prevDays) / (n.days() - prevDays);
                return prevDf * Math.pow(n.df() / prevDf, w);
            }
            prevDays = n.days();
            prevDf = n.df();
        }
        throw new IllegalStateException("Day " + days + " is beyond the last deposit node");
    }
}
