package org.softcaster.easy_pricer_srv.services;

import java.time.LocalDate;
import java.util.List;
import org.softcaster.core.data.FloatingRateTerms;
import org.softcaster.core.data.MarketQuote;
import org.softcaster.core.data.MarketQuoteDAO;
import org.softcaster.core.data.RefRateIndex;
import org.softcaster.easy_pricer_mds_core.Calendar;
import org.softcaster.easy_pricer_mds_core.MarketDataService;
import org.softcaster.easy_pricer_mds_core.calc.RateFixing;
import org.softcaster.easy_pricer_srv.dto.CurrentRateDto;
import org.softcaster.engine.cashflow.PaymentPeriod;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Tasso corrente di un piano variabile (mutuo o gamba di uno swap) dal fixing
 * dell'indice.
 */
@Service
public class CurrentRateService {

    @Autowired
    private MarketQuoteDAO marketQuoteDAO;
    @Autowired
    @Qualifier("marketDataService")
    private MarketDataService marketDataService;

    /**
     * Inizio del periodo che vale per il tasso corrente: quello in corso alla
     * data ufficiale o, se il contratto non e' partito, il primo se il suo
     * fixing c'e' gia'. Null se nessun periodo e' fissato.
     */
    public LocalDate currentPeriodStart(List<PaymentPeriod> periods, FloatingRateTerms terms, Calendar calendar) {
        LocalDate official = marketDataService.getOfficialDate();
        List<LocalDate> starts = periods.stream().map(PaymentPeriod::accrualStart).sorted().toList();
        return starts.stream().filter(d -> !d.isAfter(official)).reduce((a, b) -> b)
                .orElseGet(() -> RateFixing.fixingDate(starts.get(0), terms, calendar).isAfter(official) ? null : starts.get(0));
    }

    /**
     * Tasso corrente dal fixing dell'indice (market_quote): quello del periodo
     * in corso, alla sua data di fixing; se nessun periodo e' fissato l'ultimo
     * pubblicato, come stima. Un fixing mancante e' un errore.
     */
    public CurrentRateDto currentRate(List<PaymentPeriod> periods, FloatingRateTerms terms, Calendar calendar) {
        RefRateIndex index = terms.getProjectionIndex();
        String name = index.getCode() + " " + index.getTenor().getCode();
        Integer series = index.getMarketQuoteDefinition().getMarketQuoteDefinitionId();
        LocalDate start = currentPeriodStart(periods, terms, calendar);
        LocalDate date = start == null ? marketDataService.getOfficialDate() : RateFixing.fixingDate(start, terms, calendar);
        MarketQuote fixing = start == null ? marketQuoteDAO.findLatestQuote(series, date) : marketQuoteDAO.findQuote(series, date);
        if (fixing == null || fixing.getPrice() == null) {
            throw new IllegalArgumentException("Missing " + name + " fixing " + (start == null ? "up to " : "of ") + date
                    + ": load it or type the current rate");
        }
        double indexRate = fixing.getPrice().doubleValue();
        // arrotondato: 0.02972 + 0.012 non e' esattamente 0.04172
        double annualRate = Math.round(RateFixing.couponRate(indexRate, terms) * 1e10) / 1e8;
        return new CurrentRateDto(annualRate, name, indexRate, fixing.getBusinessDate(), start == null);
    }
}