package com.gces.placementcell.repository;

import com.gces.placementcell.entity.ApplicationRoundResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApplicationRoundResultRepository extends JpaRepository<ApplicationRoundResult, Long> {

    Optional<ApplicationRoundResult> findByApplicationIdAndRoundId(Long applicationId, Long roundId);

    @Query("SELECT r FROM ApplicationRoundResult r JOIN FETCH r.round WHERE r.application.id IN :applicationIds")
    List<ApplicationRoundResult> findByApplicationIds(@Param("applicationIds") Collection<Long> applicationIds);

    @Query("SELECT r FROM ApplicationRoundResult r JOIN FETCH r.round WHERE r.application.id = :applicationId ORDER BY r.round.roundNumber")
    List<ApplicationRoundResult> findByApplicationId(@Param("applicationId") Long applicationId);

    long countByRoundId(Long roundId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("DELETE FROM ApplicationRoundResult r WHERE r.round.id IN :roundIds")
    int deleteByRoundIds(@Param("roundIds") Collection<Long> roundIds);
}
