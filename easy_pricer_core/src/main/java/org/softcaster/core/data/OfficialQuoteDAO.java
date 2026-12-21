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
 * Prezzi ufficiali (official_instrument_quote), uno per quotazione e data ufficiale.
 */
@Service("officialQuoteDAO")
public class OfficialQuoteDAO {

    @Resource
    private OfficialQuoteRepository repository;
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
    public List<OfficialQuote> findByOfficialDate(LocalDate date) {
        return repository.findByOfficialDateOrderByCode(date);
    }

    /**
     * Prezzo ufficiale di una quotazione in un giorno, null se manca.
     */
    @Transactional(readOnly = true)
    public OfficialQuote find(Integer instrumentQuoteId, LocalDate date) {
        return repository.findByInstrumentQuoteAndOfficialDate(instrumentQuoteId, date);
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
        Set<String> official = repository.findByOfficialDateOrderByCode(date).stream()
                .filter(h -> h.getBid() > 0.)
                .map(OfficialQuote::getCode)
                .collect(Collectors.toSet());
        return repository.findCodesNeeded(date).stream().filter(code -> !official.contains(code)).toList();
    }

    /**
     * Quotazioni che possono diventare ufficiali solo con la conferma
     * dell'utente: hanno un prezzo, ma di un altro giorno o senza data, e il
     * giorno non ha ancora il loro prezzo ufficiale (o ce l'ha diverso, per
     * quelle senza data).
     */
    @Transactional(readOnly = true)
    public List<InstrumentQuote> findToConfirm(LocalDate date) {
        Map<Integer, OfficialQuote> official = repository.findByOfficialDateOrderByCode(date).stream()
                .collect(Collectors.toMap(OfficialQuote::getInstrumentQuote, h -> h));
        return quoteRepository.findAll(Sort.by("code")).stream()
                .filter(q -> hasPrice(q) && !date.equals(q.getPriceDate()))
                .filter(q -> {
                    OfficialQuote h = official.get(q.getIdInstrumentQuote());
                    return h == null || (q.getPriceDate() == null && !h.samePrice(q));
                }).toList();
    }

    /**
     * Salva come ufficiali del giorno i prezzi di instrument_quote. Quelli di
     * un altro giorno o senza data entrano solo se confermati dall'utente, e
     * price_date conserva la data vera; quelli a zero restano fuori. Un prezzo
     * ufficiale gia' salvato si corregge.
     *
     * @param date      data ufficiale
     * @param confirmed id delle quotazioni di un altro giorno confermate
     */
    @Transactional
    public SaveResult saveOfficial(LocalDate date, Set<Integer> confirmed) {
        Objects.requireNonNull(date, "date");
        Map<Integer, OfficialQuote> existing = new HashMap<>();
        for (OfficialQuote h : repository.findByOfficialDateOrderByCode(date)) {
            existing.put(h.getInstrumentQuote(), h);
        }
        int saved = 0;
        int corrected = 0;
        int unchanged = 0;
        List<String> excluded = new ArrayList<>();
        for (InstrumentQuote quote : quoteRepository.findAll(Sort.by("code"))) {
            OfficialQuote official = existing.get(quote.getIdInstrumentQuote());
            if (official != null && official.samePrice(quote)) {
                unchanged++;
                continue;
            }
            String reason = exclusion(quote, date);
            if (reason != null && !(hasPrice(quote) && confirmed.contains(quote.getIdInstrumentQuote()))) {
                excluded.add(quote.getCode() + ": " + reason
                        + (official == null ? "" : " (the official price already saved stays)"));
                continue;
            }
            if (official == null) {
                repository.save(new OfficialQuote(quote, date));
                saved++;
            } else {
                official.update(quote);
                repository.save(official);
                corrected++;
            }
        }
        return new SaveResult(saved, corrected, unchanged, excluded);
    }

    private static boolean hasPrice(InstrumentQuote quote) {
        return quote.getBid() != null && quote.getAsk() != null && quote.getBid() > 0.;
    }

    /**
     * Perche' una quotazione non puo' diventare il prezzo ufficiale del giorno
     * senza conferma, null se puo'.
     */
    public static String exclusion(InstrumentQuote quote, LocalDate date) {
        if (!hasPrice(quote)) {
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