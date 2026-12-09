package com.gces.placementcell.entity;

import com.gces.placementcell.entity.enums.EmploymentType;
import com.gces.placementcell.entity.enums.PlacementRecordSource;
import com.gces.placementcell.entity.enums.PlacementRecordStatus;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A confirmed placement, kept permanently and independent of job management.
 *
 * Student, company and job details are copied in when the record is made, so the record stays
 * accurate after the job drive is deleted, the company is renamed or the student is archived.
 * The links (student, company, job, application) are kept where they still exist and are only
 * used to navigate; every foreign key is ON DELETE SET NULL. Records are never deleted: a cancelled
 * offer is REVOKED (with a reason) and can be restored.
 */
@Entity
@Table(
    name = "placement_records",
    indexes = {
        @Index(name = "idx_placement_records_student", columnList = "student_id"),
        @Index(name = "idx_placement_records_year", columnList = "academic_year"),
        @Index(name = "idx_placement_records_dept", columnList = "department_code"),
        @Index(name = "idx_placement_records_company", columnList = "company_id"),
        @Index(name = "idx_placement_records_status", columnList = "status")
    },
    uniqueConstraints = @UniqueConstraint(name = "uq_placement_record_application", columnNames = "application_id")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"student", "company", "job", "application", "createdBy", "updatedBy"})
@EqualsAndHashCode(of = "id")
public class PlacementRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // -- Links (navigation only; the snapshot below is the record of truth)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", foreignKey = @ForeignKey(name = "fk_placement_record_student"))
    private StudentProfile student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", foreignKey = @ForeignKey(name = "fk_placement_record_company"))
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_id", foreignKey = @ForeignKey(name = "fk_placement_record_job"))
    private Job job;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id", foreignKey = @ForeignKey(name = "fk_placement_record_app"))
    private JobApplication application;

    // -- Student snapshot
    @NotBlank
    @Size(max = 20)
    @Column(name = "register_number", nullable = false, length = 20)
    private String registerNumber;

    @NotBlank
    @Size(max = 120)
    @Column(name = "student_name", nullable = false, length = 120)
    private String studentName;

    @Size(max = 10)
    @Column(name = "department_code", length = 10)
    private String departmentCode;

    @Size(max = 100)
    @Column(name = "department_name", length = 100)
    private String departmentName;

    @Size(max = 20)
    @Column(name = "batch", length = 20)
    private String batch;

    @Size(max = 100)
    @Column(name = "degree", length = 100)
    private String degree;

    // -- Offer
    @NotBlank
    @Size(max = 150)
    @Column(name = "company_name", nullable = false, length = 150)
    private String companyName;

    @NotBlank
    @Size(max = 150)
    @Column(name = "job_role", nullable = false, length = 150)
    private String jobRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", length = 20)
    private EmploymentType employmentType;

    /** Annual package in rupees, when known. */
    @Column(name = "ctc_value", precision = 12, scale = 2)
    private BigDecimal ctcValue;

    @Size(max = 30)
    @Column(name = "ctc_text", length = 30)
    private String ctcText;

    @Column(name = "placement_date", nullable = false)
    private LocalDate placementDate;

    /** e.g. "2026-27" (June to May). */
    @NotBlank
    @Size(max = 9)
    @Column(name = "academic_year", nullable = false, length = 9)
    private String academicYear;

    /** The round-wise outcome, e.g. "Aptitude → Technical → HR → Selected". */
    @Size(max = 500)
    @Column(name = "recruitment_outcome", length = 500)
    private String recruitmentOutcome;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 10)
    @Builder.Default
    private PlacementRecordSource source = PlacementRecordSource.CAMPUS;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    @Builder.Default
    private PlacementRecordStatus status = PlacementRecordStatus.CONFIRMED;

    @Size(max = 500)
    @Column(name = "remarks", length = 500)
    private String remarks;

    @Size(max = 500)
    @Column(name = "revoke_reason", length = 500)
    private String revokeReason;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", foreignKey = @ForeignKey(name = "fk_placement_record_creator"))
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by", foreignKey = @ForeignKey(name = "fk_placement_record_updater"))
    private User updatedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public boolean isConfirmed() {
        return status == PlacementRecordStatus.CONFIRMED;
    }
}
