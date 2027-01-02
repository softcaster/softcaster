package org.softcaster.core.data;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gruppi di copertura (hedge_group, hedge_group_item).
 */
@Repository("hedgeGroupDAO")
public class HedgeGroupDAO {

    private final HedgeGroupRepository repository;

    public HedgeGroupDAO(HedgeGroupRepository repository) {
        this.repository = repository;
    }

    /**
     * Nuovo gruppo. Il codice contiene l'id (HG-1), che la sequence assegna al
     * salvataggio: come per i contratti OTC, codice provvisorio e poi quello
     * definitivo nella stessa transazione.
     */
    @Transactional
    public HedgeGroup create(HedgeGroup group) {
        group.setCode("NEW-" + UUID.randomUUID().toString().substring(0, 18));
        HedgeGroup saved = repository.saveAndFlush(group);
        saved.setCode("HG-" + saved.getHedgeGroupId());
        return saved;
    }

    @Transactional(readOnly = true)
    public HedgeGroup getById(Integer id) {
        return repository.findByHedgeGroupId(id).orElseThrow(() -> new NoSuchElementException("Hedge group not found: " + id));
    }

    /**
     * Tutti i gruppi, piu' recenti per primi.
     */
    @Transactional(readOnly = true)
    public List<HedgeGroup> findAll() {
        return repository.findAllByOrderByHedgeGroupIdDesc();
    }

    @Transactional(readOnly = true)
    public List<HedgeGroup> findActive() {
        return repository.findByEndDateIsNull();
    }
}