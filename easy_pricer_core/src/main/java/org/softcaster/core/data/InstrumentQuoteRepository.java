package org.softcaster.core.data;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InstrumentQuoteRepository extends JpaRepository<InstrumentQuote, Integer> {

    public InstrumentQuote findByIdInstrumentQuote(Integer idInstrumentQuote);

    //@Query("SELECT i FROM InstrumentQuote i WHERE i.masterData.assetClass.code = :assetClass")
    @Query("""
        select iq from InstrumentQuote iq 
        join fetch iq.masterData md 
        join fetch iq.masterData.currency 
        where md.assetClass.code = :assetClass 
    """)
    public List<InstrumentQuote> findByAssetClass(@Param("assetClass") String assetClass);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "DELETE FROM instrument_quote WHERE master_data = :id", nativeQuery = true)
    public void deleteInstrumentQuotes(@Param("id") Integer masterData);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "DELETE FROM official_instrument_quote WHERE master_data = :id", nativeQuery = true)
    public void deleteOfficialQuotes(@Param("id") Integer masterData);

    public InstrumentQuote findByMasterDataCode(String code);

    @Query(value = """
        select coalesce(u.code, md.code)
        from master_data md
        left join future_option_master_data fo on fo.id_master_data = md.id_master_data
        left join spot_option_master_data so on so.id_master_data = md.id_master_data
        left join fx_future_master_data ff on ff.id_master_data = md.id_master_data
        left join fx_future_product fp on fp.id_future_product = ff.future_product
        left join master_data u on u.id_master_data = coalesce(fo.underlying, so.underlying, fp.underlying)
        where md.code = :code
    """, nativeQuery = true)
    public String findPricingCode(@Param("code") String code);

    public InstrumentQuote findByMasterDataIdMasterData(Integer masterDataId);
}
