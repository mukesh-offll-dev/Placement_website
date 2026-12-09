package com.gces.placementcell.entity;

import com.gces.placementcell.entity.enums.RoundResult;
import jakarta.persistence.*;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;

/**
 * A candidate's outcome in one recruitment round of a job: the round-wise scorecard behind the
 * application's status. One row per (application, round).
 */
@Entity
@Table(
    name = "application_round_results",
    uniqueConstraints = @UniqueConstraint(name = "uq_app_round_result", columnNames = {"application_id", "round_id"}),
    indexes = {
        @Index(name = "idx_round_results_round", columnList = "round_id"),
        @Index(name = "idx_round_results_app", columnList = "application_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"application", "round", "decidedBy"})
@EqualsAndHashCode(of = "id")
public class ApplicationRoundResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, foreignKey = @ForeignKey(name = "fk_round_result_app"))
    private JobApplication application;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "round_id", nullable = false, foreignKey = @ForeignKey(name = "fk_round_result_round"))
    private JobSelectionRound round;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 20)
    @Builder.Default
    private RoundResult result = RoundResult.PENDING;

    @Size(max = 255)
    @Column(name = "remarks", length = 255)
    private String remarks;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by", foreignKey = @ForeignKey(name = "fk_round_result_user"))
    private User decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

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
}
