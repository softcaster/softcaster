package org.softcaster.core.data;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HedgeGroupRepository extends JpaRepository<HedgeGroup, Integer> {

    @EntityGraph(attributePaths = "items")
    Optional<HedgeGroup> findByHedgeGroupId(Integer hedgeGroupId);

    @EntityGraph(attributePaths = "items")
    List<HedgeGroup> findAllByOrderByHedgeGroupIdDesc();

    @EntityGraph(attributePaths = "items")
    List<HedgeGroup> findByEndDateIsNull();
}