package org.softcaster.core.data;

import java.util.List;
import jakarta.annotation.Resource;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("instrumentQuoteDAO")
public class InstrumentQuoteDAO {

    @Resource
    private InstrumentQuoteRepository repository;

    private final Sort sortByCode = Sort.by(Sort.Direction.ASC, "code");

    @Transactional(readOnly = true)
    public List<InstrumentQuote> findAll() {
        return repository.findAll(sortByCode);
    }

    @Transactional(readOnly = true)
    public List<InstrumentQuote> findByAssetClass(String assetClass) {
        return repository.findByAssetClass(assetClass);
    }

    @Transactional(readOnly = true)
    public InstrumentQuote findByIdInstrumentQuote(Integer idInstrumentQuote) {
        return repository.findByIdInstrumentQuote(idInstrumentQuote);
    }

    @Transactional(readOnly = true)
    public InstrumentQuote findByMasterDataCode(String code) {
        return repository.findByMasterDataCode(code);
    }

    @Transactional(readOnly = true)
    public InstrumentQuote findByMasterDataId(Integer masterDataId) {
        return repository.findByMasterDataIdMasterData(masterDataId);
    }

    /**
     * Codice dell'anagrafica il cui prezzo serve a valutare uno strumento: il
     * sottostante per opzioni e future su cambi, altrimenti lo strumento.
     */
    @Transactional(readOnly = true)
    public String findPricingCode(String code) {
        return repository.findPricingCode(code);
    }

    @Transactional
    public InstrumentQuote saveOrUpdate(InstrumentQuote instrumentQuote) {
        return repository.save(instrumentQuote);
    }

    @Transactional
    public void delete(InstrumentQuote instrumentQuote) {
        repository.delete(instrumentQuote);
    }

}
