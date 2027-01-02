/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.engine.curve;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.NotionalPlan;
import org.softcaster.engine.enums.CashFlowStatus;
import org.softcaster.engine.enums.Compounding;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.Frequency;

/**
 * Projects the unfixed coupons of a floating-rate bond (e.g. CCT: Euribor 6M +
 * spread) from a projection curve, i.e. the curve bootstrapped from Euribor
 * deposits and IRS (see CurveBootstrapper).
 *
 * The projection curve is only used to read forward rates. Discounting is done
 * with another curve (ECB + spread): never shift the projection curve with the
 * Italian spread, the coupon rate does not contain Italian risk.
 *
 * Simplifications: single-curve forwards (no basis between tenors), no
 * convexity or timing adjustment, floor valued at its intrinsic value only.
 *
 */
public final class FloatingCouponProjector {

    private FloatingCouponProjector() {
    }

    /**
     * Contract terms of the floating-rate bond.
     *
     * @param spread margin over the index, decimal (0,003 = 30 bp)
     * @param floor minimum coupon rate (applied to index + spread), or null for
     * none
     * @param cap maximum coupon rate (applied to index + spread), or null for
     * none
     * @param indexMonths tenor of the index (6 for Euribor 6M)
     * @param fixingLagDays business days between the fixing of the index and
     * the start of the accrual period (2 for CCT: Euribor is set two business
     * days before the coupon starts). The index period itself starts on the
     * accrual start (Euribor spot = fixing + 2 business days)
     * @param accrualDaycount day count of the coupon (from the bond regulation)
     * @param frequency coupon frequency, only needed by the day count
     * calculator
     */
    public record Terms(double spread, Double floor, Double cap, int indexMonths, int fixingLagDays,
            DaycountBasis accrualDaycount, Frequency frequency) {

        /**
         * No cap.
         */
        public Terms(double spread, Double floor, int indexMonths, int fixingLagDays,
                DaycountBasis accrualDaycount, Frequency frequency) {
            this(spread, floor, null, indexMonths, fixingLagDays, accrualDaycount, frequency);
        }
    }

    /**
     * Returns a new list in which every coupon whose index is not fixed yet has
     * its interest recomputed. Coupons already fixed (index period starting on
     * or before the valuation date) are kept as stored.
     *
     * @param flows
     * @param projectionCurve
     * @param valuationDate
     * @param terms
     * @param outstandingBalance
     * @param shiftBusinessDays
     * @return
     */
    public static List<CashFlow> project(List<CashFlow> flows, DiscountCurve projectionCurve,
            LocalDate valuationDate, Terms terms, double outstandingBalance,
            BiFunction<LocalDate, Integer, LocalDate> shiftBusinessDays) {
        List<CashFlow> out = new ArrayList<>(flows.size());
        for (CashFlow cf : flows) {
            if (isFixed(cf, valuationDate, terms, shiftBusinessDays)) {
                out.add(cf);                                   
                continue;
            }
            
            out.add(projectCoupon(cf, projectionCurve, terms, outstandingBalance));
        }
        return out;
    }

    private static boolean isFixed(CashFlow cf, LocalDate valuationDate, Terms terms,
            BiFunction<LocalDate, Integer, LocalDate> shiftBusinessDays) {
        // shiftBusinessDays(date, n): date moved by n business days (negative = earlier). ADAPT: your TARGET calendar
        LocalDate fixingDate = shiftBusinessDays.apply(cf.accrualStart(), -terms.fixingLagDays());
        return !fixingDate.isAfter(valuationDate) || cf.cashFlowStatus() != CashFlowStatus.ESTIMATED;
    }

    /**
     * Annual rate (decimal, spread included) of the last fixed coupon, read
     * from its amount; the same coupons kept as stored by project count as
     * fixed.
     *
     * @throws IllegalArgumentException no fixed coupon in the schedule
     */
    public static double lastCouponRate(List<CashFlow> flows, LocalDate valuationDate, Terms terms,
            double outstandingBalance, BiFunction<LocalDate, Integer, LocalDate> shiftBusinessDays) {
        CashFlow last = flows.stream()
                .filter(cf -> isFixed(cf, valuationDate, terms, shiftBusinessDays))
                .max(Comparator.comparing(CashFlow::accrualStart))
                .orElseThrow(() -> new IllegalArgumentException("No fixed coupon to repeat"));
        return last.interest() / (outstandingBalance
                * terms.accrualDaycount().calculate(last.accrualStart(), last.accrualEnd(), terms.frequency()));
    }

