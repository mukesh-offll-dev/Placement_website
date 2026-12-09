package com.gces.placementcell.repository;

import com.gces.placementcell.entity.PlacementRecord;
import com.gces.placementcell.entity.enums.PlacementRecordStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlacementRecordRepository extends JpaRepository<PlacementRecord, Long> {

    Optional<PlacementRecord> findByApplicationId(Long applicationId);

    boolean existsByApplicationId(Long applicationId);

    List<PlacementRecord> findByStudentIdAndStatus(Long studentId, PlacementRecordStatus status);

    boolean existsByStudentId(Long studentId);

    /**
     * Records matching the filters (blank or null = any). Search covers name, register number,
     * company and role. Each filter is its own predicate with a typed parameter so Postgres never
     * sees an untyped null.
     */
    @Query("""
            SELECT r FROM PlacementRecord r
            WHERE (:anyYear = true OR r.academicYear = :academicYear)
              AND (:anyDept = true OR UPPER(r.departmentCode) = :department)
              AND (:anyStatus = true OR r.status = :status)
              AND (:anyCompany = true OR LOWER(r.companyName) = :company)
              AND (:anyBatch = true OR r.batch = :batch)
              AND (:anySearch = true
                   OR LOWER(r.studentName) LIKE :search
                   OR LOWER(r.registerNumber) LIKE :search
                   OR LOWER(r.companyName) LIKE :search
                   OR LOWER(r.jobRole) LIKE :search)
            """)
    Page<PlacementRecord> search(@Param("anyYear") boolean anyYear, @Param("academicYear") String academicYear,
                                 @Param("anyDept") boolean anyDept, @Param("department") String department,
                                 @Param("anyStatus") boolean anyStatus, @Param("status") PlacementRecordStatus status,
                                 @Param("anyCompany") boolean anyCompany, @Param("company") String company,
                                 @Param("anyBatch") boolean anyBatch, @Param("batch") String batch,
                                 @Param("anySearch") boolean anySearch, @Param("search") String search,
                                 Pageable pageable);

    @Query("SELECT DISTINCT r.academicYear FROM PlacementRecord r ORDER BY r.academicYear DESC")
    List<String> findAcademicYears();
}
