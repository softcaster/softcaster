/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.engine.analytics;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.softcaster.engine.cashflow.CashFlow;
import org.softcaster.engine.cashflow.CashFlowHelper;
import org.softcaster.engine.curve.DiscountCurve;

import org.softcaster.engine.dto.XRBForwardInput;
import org.softcaster.engine.dto.XRBForwardResult;
import org.softcaster.engine.dto.CashFlowSchedule;
import org.softcaster.engine.dto.DeliverableAnalysis;
import org.softcaster.engine.dto.DeliverableBond;
import org.softcaster.engine.dto.DeliveryOptionResult;
import org.softcaster.engine.enums.DaycountBasis;
import org.softcaster.engine.enums.YieldConvention;
// + import di CashFlow e CashFlowHelper dai rispettivi package

/**
 * Pricer per bond future (es. Mini BTP 10y) e bond forward OTC (paniere di un
 * titolo con CF = 1).
 *
 * Per ogni titolo del paniere, con P(d) = DF della curva repo alla data d:
 *
 * dirty spot = clean + rateo(valuationDate) dirty forward = dirty spot *
 * P(valuation) / P(delivery) cedole cap. = somma c_i * P(pagamento_i) /
 * P(delivery) clean forward = dirty forward - cedole cap. - rateo(deliveryDate)
 * prezzo teorico = clean forward / CF
 *
 * Il rapporto P(a)/P(b) funziona sia con curve che partono da oggi sia con
 * curve che partono dalla valuationDate.
 *
 * Il prezzo teorico del future e' quello del CTD: - senza prezzo quotato: il
 * titolo con prezzo teorico minimo (il piu' conveniente da consegnare); - con
 * prezzo quotato: il titolo con implied repo massimo (convenzione di mercato).
 *
 * Implied repo: per definizione un tasso unico a interesse semplice su
 * repoDaycount, soluzione esatta di dirty * (1 + R t) = invoice + somma c_i *
 * (1 + R t_i), invoice = F * CF + rateo(delivery): R = (invoice + somma c_i -
 * dirty) / (dirty * t - somma c_i * t_i)
 *
 * Non considerati nel prezzo teorico: opzioni del venditore (il MBTP e' regolato per cassa;
 * per i future a consegna fisica l'opzione di qualita' e' in {@link #deliveryOption}),
 * aggiustamento di convessita' dei margini giornalieri, arrotondamento
 * dell'EDSP al tick, repo special del singolo titolo (la stessa curva vale per
 * tutto il paniere).
 */
public final class XRBForwardPricer implements Pricer<XRBForwardInput, XRBForwardResult> {

    /**
     * 1 basis point.
     */
    private static final double BP = 0.0001;

    @Override
    public XRBForwardResult calculate(XRBForwardInput in) {
        List<DeliverableAnalysis> analyses = in.deliverables().stream()
                .map(d -> analyse(d, in))
                .toList();

        DeliverableAnalysis ctd = selectCtd(analyses, in.quotedFuturePrice() != null);

        return new XRBForwardResult(
                in.instrumentId(),
                in.valuationDate(),
                in.deliveryDate(),
                ctd.theoreticalPrice(),
                termRepoRate(in),
                ctd.isin(),
                analyses);
    }

    /**
     * Tasso repo semplice implicito nella curva tra valuationDate e
     * deliveryDate.
     */
    static double termRepoRate(XRBForwardInput in) {
        DiscountCurve curve = in.repoCurve();
        double growth = curve.getDiscountFactor(in.valuationDate()) / curve.getDiscountFactor(in.deliveryDate());
        double t = in.repoDaycount().calculate(in.valuationDate(), in.deliveryDate(), null);
        return (growth - 1.0) / t;
    }