    /**
     * Like project, but the coupons not fixed yet repeat the rate of the last
     * fixed one (no projection curve). Spread, floor and cap are already in
     * that rate.
     */
    public static List<CashFlow> repeatLastCoupon(List<CashFlow> flows, LocalDate valuationDate, Terms terms,
            double outstandingBalance, BiFunction<LocalDate, Integer, LocalDate> shiftBusinessDays) {
        double rate = lastCouponRate(flows, valuationDate, terms, outstandingBalance, shiftBusinessDays);
        return atRate(flows, rate, valuationDate, terms, outstandingBalance, shiftBusinessDays);
    }

    /**
     * Like project, but every coupon not fixed yet pays the given index rate
     * (e.g. the last published fixing) plus the spread, floored if the bond has
     * a floor.
     *
     * @param indexRate decimal, spread excluded
     */
    public static List<CashFlow> atIndexRate(List<CashFlow> flows, double indexRate, LocalDate valuationDate, Terms terms,
            double outstandingBalance, BiFunction<LocalDate, Integer, LocalDate> shiftBusinessDays) {
        return atRate(flows, couponRate(indexRate, terms), valuationDate, terms, outstandingBalance, shiftBusinessDays);
    }

    private static List<CashFlow> atRate(List<CashFlow> flows, double rate, LocalDate valuationDate, Terms terms,
            double outstandingBalance, BiFunction<LocalDate, Integer, LocalDate> shiftBusinessDays) {
        return flows.stream()
                .map(cf -> isFixed(cf, valuationDate, terms, shiftBusinessDays) ? cf
                : withRate(cf, rate, terms, outstandingBalance))
                .toList();
    }

    /**
     * Swap leg: like project, but the status alone decides. RECORDED and PAID
     * coupons are kept as stored, ESTIMATED ones are projected; an ESTIMATED
     * coupon whose period has already started is an error (its fixing is
     * missing), never valued at the stored estimate.
     *
     * @param flows coupons not paid yet; outstandingBalance = notional of the
     * period
     * @param projectionCurve
     * @param valuationDate
     * @param terms
     * @return
     */
    public static List<CashFlow> projectUnfixed(List<CashFlow> flows, DiscountCurve projectionCurve,
            LocalDate valuationDate, Terms terms) {
        List<CashFlow> out = new ArrayList<>(flows.size());
        for (CashFlow cf : flows) {
            if (cf.cashFlowStatus() != CashFlowStatus.ESTIMATED) {
                out.add(cf);
            } else {
                requireNotStarted(cf, valuationDate);
                out.add(projectCoupon(cf, projectionCurve, terms, cf.outstandingBalance()));
            }
        }
        return out;
    }

    /**
     * Swap leg whose notional follows a French plan recomputed at every reset,
     * as a floating-rate loan does: notionals of all the periods at the
     * projected rates (see NotionalPlan.replan, used by the end of day at each
     * fixing). Interests are left to projectUnfixed.
     *
     * @param flows the whole leg, in date order
     */
    public static List<CashFlow> projectNotionals(List<CashFlow> flows, DiscountCurve projectionCurve,
            LocalDate valuationDate, Terms terms) {
        List<CashFlow> out = flows;
        for (int k = 0; k < flows.size(); k++) {
            CashFlow cf = flows.get(k);
            if (cf.cashFlowStatus() == CashFlowStatus.ESTIMATED) {
                requireNotStarted(cf, valuationDate);
                out = NotionalPlan.replan(out, k, projectedRate(cf, projectionCurve, terms));
            }
        }
        return out;
    }

    private static void requireNotStarted(CashFlow cf, LocalDate valuationDate) {
        if (cf.accrualStart().isBefore(valuationDate)) {
            throw new IllegalStateException("Missing index fixing for the period " + cf.accrualStart() + " - "
                    + cf.accrualEnd() + ", already started on " + valuationDate);
        }
    }

