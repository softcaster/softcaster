package org.softcaster.core.data;

import java.util.List;
import org.softcaster.engine.enums.Tenor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefRateIndexRepository extends JpaRepository<RefRateIndex,Integer>{

    // valuta e serie dei fixing si leggono fuori dalla transazione
    @EntityGraph("RefRateIndex.fullWithCurrencyAndDefinition")
    public RefRateIndex findByRefRateIndexId(Integer refRateIndexId);

    @EntityGraph("RefRateIndex.fullWithCurrencyAndDefinition")
    @Override
    public List<RefRateIndex> findAll(Sort sort);

    @Query(value = "SELECT code FROM ref_rate_index ORDER BY code", nativeQuery = true)
    public List<String> findNames();

    @Query("""
        SELECT ri
        FROM RefRateIndex ri
        WHERE ri.code = :code AND ri.tenor = :tenor
        """)
    @EntityGraph("RefRateIndex.fullWithCurrencyAndDefinition")
    public RefRateIndex findByCodeAndTenor(@Param("code") String code, @Param("tenor") Tenor tenor);
}