    /**
     * Analisi di un singolo titolo del paniere.
     */
    DeliverableAnalysis analyse(DeliverableBond d, XRBForwardInput in) {
        LocalDate valuation = in.valuationDate();
        LocalDate delivery = in.deliveryDate();
        DiscountCurve curve = in.repoCurve();
        DaycountBasis repoDc = in.repoDaycount();
        CashFlowSchedule s = d.schedule();

        double dfDelivery = curve.getDiscountFactor(delivery);
        double growth = curve.getDiscountFactor(valuation) / dfDelivery;
        double t = repoDc.calculate(valuation, delivery, null);   // solo per l'implied repo

        // stessa funzione di rateo usata per i bond (CashFlowHelper): a una data di stacco vale 0
        double accruedSpot = CashFlowHelper.calculateAccruedInterest(s.flows(), valuation, s.daycount(), s.frequency());
        double accruedDelivery = CashFlowHelper.calculateAccruedInterest(s.flows(), delivery, s.daycount(), s.frequency());

        // cedole pagate dopo il regolamento a pronti ed entro la data a termine (inclusa)
        double couponSum = 0.0;
        double couponTimeWeighted = 0.0;
        double couponsCapitalized = 0.0;
        for (CashFlow cf : s.flows()) {
            LocalDate pay = cf.paymentDate();
            if (pay.isAfter(valuation) && !pay.isAfter(delivery)) {
                couponsCapitalized += cf.interest() * curve.getDiscountFactor(pay) / dfDelivery;
                // per l'implied repo
                couponSum += cf.interest();
                couponTimeWeighted += cf.interest() * repoDc.calculate(pay, delivery, null);
            }
        }

        double dirtySpot = d.cleanPrice() + accruedSpot;
        double dirtyForward = dirtySpot * growth;

        // analisi del titolo al prezzo a pronti: stesse funzioni di XRBPricer
        double yield = CashFlowHelper.calculateYtm(s.flows(), d.cleanPrice(), valuation,
                s.daycount(), s.compounding(), s.frequency());
        double modifiedDuration = CashFlowHelper.calculateModifiedDuration(s.flows(), yield, valuation,
                s.daycount(), s.compounding(), s.frequency());
        // CashFlowHelper capitalizza su base annua; per il CTD si usa la convenzione di
        // mercato del titolo (es. semestrale per CGB/UST/BTP), la stessa di XRBPricer con
        // YieldConvention.COUPON_FREQUENCY: i DV01 sono confrontabili (hedge ratio)
        int periods = CashFlowHelper.yieldPeriodsPerYear(YieldConvention.COUPON_FREQUENCY,
                s.compounding(), s.frequency());
        modifiedDuration = CashFlowHelper.toConventionModifiedDuration(modifiedDuration, yield, periods);
        yield = CashFlowHelper.toConventionYield(yield, periods);
        double dv01 = dirtySpot * modifiedDuration * BP;
        double forwardClean = dirtyForward - couponsCapitalized - accruedDelivery;
        double theoretical = forwardClean / d.conversionFactor();

        Double grossBasis = null;
        Double netBasis = null;
        Double impliedRepo = null;
        Double futurePrice = in.quotedFuturePrice();
        if (futurePrice != null) {
            double adjustedFuture = futurePrice * d.conversionFactor();
            double invoice = adjustedFuture + accruedDelivery;
            grossBasis = d.cleanPrice() - adjustedFuture;
            netBasis = forwardClean - adjustedFuture;
            double denominator = dirtySpot * t - couponTimeWeighted;
            if (denominator > 0) {
                impliedRepo = (invoice + couponSum - dirtySpot) / denominator;
            }
        }

        return new DeliverableAnalysis(d.isin(), d.conversionFactor(), d.cleanPrice(),
                yield, modifiedDuration, dv01, accruedSpot, accruedDelivery, couponsCapitalized, forwardClean, theoretical,
                grossBasis, netBasis, impliedRepo);
    }

