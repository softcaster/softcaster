package org.softcaster.core.data;

import jakarta.annotation.Resource;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Prezzi ufficiali di fine giornata (instrument_quote_hist).
 */
@Service("instrumentQuoteHistDAO")
public class InstrumentQuoteHistDAO {

    @Resource
    private InstrumentQuoteHistRepository repository;
    @Resource
    private InstrumentQuoteRepository quoteRepository;

    /**
     * Esito del salvataggio dei prezzi ufficiali.
     *
     * @param saved     prezzi nuovi
     * @param corrected prezzi del giorno gia' salvati e ora diversi
     * @param unchanged prezzi del giorno gia' salvati e uguali
     * @param excluded  quotazioni non salvate, con il motivo
     */
    public record SaveResult(int saved, int corrected, int unchanged, List<String> excluded) {
    }

    @Transactional(readOnly = true)
    public List<InstrumentQuoteHist> findByPriceDate(LocalDate date) {
        return repository.findByPriceDateOrderByCode(date);
    }

    /**
     * Quotazioni che servono alla chiusura del giorno (posizioni aperte,
     * sottostanti, consegnabili, cambi).
     */
    @Transactional(readOnly = true)
    public List<String> findCodesNeeded(LocalDate date) {
        return repository.findCodesNeeded(date);
    }

    /**
     * Quotazioni che servono alla chiusura del giorno e non hanno un prezzo
     * ufficiale di quel giorno.
     */
    @Transactional(readOnly = true)
    public List<String> findMissing(LocalDate date) {
        Set<String> official = repository.findByPriceDateOrderByCode(date).stream()
                .filter(h -> h.getBid() > 0.)
                .map(InstrumentQuoteHist::getCode)
                .collect(Collectors.toSet());
        return repository.findCodesNeeded(date).stream().filter(code -> !official.contains(code)).toList();
    }

    /**
     * Salva come ufficiali i prezzi di instrument_quote che si riferiscono al
     * giorno indicato; quelli di un altro giorno, senza data o a zero restano
     * fuori. Un prezzo ufficiale gia' salvato dello stesso giorno si corregge.
     */
    @Transactional
    public SaveResult saveOfficial(LocalDate date) {
        Objects.requireNonNull(date, "date");
        Map<Integer, InstrumentQuoteHist> existing = new HashMap<>();
        for (InstrumentQuoteHist h : repository.findByPriceDateOrderByCode(date)) {
            existing.put(h.getInstrumentQuote(), h);
        }
        int saved = 0;
        int corrected = 0;
        int unchanged = 0;
        List<String> excluded = new ArrayList<>();
        for (InstrumentQuote quote : quoteRepository.findAll(Sort.by("code"))) {
            String reason = exclusion(quote, date);
            if (reason != null) {
                excluded.add(quote.getCode() + ": " + reason);
                continue;
            }
            InstrumentQuoteHist official = existing.get(quote.getIdInstrumentQuote());
            if (official == null) {
                repository.save(new InstrumentQuoteHist(quote));
                saved++;
            } else if (official.samePrice(quote)) {
                unchanged++;
            } else {
                official.update(quote);
                repository.save(official);
                corrected++;
            }
        }
        return new SaveResult(saved, corrected, unchanged, excluded);
    }

    /**
     * Perche' una quotazione non puo' essere il prezzo ufficiale del giorno,
     * null se puo'.
     */
    public static String exclusion(InstrumentQuote quote, LocalDate date) {
        if (quote.getBid() == null || quote.getAsk() == null || quote.getBid() <= 0.) {
            return "no price";
        }
        if (quote.getPriceDate() == null) {
            return "price date unknown";
        }
        if (!quote.getPriceDate().equals(date)) {
            return "price of " + quote.getPriceDate();
        }
        return null;
    }
}
