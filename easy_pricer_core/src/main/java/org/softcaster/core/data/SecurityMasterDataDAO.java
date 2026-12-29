package org.softcaster.core.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.softcaster.core.dto.SecurityMasterDataDto;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SecurityMasterDataDAO extends AbstractMasterDataDAO<SecurityMasterData, SecurityMasterDataRepository> {

    private final Sort sortByCode = Sort.by(Sort.Direction.ASC, "code");

    public SecurityMasterDataDAO(SecurityMasterDataRepository repository) {
        super(repository);
    }

    /**
     * Titoli con emittente e flussi (finestre di anagrafica).
     *
     * @return
     */
    @Transactional(readOnly = true)
    @Override
    public List<SecurityMasterData> findAll() {
        return repository.findAll(sortByCode);
    }

    @Transactional(readOnly = true)
    public Optional<SecurityMasterData> findByIsin(String isin) {
        return repository.findByIsin(isin);
    }

    @Transactional(readOnly = true)
    public Optional<SecurityMasterData> findByIdWithIssuer(Integer id) {
        return repository.findByIdWithIssuer(id);
    }

    @Transactional(readOnly = true)
    public List<SecurityMasterDataDto> findAllDto(String assetClass) {
        List<SecurityMasterDataDto> listDto = null;
        List<SecurityMasterData> list = findAllByAssetClass(assetClass);

        if (list != null && !list.isEmpty()) {
            listDto = new ArrayList<>();
            SecurityMasterDataDto smdDto;
            for (SecurityMasterData smd : list) {
                smdDto = new SecurityMasterDataDto();
                smdDto.setGenericMasterDataId(smd.getIdMasterData());
                smdDto.setCode(smd.getIsin());
                smdDto.setDescription(smd.getDescription());
                smdDto.setAssetClass(smd.getAssetClass().getCode());
                smdDto.setCurrency(smd.getCurrency().getIsoCode());
                smdDto.setIssueDate(smd.getIssueDate().toLocalDate());
                smdDto.setShortIssuerName(smd.getIssuer().getShortIssuerName());
                smdDto.setLongIssuerName(smd.getIssuer().getLongIssuerName());
                smdDto.setFirstCouponPaymentDate(smd.getFirstCouponPaymentDate().toLocalDate());
                smdDto.setFirstCouponRate(smd.getFirstCouponRate());
                smdDto.setInterestRate(smd.getInterestRate());
                smdDto.setMaturityDate(smd.getMaturityDate().toLocalDate());
                smdDto.setIssuePrice(smd.getIssuePrice());
                smdDto.setRedempionPrice(smd.getRedempionPrice());
                smdDto.setCountry(smd.getIssuer().getCountry().getAlfa3Code());
                smdDto.setFrequency(smd.getFrequency().getCode());
                if (smd instanceof FltSecurityMasterData flt) {
                    smdDto.setSpread(flt.getSpread());
                }
                listDto.add(smdDto);
            }
        }

        return listDto;
    }

    @Transactional(readOnly = true)
    public Optional<List<SecurityMasterData>> findByCurrency(String currencyCode) {
        return repository.findByCurrency(currencyCode);
    }

    @Transactional(readOnly = true)
    public Optional<SecurityMasterData> findByIdWithCashFlow(Integer id) {
        return repository.findByIdWithCashFlow(id);
    }

    @Transactional(readOnly = true)
    public SecurityMasterData findByIdWithCashFlowAndHolidays(Integer id) {
        SecurityMasterData md = repository.findByIdWithCashFlow(id).orElseThrow();

        // Forza delle holidaysil caricamento mentre la sessione è aperta
        md.getCurrency()
                .getCalendar()
                .getHolidays()
                .size();

        return md;
    }

    @Transactional(readOnly = true)
    public Optional<SecurityMasterData> findByCodeWithCashFlow(String isin) {
        return repository.findByCodeWithCashFlow(isin);
    }

    @Transactional(readOnly = true)
    public SecurityMasterData findByCodeWithCashFlowAndHolidays(String isin) {
        SecurityMasterData md = repository.findByCodeWithCashFlow(isin).orElseThrow();

        // Forza delle holidaysil caricamento mentre la sessione è aperta
        md.getCurrency()
                .getCalendar()
                .getHolidays()
                .size();

        return md;
    }    
}