    // ------------------------------------------------------------------------
    // -- Opzione di qualita' (consegna fisica: ZF, ZN, CGB, FBTP...)
    // ------------------------------------------------------------------------

    /**
     * Punti della griglia di integrazione su [-GRID_SD, +GRID_SD] deviazioni standard.
     */
    private static final int GRID_POINTS = 401;
    private static final double GRID_SD = 6.0;

    /**
     * Opzione di qualita' del venditore, modello a un fattore.
     *
     * Alla consegna ogni titolo del paniere vale P_i(D) = prezzo secco alla data di consegna al
     * rendimento a termine del titolo (dal prezzo a termine di {@link #calculate}) piu' D, con D
     * spostamento parallelo dei rendimenti nella convenzione del titolo (semestrale per UST/BTP),
     * D ~ N(0, sigma^2 T), T = anni ACT/365 fino alla consegna. Il venditore consegna il titolo
     * con P_i/CF_i minimo:
     *
     * valore opzione = min_i E[P_i/CF_i] - E[min_i P_i/CF_i]  (>= 0)
     *
     * La convessita' di ciascun titolo compare in entrambi i termini e si elide: con sigma = 0
     * l'opzione vale 0. Prezzo corretto = prezzo teorico senza opzione - valore opzione.
     * Non considerati: opzione di fine mese / wild card, rotazione della curva del paniere
     * (spread tra i titoli costanti), opzione sui tempi (la consegna e' gia' l'ultimo giorno).
     *
     * @param in input usato per {@code base}
     * @param base risultato di {@link #calculate(XRBForwardInput)} sullo stesso input
     * @param normalVolatility volatilita' normale annua dei rendimenti (decimale: 0.009 = 90 bp)
     */
    public DeliveryOptionResult deliveryOption(XRBForwardInput in, XRBForwardResult base, double normalVolatility) {
        if (normalVolatility < 0) {
            throw new IllegalArgumentException("Yield volatility must not be negative: " + normalVolatility);
        }
        LocalDate delivery = in.deliveryDate();
        double horizon = DaycountBasis.ACT_365.calculate(in.valuationDate(), delivery, null);
        double sd = normalVolatility * Math.sqrt(horizon);

        List<DeliveryPrices> bonds = new ArrayList<>();
        for (DeliverableBond d : in.deliverables()) {
            DeliverableAnalysis a = base.deliverables().stream()
                    .filter(x -> x.isin().equals(d.isin())).findFirst().orElseThrow();
            bonds.add(new DeliveryPrices(d, a, delivery));
        }

        // griglia di D con pesi della normale (normalizzati); con sd = 0 un solo punto
        int n = sd > 0 ? GRID_POINTS : 1;
        double[] shifts = new double[n];
        double[] weights = new double[n];
        double total = 0;
        for (int k = 0; k < n; k++) {
            double z = n == 1 ? 0 : -GRID_SD + 2 * GRID_SD * k / (n - 1);
            shifts[k] = z * sd;
            weights[k] = Math.exp(-0.5 * z * z);
            total += weights[k];
        }
        for (int k = 0; k < n; k++) {
            weights[k] /= total;
        }

        int m = bonds.size();
        double[] expected = new double[m];
        double[] probability = new double[m];
        double expectedCheapest = 0;
        double cheapestUp = 0;
        double cheapestDown = 0;
        for (int k = 0; k < n; k++) {
            double min = Double.MAX_VALUE;
            double minUp = Double.MAX_VALUE;
            double minDown = Double.MAX_VALUE;
            int argMin = 0;
            for (int i = 0; i < m; i++) {
                DeliveryPrices b = bonds.get(i);
                double v = b.futureEquivalent(shifts[k]);
                expected[i] += weights[k] * v;
                if (v < min) {
                    min = v;
                    argMin = i;
                }
                minUp = Math.min(minUp, b.futureEquivalent(shifts[k] + BP));
                minDown = Math.min(minDown, b.futureEquivalent(shifts[k] - BP));
            }
            probability[argMin] += weights[k];
            expectedCheapest += weights[k] * min;
            cheapestUp += weights[k] * minUp;
            cheapestDown += weights[k] * minDown;
        }

        double minExpected = Double.MAX_VALUE;
        for (double e : expected) {
            minExpected = Math.min(minExpected, e);
        }
        double optionValue = Math.max(0.0, minExpected - expectedCheapest);
        double noOption = base.deliverables().stream()
                .mapToDouble(DeliverableAnalysis::theoreticalPrice).min().orElseThrow();
        double adjusted = noOption - optionValue;
        Double basis = in.quotedFuturePrice() == null ? null : in.quotedFuturePrice() - adjusted;

        // DV01 a termine: del future con opzione e del CTD attuale (senza opzione)
        DeliveryPrices ctd = bonds.stream().filter(b -> b.isin().equals(base.ctdIsin())).findFirst().orElseThrow();
        double dv01WithOption = (cheapestDown - cheapestUp) / 2;
        double dv01Ctd = (ctd.futureEquivalent(-BP) - ctd.futureEquivalent(BP)) / 2;
        double dv01Ratio = dv01Ctd > 0 ? dv01WithOption / dv01Ctd : 1.0;

        List<DeliveryOptionResult.CtdProbability> probabilities = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            probabilities.add(new DeliveryOptionResult.CtdProbability(bonds.get(i).isin(), probability[i]));
        }
        return new DeliveryOptionResult(normalVolatility, horizon, noOption, expectedCheapest, optionValue,
                adjusted, basis, probabilities, dv01Ratio, base.futureDv01() * dv01Ratio);
    }

    /**
     * Prezzo secco alla consegna di un titolo del paniere in funzione dello spostamento del
     * rendimento a termine (nella convenzione del titolo), diviso per il fattore di conversione.
     */
    private static final class DeliveryPrices {

        private final String isin;
        private final CashFlowSchedule schedule;
        private final double conversionFactor;
        private final LocalDate delivery;
        private final int periods;
        private final double forwardYield;      // convenzione del titolo

        DeliveryPrices(DeliverableBond d, DeliverableAnalysis a, LocalDate delivery) {
            this.isin = d.isin();
            this.schedule = d.schedule();
            this.conversionFactor = d.conversionFactor();
            this.delivery = delivery;
            this.periods = CashFlowHelper.yieldPeriodsPerYear(YieldConvention.COUPON_FREQUENCY,
                    schedule.compounding(), schedule.frequency());
            double annual = CashFlowHelper.calculateYtm(schedule.flows(), a.forwardCleanPrice(), delivery,
                    schedule.daycount(), schedule.compounding(), schedule.frequency());
            this.forwardYield = CashFlowHelper.toConventionYield(annual, periods);
        }

        String isin() {
            return isin;
        }

        double futureEquivalent(double shift) {
            double annual = CashFlowHelper.toAnnualYield(forwardYield + shift, periods);
            double clean = CashFlowHelper.calculatePrice(schedule.flows(), annual, delivery,
                    schedule.daycount(), schedule.compounding(), schedule.frequency());
            return clean / conversionFactor;
        }
    }

    private static DeliverableAnalysis selectCtd(List<DeliverableAnalysis> analyses, boolean hasQuote) {
        if (hasQuote) {
            // implied repo massimo; i titoli senza implied repo calcolabile vengono esclusi
            return analyses.stream()
                    .filter(a -> a.impliedRepo() != null)
                    .max(Comparator.comparingDouble(DeliverableAnalysis::impliedRepo))
                    .orElseThrow(() -> new IllegalStateException("Implied repo non calcolabile per nessun titolo"));
        }
        return analyses.stream()
                .min(Comparator.comparingDouble(DeliverableAnalysis::theoreticalPrice))
                .orElseThrow();
    }
}
