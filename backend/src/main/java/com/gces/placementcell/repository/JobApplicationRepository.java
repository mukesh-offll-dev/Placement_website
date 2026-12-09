package com.gces.placementcell.repository;

import com.gces.placementcell.entity.JobApplication;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA Repository for JobApplication entity.
 */
@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    List<JobApplication> findByJobId(Long jobId);

    List<JobApplication> findByStudentProfileId(Long studentProfileId);

    List<JobApplication> findByStudentProfileUserId(Long userId);

    Optional<JobApplication> findByJobIdAndStudentProfileId(Long jobId, Long studentProfileId);

    boolean existsByJobIdAndStudentProfileId(Long jobId, Long studentProfileId);

    boolean existsByStudentProfileIdAndResumeUrlEndingWith(Long studentProfileId, String suffix);

    List<JobApplication> findByStatus(ApplicationStatus status);

    List<JobApplication> findByStudentProfileIdAndStatus(Long studentProfileId, ApplicationStatus status);

    long countByJobId(Long jobId);

    long countByJobIdAndStatus(Long jobId, ApplicationStatus status);

    long countByStudentProfileId(Long studentProfileId);

    long countByStatus(ApplicationStatus status);

    // The mapped attribute is appliedOn; getAppliedAt() is only a Java alias and
    // is invisible to Spring Data's query derivation.
    long countByAppliedOnGreaterThanEqual(java.time.LocalDateTime since);

    List<JobApplication> findTop10ByOrderByAppliedOnDesc();

    /** Recent applications with student, job and company loaded in the same query (dashboard). */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"studentProfile", "job", "job.company"})
    List<JobApplication> findTop10ByOrderByAppliedOnDescIdDesc();

    /** Students with at least one SELECTED application (a student with two offers counts once). */
    @Query("SELECT COUNT(DISTINCT a.studentProfile.id) FROM JobApplication a WHERE a.status = :status")
    long countDistinctStudentsByStatus(@Param("status") ApplicationStatus status);

    // -- Paged views with their joins pre-fetched, so listing pages cost one query.

    @EntityGraph(attributePaths = {"studentProfile", "job", "job.company", "reviewedBy", "currentRound"})
    Page<JobApplication> findByJobId(Long jobId, Pageable pageable);

    @EntityGraph(attributePaths = {"job", "job.company", "reviewedBy", "currentRound"})
    Page<JobApplication> findByStudentProfileId(Long studentProfileId, Pageable pageable);

    @EntityGraph(attributePaths = {"studentProfile", "job", "job.company", "reviewedBy", "currentRound"})
    Page<JobApplication> findByStatus(ApplicationStatus status, Pageable pageable);

    /** Admin application list; every filter is optional. */
    @EntityGraph(attributePaths = {"studentProfile", "job", "job.company", "reviewedBy", "currentRound"})
    @Query("""
            SELECT a FROM JobApplication a
            WHERE (:jobId IS NULL OR a.job.id = :jobId)
              AND (:status IS NULL OR a.status = :status)
              AND (:studentId IS NULL OR a.studentProfile.id = :studentId)
            """)
    Page<JobApplication> findForAdmin(@Param("jobId") Long jobId,
                                      @Param("status") ApplicationStatus status,
                                      @Param("studentId") Long studentId,
                                      Pageable pageable);

    /** Application detail with its timeline; timeline is the only bag fetched. */
    @EntityGraph(attributePaths = {
            "job", "job.company", "studentProfile", "timeline", "reviewedBy", "currentRound"
    })
    Optional<JobApplication> findWithTimelineById(Long id);

    /** Per-status counts for one job in a single grouped query. */
    @Query("""
            SELECT a.status, COUNT(a)
            FROM JobApplication a
            WHERE a.job.id = :jobId
            GROUP BY a.status
            """)
    List<Object[]> countGroupedByStatusForJob(@Param("jobId") Long jobId);

    /** SELECTED applications that have no placement record yet (backfill). */
    @EntityGraph(attributePaths = {"studentProfile", "studentProfile.placedCompany", "job", "job.company"})
    @Query("""
            SELECT a FROM JobApplication a
            WHERE a.status = com.gces.placementcell.entity.enums.ApplicationStatus.SELECTED
              AND NOT EXISTS (SELECT r.id FROM PlacementRecord r WHERE r.application = a)
            """)
    List<JobApplication> findSelectedWithoutPlacementRecord();

    /** Every application of one job with the student loaded (recruitment workspace). */
    @EntityGraph(attributePaths = {"studentProfile", "currentRound"})
    @Query("SELECT a FROM JobApplication a WHERE a.job.id = :jobId ORDER BY a.appliedOn ASC, a.id ASC")
    List<JobApplication> findPipelineByJobId(@Param("jobId") Long jobId);

    /** Per-job, per-status counts for many jobs in one query (recruitment board). */
    @Query("""
            SELECT a.job.id, a.status, COUNT(a), MAX(a.updatedAt)
            FROM JobApplication a
            WHERE a.job.id IN :jobIds
            GROUP BY a.job.id, a.status
            """)
    List<Object[]> countGroupedByJobAndStatus(@Param("jobIds") java.util.Collection<Long> jobIds);

    /** Candidates sitting in a round right now. */
    long countByCurrentRoundId(Long roundId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE JobApplication a SET a.currentRound = null WHERE a.currentRound.id IN :roundIds")
    int clearCurrentRound(@Param("roundIds") java.util.Collection<Long> roundIds);

    /**
     * Application counts by job, status and student department (placement analytics). The job's
     * posted date rides along so callers can group by academic year.
     */
    @Query("""
            SELECT j.id, j.postedDate, a.status, s.departmentCode, s.batch, COUNT(a)
            FROM JobApplication a JOIN a.job j JOIN a.studentProfile s
            GROUP BY j.id, j.postedDate, a.status, s.departmentCode, s.batch
            """)
    List<Object[]> countForAnalytics();
}