    /**
     * Floating-rate loan: like projectUnfixed (the status decides), on the
     * outstanding principal of each period. Straight-line and bullet plans keep
     * their principal amounts; with a level installment (French plan) every
     * reset recomputes the installment on the remaining principal and number of
     * installments, as the end of day does when it fixes the rate, so the
     * principal amounts change too.
     *
     * @param flows the whole plan from the disbursement, in date order
     * @param projectionCurve
     * @param valuationDate
     * @param terms
     * @param principal principal at the disbursement
     * @param levelInstallment French plan
     * @return
     */
    public static List<CashFlow> projectLoan(List<CashFlow> flows, DiscountCurve projectionCurve,
            LocalDate valuationDate, Terms terms, double principal, boolean levelInstallment) {
        List<CashFlow> out = new ArrayList<>(flows.size());
        double balance = principal;
        for (int k = 0; k < flows.size(); k++) {
            CashFlow cf = flows.get(k);
            if (cf.cashFlowStatus() == CashFlowStatus.ESTIMATED) {
                requireNotStarted(cf, valuationDate);
                double rate = projectedRate(cf, projectionCurve, terms);
                cf = levelInstallment && cf.principal() > 0.
                        ? levelInstallment(flows, k, rate, balance)
                        : withRate(cf, rate, terms, balance);
            }
            balance = Math.max(balance - cf.principal(), 0.);
            out.add(new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(), cf.principal(), cf.interest(),
                    balance, cf.cashFlowStatus()));
        }
        return out;
    }

    /**
     * Installment k of a French plan at the given rate: the remaining estimated
     * installments repay the balance, less the principal of the later ones
     * already fixed (kept as stored).
     */
    private static CashFlow levelInstallment(List<CashFlow> flows, int k, double rate, double balance) {
        CashFlow cf = flows.get(k);
        int n = 1;
        double toAmortize = balance;
        for (CashFlow later : flows.subList(k + 1, flows.size())) {
            if (later.cashFlowStatus() == CashFlowStatus.ESTIMATED) {
                n++;
            } else {
                toAmortize -= later.principal();
            }
        }
        // periodic rate as in FrenchAmortizationStrategy
        long days = ChronoUnit.DAYS.between(cf.accrualStart(), cf.accrualEnd());
        double periodic = rate * Math.max(1, Math.round(days / (365.25 / 12))) / 12.;
        double interest = balance * periodic;
        double payment = periodic == 0. ? toAmortize / n : toAmortize * periodic / (1. - Math.pow(1. + periodic, -n));
        return new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(),
                n == 1 ? toAmortize : payment - interest, interest, cf.outstandingBalance(), cf.cashFlowStatus());
    }

    private static CashFlow projectCoupon(CashFlow cf, DiscountCurve projectionCurve, Terms terms, double outstandingBalance) {
        return withRate(cf, projectedRate(cf, projectionCurve, terms), terms, outstandingBalance);
    }

    /**
     * Forward index rate at the start of the period plus the spread, within
     * floor and cap.
     */
    private static double projectedRate(CashFlow cf, DiscountCurve projectionCurve, Terms terms) {
        LocalDate indexStart = cf.accrualStart();
        LocalDate indexEnd = indexStart.plusMonths(terms.indexMonths());

        // Euribor is a simple rate ACT/360 over its own tenor, whatever the bond day count is
        double forward = projectionCurve.getForwardRate(indexStart, indexEnd, DaycountBasis.ACT_360, Compounding.SIMPLE);

        return couponRate(forward, terms);
    }

    private static double couponRate(double indexRate, Terms terms) {
        double rate = indexRate + terms.spread();
        if (terms.floor() != null) {
            rate = Math.max(rate, terms.floor());
        }
        return terms.cap() == null ? rate : Math.min(rate, terms.cap());
    }

    private static CashFlow withRate(CashFlow cf, double rate, Terms terms, double outstandingBalance) {
        double yearFraction = terms.accrualDaycount().calculate(cf.accrualStart(), cf.accrualEnd(), terms.frequency());
        double interest = outstandingBalance * rate * yearFraction;                       // ADAPT: balance during the period

        return new CashFlow(cf.accrualStart(), cf.accrualEnd(), cf.paymentDate(),
                cf.principal(), interest, cf.outstandingBalance(), cf.cashFlowStatus());       // ADAPT: status of a projected flow
    }
}
