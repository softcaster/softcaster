package org.softcaster.core.data;

import jakarta.annotation.Resource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Curve ufficiali (official_yield_curve_item), intere, una per data ufficiale.
 */
@Service("officialYieldCurveItemDAO")
public class OfficialYieldCurveItemDAO {

    @Resource
    private OfficialYieldCurveItemRepository repository;
    @Resource
    private YieldCurveEntityRepository curveRepository;

    /**
     * Confronto tra i tassi del buffer e quelli ufficiali del giorno.
     *
     * @param id        id della curva
     * @param code      codice
     * @param provider  provider, vuoto per le curve caricate a mano
     * @param priceDate giorno dei tassi del buffer, null se non noto
     * @param nodes     numero di nodi nel buffer
     * @param official  il giorno ha la curva ufficiale
     * @param changed   la curva ufficiale e' diversa dal buffer
     * @param needed    serve alla chiusura
     */
    public record CurveStatus(Integer id, String code, String provider, LocalDate priceDate, int nodes, boolean official,
            boolean changed, boolean needed) {

        /**
         * Perche' la curva non puo' diventare ufficiale senza conferma, null se
         * puo'.
         */
        public String exclusion(LocalDate date) {
            if (nodes == 0) {
                return "no rates";
            }
            if (priceDate == null) {
                return "rate date unknown";
            }
            return priceDate.equals(date) ? null : "rates of " + priceDate;
        }

        /**
         * Puo' diventare ufficiale solo con la conferma dell'utente.
         */
        public boolean toConfirm(LocalDate date) {
            return nodes > 0 && exclusion(date) != null && (!official || (priceDate == null && changed));
        }
    }

    /**
     * Nodi ufficiali di una curva in un giorno, vuoto se la curva non c'e'.
     */
    @Transactional(readOnly = true)
    public List<YieldCurveItem> findItems(Integer yieldCurveId, LocalDate date) {
        return repository.findByYieldCurveAndOfficialDateOrderByIdOfficialYieldCurveItem(yieldCurveId, date).stream()
                .map(OfficialYieldCurveItem::toItem).toList();
    }

    @Transactional(readOnly = true)
    public Set<String> findCodesNeeded() {
        return new HashSet<>(repository.findCodesNeeded());
    }

    /**
     * Curve che servono alla chiusura e non hanno i tassi ufficiali del giorno.
     */
    @Transactional(readOnly = true)
    public List<String> findMissing(LocalDate date) {
        return findStatus(date).stream().filter(s -> s.needed() && !s.official()).map(CurveStatus::code).toList();
    }

    @Transactional(readOnly = true)
    public List<CurveStatus> findStatus(LocalDate date) {
        Map<Integer, List<OfficialYieldCurveItem>> official = repository.findByOfficialDate(date).stream()
                .collect(Collectors.groupingBy(OfficialYieldCurveItem::getYieldCurve));
        Set<String> needed = findCodesNeeded();
        return curveRepository.findAll(Sort.by("code")).stream()
                .map(c -> status(c, official.get(c.getIdYieldCurve()), needed.contains(c.getCode()))).toList();
    }

    private static CurveStatus status(YieldCurveEntity curve, List<OfficialYieldCurveItem> official, boolean needed) {
        return new CurveStatus(curve.getIdYieldCurve(), curve.getCode(), curve.getProvider(), curve.findPriceDate(),
                curve.getItems().size(), official != null, official != null && !sameRates(curve, official), needed);
    }

    private static boolean sameRates(YieldCurveEntity curve, List<OfficialYieldCurveItem> official) {
        Map<String, YieldCurveItem> items = new HashMap<>();
        for (YieldCurveItem item : curve.getItems()) {
            items.put(item.getRic(), item);
        }
        return items.size() == official.size() && official.stream().allMatch(o -> o.sameRate(items.get(o.getRic())));
    }

    /**
     * Salva come ufficiali del giorno le curve del buffer. Quelle con i tassi
     * di un altro giorno o senza data entrano solo se confermate dall'utente, e
     * price_date conserva la data vera. Una curva ufficiale gia' salvata si
     * sostituisce tutta.
     *
     * @param date      data ufficiale
     * @param confirmed id delle curve di un altro giorno confermate
     */
    @Transactional
    public OfficialQuoteDAO.SaveResult saveOfficial(LocalDate date, Set<Integer> confirmed) {
        Objects.requireNonNull(date, "date");
        LocalDateTime now = LocalDateTime.now();
        int saved = 0;
        int corrected = 0;
        int unchanged = 0;
        List<String> excluded = new ArrayList<>();
        for (YieldCurveEntity curve : curveRepository.findAll(Sort.by("code"))) {
            Integer id = curve.getIdYieldCurve();
            List<OfficialYieldCurveItem> existing = repository.findByYieldCurveAndOfficialDateOrderByIdOfficialYieldCurveItem(id, date);
            CurveStatus status = status(curve, existing.isEmpty() ? null : existing, false);
            if (status.official() && !status.changed()) {
                unchanged++;
                continue;
            }
            String reason = status.exclusion(date);
            if (reason != null && !(status.nodes() > 0 && confirmed.contains(id))) {
                excluded.add(curve.getCode() + ": " + reason
                        + (status.official() ? " (the official curve already saved stays)" : ""));
                continue;
            }
            if (status.official()) {
                repository.deleteCurve(id, date);
                corrected++;
            } else {
                saved++;
            }
            repository.saveAll(curve.getItems().stream()
                    .map(item -> new OfficialYieldCurveItem(id, item, date, now)).toList());
        }
        return new OfficialQuoteDAO.SaveResult(saved, corrected, unchanged, excluded);
    }
}