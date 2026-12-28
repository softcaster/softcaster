package org.softcaster.core.data;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Interest rate swap (irs_master_data).
 */
@Repository("irsMasterDataDAO")
public class IrsMasterDataDAO extends AbstractMasterDataDAO<IrsMasterData, IrsMasterDataRepository> {

    public IrsMasterDataDAO(IrsMasterDataRepository repository) {
        super(repository);
    }

    /**
     * Nuovo swap con i flussi delle due gambe. Il codice contiene l'id, che la
     * sequence assegna al salvataggio: si salva con un codice provvisorio e si
     * aggiorna nella stessa transazione.
     */
    @Transactional
    public IrsMasterData create(IrsMasterData irs) {
        if (irs.getIdMasterData() != null) {
            throw new IllegalArgumentException("Swap " + irs.getCode() + " already saved");
        }
        irs.setCode("NEW-" + UUID.randomUUID().toString().substring(0, 18));
        IrsMasterData saved = repository.saveAndFlush(irs);
        saved.setCode(saved.contractCode());
        return saved;
    }

    @Transactional(readOnly = true)
    public IrsMasterData getByCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Missing swap code");
        }
        return repository.findByCodeWithCashFlows(code)
                .orElseThrow(() -> new NoSuchElementException("Swap not found: " + code));
    }

    @Transactional(readOnly = true)
    public IrsMasterData getById(Integer id) {
        return repository.findByIdWithCashFlows(id)
                .orElseThrow(() -> new NoSuchElementException("Swap not found: " + id));
    }

    /**
     * Tutti gli swap, piu' recenti per primi, con i flussi.
     */
    @Transactional(readOnly = true)
    @Override
    public List<IrsMasterData> findAll() {
        return repository.findAllWithCashFlows();
    }
}
