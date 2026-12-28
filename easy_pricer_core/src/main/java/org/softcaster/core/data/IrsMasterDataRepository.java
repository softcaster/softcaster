package org.softcaster.core.data;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IrsMasterDataRepository extends BaseMasterDataRepository<IrsMasterData> {

    /**
     * Swap con valuta (e calendario), asset class, indici e flussi delle due
     * gambe.
     */
    @Query("""
        SELECT irs
        FROM IrsMasterData irs
        WHERE irs.code = :code
        """)
    @EntityGraph(value = "IrsMasterData.fullGraph", type = EntityGraph.EntityGraphType.LOAD)
    Optional<IrsMasterData> findByCodeWithCashFlows(@Param("code") String code);

    @Query("""
        SELECT irs
        FROM IrsMasterData irs
        WHERE irs.idMasterData = :id
        """)
    @EntityGraph(value = "IrsMasterData.fullGraph", type = EntityGraph.EntityGraphType.LOAD)
    Optional<IrsMasterData> findByIdWithCashFlows(@Param("id") Integer id);

    @Query("""
        SELECT irs
        FROM IrsMasterData irs
        ORDER BY irs.issueDate DESC, irs.idMasterData DESC
        """)
    @EntityGraph(value = "IrsMasterData.fullGraph", type = EntityGraph.EntityGraphType.LOAD)
    List<IrsMasterData> findAllWithCashFlows();
}
