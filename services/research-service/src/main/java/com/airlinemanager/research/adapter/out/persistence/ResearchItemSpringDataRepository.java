package com.airlinemanager.research.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

interface ResearchItemSpringDataRepository extends JpaRepository<ResearchItemJpaEntity, String> {

    /** The whole tree with its prerequisites in one query, in catalogue order. */
    @Query("SELECT DISTINCT i FROM ResearchItemJpaEntity i LEFT JOIN FETCH i.prerequisites ORDER BY i.sortOrder")
    List<ResearchItemJpaEntity> findAllWithPrerequisites();
}
