package com.gces.placementcell.repository;

import com.gces.placementcell.entity.JobSelectionRound;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA Repository for JobSelectionRound entity.
 */
@Repository
public interface JobSelectionRoundRepository extends JpaRepository<JobSelectionRound, Long> {

    List<JobSelectionRound> findByJobIdOrderByRoundNumberAsc(Long jobId);

    Optional<JobSelectionRound> findByJobIdAndRoundNumber(Long jobId, Short roundNumber);

    void deleteByJobId(Long jobId);

    /** Round count per job, for many jobs in one query. */
    @org.springframework.data.jpa.repository.Query(
            "SELECT r.job.id, COUNT(r) FROM JobSelectionRound r WHERE r.job.id IN :jobIds GROUP BY r.job.id")
    List<Object[]> countByJobIds(@org.springframework.data.repository.query.Param("jobIds") java.util.Collection<Long> jobIds);
}
