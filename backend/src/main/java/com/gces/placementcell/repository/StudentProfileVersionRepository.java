package com.gces.placementcell.repository;

import com.gces.placementcell.entity.StudentProfileVersion;
import com.gces.placementcell.entity.enums.ProfileVersionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface StudentProfileVersionRepository extends JpaRepository<StudentProfileVersion, Long>,
        JpaSpecificationExecutor<StudentProfileVersion> {

    Optional<StudentProfileVersion> findFirstByStudentIdAndStatusInOrderByVersionNumberDesc(
            Long studentId, Collection<ProfileVersionStatus> statuses);

    Optional<StudentProfileVersion> findFirstByStudentIdOrderByVersionNumberDesc(Long studentId);

    List<StudentProfileVersion> findByStudentIdOrderByVersionNumberDesc(Long studentId);

    @Query("SELECT COALESCE(MAX(v.versionNumber), 0) FROM StudentProfileVersion v WHERE v.student.id = :studentId")
    int findMaxVersionNumber(@Param("studentId") Long studentId);

    /** Locks the row so two reviewers cannot decide the same request at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM StudentProfileVersion v WHERE v.id = :id")
    Optional<StudentProfileVersion> findByIdForUpdate(@Param("id") Long id);

    /** [status, count] for one department's students. */
    @Query("SELECT v.status, COUNT(v) FROM StudentProfileVersion v JOIN v.student s "
            + "WHERE UPPER(s.departmentCode) = UPPER(:code) GROUP BY v.status")
    List<Object[]> countByStatusForDepartmentCode(@Param("code") String departmentCode);

    /** [status, count] across all students. */
    @Query("SELECT v.status, COUNT(v) FROM StudentProfileVersion v GROUP BY v.status")
    List<Object[]> countByStatusForAll();

    /**
     * [status, count], for one department or (code null) for everyone. Two queries rather than
     * ":code IS NULL OR ...": PostgreSQL types an untyped null parameter as bytea, and UPPER(bytea)
     * does not exist, so that form fails on the real database while passing on H2.
     */
    default List<Object[]> countByStatusForDepartment(String departmentCode) {
        return departmentCode == null ? countByStatusForAll() : countByStatusForDepartmentCode(departmentCode);
    }
}
