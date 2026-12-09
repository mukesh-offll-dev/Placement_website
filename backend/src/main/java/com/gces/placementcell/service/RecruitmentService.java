package com.gces.placementcell.service;

import com.gces.placementcell.dto.recruitment.RecruitmentAction;
import com.gces.placementcell.dto.recruitment.RecruitmentActionRequest;
import com.gces.placementcell.dto.recruitment.RecruitmentActionResult;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.Applicant;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.JobCard;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.Pipeline;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.Round;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.RoundResultView;
import com.gces.placementcell.dto.recruitment.RoundRequest;
import com.gces.placementcell.entity.ApplicationRoundResult;
import com.gces.placementcell.entity.ApplicationTimeline;
import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.JobApplication;
import com.gces.placementcell.entity.JobSelectionRound;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import com.gces.placementcell.entity.enums.RoundResult;
import com.gces.placementcell.entity.enums.TimelineStatus;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.ApplicationRoundResultRepository;
import com.gces.placementcell.repository.JobApplicationRepository;
import com.gces.placementcell.repository.JobRepository;
import com.gces.placementcell.repository.JobSelectionRoundRepository;
import com.gces.placementcell.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Job-based recruitment management for admins and placement officers: the board of jobs with
 * their applicant counts, each job's pipeline, its configurable selection rounds, and bulk moves
 * of candidates through them. The application deadline only limits students; staff keep managing
 * after it. A deleted job stays visible (archived view) but read-only.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentService {

    public enum BoardView { CURRENT, ARCHIVED, ALL }

    private static final Set<ApplicationStatus> IN_PROGRESS = Set.of(
            ApplicationStatus.APPLIED, ApplicationStatus.UNDER_REVIEW,
            ApplicationStatus.SHORTLISTED, ApplicationStatus.INTERVIEW);

    private final JobRepository jobRepository;
    private final JobApplicationRepository applicationRepository;
    private final JobSelectionRoundRepository roundRepository;
    private final ApplicationRoundResultRepository resultRepository;
    private final UserRepository userRepository;
    private final ApplicationService applicationService;
    private final JobRoundSync roundSync;
    private final LiveUpdates liveUpdates;

    /** Round or archive changes: staff views of the job, and its applicants (round names show to them). */
    private void roundsChanged(Long jobId) {
        liveUpdates.toStaff(LiveUpdates.APPLICATIONS);
        liveUpdates.toUsers(applicationRepository.findPipelineByJobId(jobId).stream()
                .filter(a -> a.getStudentProfile() != null && a.getStudentProfile().getUser() != null)
                .map(a -> a.getStudentProfile().getUser().getId())
                .toList(), LiveUpdates.APPLICATIONS);
    }

    // ------------------------------------------------------------------ board

    @Transactional(readOnly = true)
    public List<JobCard> board(BoardView view, String search, String academicYear) {
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<Job> jobs = jobRepository.findAllForRecruitmentBoard().stream()
                .filter(job -> switch (view == null ? BoardView.CURRENT : view) {
                    case CURRENT -> !isDeleted(job) && !isArchived(job);
                    case ARCHIVED -> isDeleted(job) || isArchived(job);
                    case ALL -> true;
                })
                .filter(job -> q.isEmpty()
                        || contains(job.getJobRole(), q)
                        || (job.getCompany() != null && contains(job.getCompany().getName(), q)))
                .filter(job -> academicYear == null || academicYear.isBlank()
                        || academicYear.trim().equals(academicYearOf(job)))
                .toList();
        if (jobs.isEmpty()) {
            return List.of();
        }
        List<Long> ids = jobs.stream().map(Job::getId).toList();
        Map<Long, Map<ApplicationStatus, Long>> counts = new HashMap<>();
        Map<Long, LocalDateTime> lastActivity = new HashMap<>();
        for (Object[] row : applicationRepository.countGroupedByJobAndStatus(ids)) {
            Long jobId = (Long) row[0];
            counts.computeIfAbsent(jobId, k -> new EnumMap<>(ApplicationStatus.class))
                    .put((ApplicationStatus) row[1], ((Number) row[2]).longValue());
            LocalDateTime at = (LocalDateTime) row[3];
            if (at != null) {
                lastActivity.merge(jobId, at, (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        Map<Long, Integer> roundCounts = new HashMap<>();
        for (Object[] row : roundRepository.countByJobIds(ids)) {
            roundCounts.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return jobs.stream()
                .map(job -> card(job, counts.getOrDefault(job.getId(), Map.of()),
                        roundCounts.getOrDefault(job.getId(), 0), lastActivity.get(job.getId())))
                .sorted(Comparator
                        // Jobs still taking applications first, then the most recent.
                        .comparing((JobCard c) -> !"ACTIVE".equals(c.status()) && !"CLOSING_SOON".equals(c.status()))
                        .thenComparing(c -> c.postedDate() == null ? LocalDate.MIN : c.postedDate(),
                                Comparator.reverseOrder())
                        .thenComparing(JobCard::jobId, Comparator.reverseOrder()))
                .toList();
    }

    /** Academic years that have jobs, newest first (board filter). */
    @Transactional(readOnly = true)
    public List<String> academicYears() {
        Set<String> years = new java.util.TreeSet<>(Comparator.reverseOrder());
        jobRepository.findAllForRecruitmentBoard().forEach(job -> years.add(academicYearOf(job)));
        years.add(PlacementRecordService.academicYearOf(LocalDate.now()));
        return new ArrayList<>(years);
    }

    private JobCard card(Job job, Map<ApplicationStatus, Long> counts, int roundCount, LocalDateTime lastActivity) {
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        long total = 0;
        long inProgress = 0;
        for (ApplicationStatus status : ApplicationStatus.values()) {
            long n = counts.getOrDefault(status, 0L);
            statusCounts.put(status.name(), n);
            total += n;
            if (IN_PROGRESS.contains(status)) {
                inProgress += n;
            }
        }
        var company = job.getCompany();
        return new JobCard(
                job.getId(), job.getJobRole(),
                company == null ? null : company.getId(),
                company == null ? null : company.getName(),
                company == null ? null : company.getLogoUrl(),
                company == null ? null : company.getLogoColor(),
                job.getStatus() == null ? null : job.getStatus().name(),
                job.getCtcText(),
                job.getPostedDate(),
                job.getApplicationDeadline(),
                job.getApplicationDeadline() != null && job.getApplicationDeadline().isBefore(LocalDate.now()),
                isDeleted(job), isArchived(job), job.getArchivedAt(),
                academicYearOf(job), roundCount,
                total, inProgress,
                counts.getOrDefault(ApplicationStatus.SELECTED, 0L),
                counts.getOrDefault(ApplicationStatus.REJECTED, 0L),
                statusCounts,
                lastActivity);
    }

    // ------------------------------------------------------------------ pipeline

    @Transactional(readOnly = true)
    public Pipeline pipeline(Long jobId) {
        Job job = findJob(jobId);
        List<JobApplication> applications = applicationRepository.findPipelineByJobId(jobId);
        List<JobSelectionRound> rounds = JobRoundSync.ordered(job);

        List<Long> appIds = applications.stream().map(JobApplication::getId).toList();
        Map<Long, List<ApplicationRoundResult>> resultsByApp = appIds.isEmpty() ? Map.of()
                : resultRepository.findByApplicationIds(appIds).stream()
                        .collect(Collectors.groupingBy(r -> r.getApplication().getId()));

        Map<ApplicationStatus, Long> counts = new EnumMap<>(ApplicationStatus.class);
        LocalDateTime last = null;
        for (JobApplication a : applications) {
            counts.merge(a.getStatus(), 1L, Long::sum);
            if (a.getUpdatedAt() != null && (last == null || a.getUpdatedAt().isAfter(last))) {
                last = a.getUpdatedAt();
            }
        }

        List<Round> roundViews = new ArrayList<>();
        for (JobSelectionRound round : rounds) {
            long inRound = applications.stream()
                    .filter(a -> IN_PROGRESS.contains(a.getStatus()))
                    .filter(a -> a.getCurrentRound() != null && Objects.equals(a.getCurrentRound().getId(), round.getId()))
                    .count();
            Map<RoundResult, Long> byResult = new EnumMap<>(RoundResult.class);
            resultsByApp.values().forEach(list -> list.stream()
                    .filter(r -> Objects.equals(r.getRound().getId(), round.getId()))
                    .forEach(r -> byResult.merge(r.getResult(), 1L, Long::sum)));
            roundViews.add(new Round(round.getId(), round.getRoundNumber(), round.getRoundName(),
                    round.getRoundMode() == null ? null : round.getRoundMode().name(),
                    round.getScheduledOn(), round.getDescription(), inRound,
                    byResult.getOrDefault(RoundResult.CLEARED, 0L),
                    byResult.getOrDefault(RoundResult.NOT_CLEARED, 0L),
                    byResult.getOrDefault(RoundResult.ABSENT, 0L)));
        }

        List<Applicant> applicants = applications.stream()
                .map(a -> applicant(a, resultsByApp.getOrDefault(a.getId(), List.of())))
                .toList();
        return new Pipeline(card(job, counts, rounds.size(), last), isDeleted(job), roundViews, applicants);
    }

    private static Applicant applicant(JobApplication a, List<ApplicationRoundResult> results) {
        StudentProfile s = a.getStudentProfile();
        List<RoundResultView> resultViews = results.stream()
                .sorted(Comparator.comparing(r -> r.getRound().getRoundNumber()))
                .map(r -> new RoundResultView(r.getRound().getId(), r.getResult().name(), r.getRemarks(), r.getDecidedAt()))
                .toList();
        return new Applicant(
                a.getId(),
                s == null ? null : s.getId(),
                s == null ? null : s.getFullName(),
                s == null ? null : s.getRollNo(),
                s == null ? null : s.getDepartmentCode(),
                s == null ? null : s.getBatch(),
                s == null ? null : s.getCgpa(),
                s == null ? null : s.getActiveBacklogs(),
                s == null ? null : StudentIdentity.visibleEmail(s.getEmail()),
                s == null ? null : s.getPhone(),
                s == null || s.getPlacementStatus() == null ? null : s.getPlacementStatus().name(),
                a.getResumeUrl() != null && !a.getResumeUrl().isBlank(),
                a.getStatus().name(),
                a.getCurrentStage(),
                a.getCurrentRound() == null ? null : a.getCurrentRound().getId(),
                a.getAppliedOn(),
                a.getUpdatedAt(),
                resultViews);
    }

    // ------------------------------------------------------------------ rounds

    @Transactional
    public Pipeline addRound(Long jobId, RoundRequest request) {
        Job job = findEditableJob(jobId);
        List<JobSelectionRound> rounds = new ArrayList<>(JobRoundSync.ordered(job));
        if (rounds.size() >= 30) {
            throw new BadRequestException("A job can have at most 30 rounds");
        }
        JobSelectionRound round = JobSelectionRound.builder()
                .roundNumber((short) 1)
                .roundName(request.roundName().trim())
                .roundMode(request.roundMode())
                .scheduledOn(request.scheduledOn())
                .description(blankToNull(request.description()))
                .build();
        int index = request.position() == null ? rounds.size()
                : Math.max(0, Math.min(rounds.size(), request.position() - 1));
        rounds.add(index, round);
        roundSync.apply(job, rounds);
        roundsChanged(jobId);
        return pipeline(jobId);
    }

    @Transactional
    public Pipeline updateRound(Long jobId, Long roundId, RoundRequest request) {
        Job job = findEditableJob(jobId);
        JobSelectionRound round = findRound(job, roundId);
        round.setRoundName(request.roundName().trim());
        round.setRoundMode(request.roundMode());
        round.setScheduledOn(request.scheduledOn());
        round.setDescription(blankToNull(request.description()));
        if (request.position() != null) {
            List<JobSelectionRound> rounds = new ArrayList<>(JobRoundSync.ordered(job));
            rounds.remove(round);
            rounds.add(Math.max(0, Math.min(rounds.size(), request.position() - 1)), round);
            roundSync.apply(job, rounds);
        } else {
            roundRepository.save(round);
        }
        roundsChanged(jobId);
        return pipeline(jobId);
    }

    @Transactional
    public Pipeline deleteRound(Long jobId, Long roundId) {
        Job job = findEditableJob(jobId);
        JobSelectionRound round = findRound(job, roundId);
        long inRound = applicationRepository.countByCurrentRoundId(roundId);
        if (inRound > 0) {
            throw new BadRequestException(inRound + (inRound == 1 ? " candidate is" : " candidates are")
                    + " in this round. Move them to another round first.");
        }
        List<JobSelectionRound> rounds = new ArrayList<>(JobRoundSync.ordered(job));
        rounds.remove(round);
        roundSync.apply(job, rounds);
        roundsChanged(jobId);
        return pipeline(jobId);
    }

    @Transactional
    public Pipeline reorderRounds(Long jobId, List<Long> roundIds) {
        Job job = findEditableJob(jobId);
        List<JobSelectionRound> current = JobRoundSync.ordered(job);
        Set<Long> currentIds = current.stream().map(JobSelectionRound::getId).collect(Collectors.toSet());
        if (roundIds == null || roundIds.size() != current.size()
                || !currentIds.equals(new LinkedHashSet<>(roundIds))) {
            throw new BadRequestException("The new order must list each round of this job exactly once");
        }
        Map<Long, JobSelectionRound> byId = current.stream()
                .collect(Collectors.toMap(JobSelectionRound::getId, r -> r));
        roundSync.apply(job, roundIds.stream().map(byId::get).toList());
        roundsChanged(jobId);
        return pipeline(jobId);
    }

    // ------------------------------------------------------------------ archive

    @Transactional
    public JobCard setArchived(Long jobId, boolean archived) {
        Job job = findJob(jobId);
        if (isDeleted(job)) {
            throw new BadRequestException("This job was deleted; it already sits with the archived jobs");
        }
        if (archived && job.isOpen()) {
            throw new BadRequestException("Close the job to applications before archiving it");
        }
        job.setRecruitmentArchived(archived);
        job.setArchivedAt(archived ? LocalDateTime.now() : null);
        jobRepository.save(job);
        liveUpdates.toStaff(LiveUpdates.APPLICATIONS);
        return pipeline(jobId).job();
    }

    // ------------------------------------------------------------------ actions

    @Transactional
    public RecruitmentActionResult act(String staffEmail, Long jobId, RecruitmentActionRequest request) {
        Job job = findEditableJob(jobId);
        User reviewer = userRepository.findByEmailAndIsDeletedFalse(staffEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", staffEmail));
        List<JobSelectionRound> rounds = JobRoundSync.ordered(job);
        JobSelectionRound target = null;
        if (request.action() == RecruitmentAction.MOVE_TO_ROUND) {
            if (request.roundId() == null) {
                throw new BadRequestException("Choose the round to move the candidates to");
            }
            target = findRound(job, request.roundId());
        }
        String remarks = blankToNull(request.remarks());
        String role = ApplicationService.describeJob(job);

        List<Long> updated = new ArrayList<>();
        List<RecruitmentActionResult.Skipped> skipped = new ArrayList<>();
        // Same text -> one notification event for all its recipients.
        Map<List<String>, List<Long>> notices = new LinkedHashMap<>();

        for (Long applicationId : new LinkedHashSet<>(request.applicationIds())) {
            JobApplication application = applicationRepository.findWithTimelineById(applicationId).orElse(null);
            if (application == null || application.getJob() == null
                    || !Objects.equals(application.getJob().getId(), jobId)) {
                skipped.add(new RecruitmentActionResult.Skipped(applicationId, null, "Not an applicant of this job"));
                continue;
            }
            String name = application.getStudentProfile() == null ? null : application.getStudentProfile().getFullName();
            try {
                Move move = plan(request.action(), application, rounds, target, request.stageDate());
                // Checked here, not inside applyStaffChange: an exception thrown through that
                // transactional call would mark the whole batch for rollback.
                if (!ApplicationService.isAllowedTransition(application.getStatus(), move.status)) {
                    throw new BadRequestException("Application is " + ApplicationService.formatStatus(
                            application.getStatus()).toLowerCase(Locale.ROOT) + "; it cannot move to " + move.stage);
                }
                applicationService.applyStaffChange(application, reviewer, move.status, move.stage, move.round,
                        remarks, move.date, move.timelineStatus);
                recordResults(application, move, reviewer, remarks);
                updated.add(applicationId);
                if (request.shouldNotify() && application.getStudentProfile() != null
                        && application.getStudentProfile().getUser() != null) {
                    notices.computeIfAbsent(List.of(move.stage, notice(role, move, remarks)), k -> new ArrayList<>())
                            .add(application.getStudentProfile().getUser().getId());
                }
            } catch (BadRequestException e) {
                skipped.add(new RecruitmentActionResult.Skipped(applicationId, name, e.getMessage()));
            }
        }
        int notified = 0;
        for (Map.Entry<List<String>, List<Long>> entry : notices.entrySet()) {
            applicationService.notifyStudents(entry.getValue(), reviewer, jobId,
                    "Application update: " + entry.getKey().get(0) + " - " + role, entry.getKey().get(1));
            notified += entry.getValue().size();
        }
        return new RecruitmentActionResult(updated, skipped, notified);
    }

    /** What an action does to one application. */
    private static final class Move {
        ApplicationStatus status;
        String stage;
        JobSelectionRound round;
        LocalDate date;
        TimelineStatus timelineStatus = TimelineStatus.DONE;
        /** Result to record for {@link #decidedRound}. */
        RoundResult decided;
        JobSelectionRound decidedRound;
        /** Round the application enters (PENDING result). */
        JobSelectionRound entered;
    }

    private static Move plan(RecruitmentAction action, JobApplication application, List<JobSelectionRound> rounds,
                             JobSelectionRound target, LocalDate stageDate) {
        ApplicationStatus status = application.getStatus();
        JobSelectionRound current = application.getCurrentRound();
        Move move = new Move();
        move.date = stageDate != null ? stageDate : LocalDate.now();
        switch (action) {
            case REVIEW -> {
                move.status = ApplicationStatus.UNDER_REVIEW;
                move.stage = "Under Review";
            }
            case SHORTLIST -> {
                move.status = ApplicationStatus.SHORTLISTED;
                move.stage = "Shortlisted";
            }
            case MOVE_TO_ROUND -> {
                if (current != null && Objects.equals(current.getId(), target.getId())
                        && status == ApplicationStatus.INTERVIEW) {
                    throw new BadRequestException("Already in " + label(target));
                }
                enterRound(move, target, stageDate);
                if (current != null && !Objects.equals(current.getId(), target.getId())
                        && current.getRoundNumber() < target.getRoundNumber()) {
                    move.decided = RoundResult.CLEARED;
                    move.decidedRound = current;
                }
            }
            case CLEAR_ROUND -> {
                if (current == null || status != ApplicationStatus.INTERVIEW) {
                    throw new BadRequestException("Not in a selection round");
                }
                move.decided = RoundResult.CLEARED;
                move.decidedRound = current;
                JobSelectionRound next = rounds.stream()
                        .filter(r -> r.getRoundNumber() > current.getRoundNumber())
                        .findFirst().orElse(null);
                if (next != null) {
                    enterRound(move, next, stageDate);
                } else {
                    move.status = ApplicationStatus.INTERVIEW;
                    move.stage = "Cleared all rounds - awaiting final decision";
                    move.round = current;
                }
            }
            case SELECT -> {
                move.status = ApplicationStatus.SELECTED;
                move.stage = "Selected";
                move.round = current;
                if (current != null) {
                    move.decided = RoundResult.CLEARED;
                    move.decidedRound = current;
                }
            }
            case REJECT, MARK_ABSENT -> {
                boolean absent = action == RecruitmentAction.MARK_ABSENT;
                if (absent && current == null) {
                    throw new BadRequestException("Not in a selection round");
                }
                move.status = ApplicationStatus.REJECTED;
                move.round = current;
                move.timelineStatus = TimelineStatus.FAILED;
                if (current != null && status == ApplicationStatus.INTERVIEW) {
                    move.stage = (absent ? "Absent for " : "Not cleared ") + label(current);
                    move.decided = absent ? RoundResult.ABSENT : RoundResult.NOT_CLEARED;
                    move.decidedRound = current;
                } else {
                    move.stage = "Rejected";
                }
            }
            case REOPEN -> {
                if (status != ApplicationStatus.REJECTED) {
                    throw new BadRequestException("Only rejected applications can be reopened");
                }
                move.status = ApplicationStatus.UNDER_REVIEW;
                move.stage = "Reopened for review";
            }
        }
        return move;
    }

    private static void enterRound(Move move, JobSelectionRound round, LocalDate stageDate) {
        move.status = ApplicationStatus.INTERVIEW;
        move.stage = label(round);
        move.round = round;
        move.entered = round;
        LocalDate when = stageDate != null ? stageDate : round.getScheduledOn();
        move.date = when != null ? when : LocalDate.now();
        move.timelineStatus = move.date.isAfter(LocalDate.now()) ? TimelineStatus.UPCOMING : TimelineStatus.DONE;
    }

    /** Stage label of a round. Contains "Round" so student apps place it on the interview step. */
    static String label(JobSelectionRound round) {
        return "Round " + round.getRoundNumber() + ": " + round.getRoundName();
    }

    private void recordResults(JobApplication application, Move move, User reviewer, String remarks) {
        if (move.decidedRound != null && move.decided != null) {
            ApplicationRoundResult result = result(application, move.decidedRound);
            result.setResult(move.decided);
            result.setRemarks(remarks);
            result.setDecidedBy(reviewer);
            result.setDecidedAt(LocalDateTime.now());
            resultRepository.save(result);
            settleUpcoming(application, label(move.decidedRound),
                    move.decided == RoundResult.CLEARED ? TimelineStatus.DONE : TimelineStatus.FAILED);
        }
        if (move.entered != null) {
            ApplicationRoundResult result = result(application, move.entered);
            result.setResult(RoundResult.PENDING);
            result.setRemarks(null);
            result.setDecidedBy(null);
            result.setDecidedAt(null);
            resultRepository.save(result);
        }
    }

    /** A round shown as upcoming on the student's timeline is settled once its result is known. */
    private static void settleUpcoming(JobApplication application, String stageLabel, TimelineStatus outcome) {
        if (application.getTimeline() == null) {
            return;
        }
        for (ApplicationTimeline entry : application.getTimeline()) {
            if (entry.getStatus() == TimelineStatus.UPCOMING && stageLabel.equals(entry.getStageLabel())) {
                entry.setStatus(outcome);
            }
        }
    }

    private ApplicationRoundResult result(JobApplication application, JobSelectionRound round) {
        return resultRepository.findByApplicationIdAndRoundId(application.getId(), round.getId())
                .orElseGet(() -> ApplicationRoundResult.builder()
                        .application(application)
                        .round(round)
                        .result(RoundResult.PENDING)
                        .build());
    }

    private static String notice(String role, Move move, String remarks) {
        StringBuilder message = new StringBuilder("Your application for ").append(role)
                .append(" is now: ").append(move.stage).append('.');
        if (move.entered != null) {
            JobSelectionRound r = move.entered;
            if (move.timelineStatus == TimelineStatus.UPCOMING) {
                message.append("\nScheduled on ").append(move.date);
                if (r.getRoundMode() != null) {
                    message.append(" (").append(r.getRoundMode().name().toLowerCase(Locale.ROOT)).append(')');
                }
                message.append('.');
            }
            if (r.getDescription() != null) {
                message.append('\n').append(r.getDescription());
            }
        }
        if (remarks != null) {
            message.append("\nNote from the placement cell: ").append(remarks);
        }
        return message.toString();
    }

    // ------------------------------------------------------------------ export

    @Transactional(readOnly = true)
    public byte[] exportCsv(Long jobId) {
        Pipeline p = pipeline(jobId);
        StringBuilder csv = new StringBuilder("﻿");
        csv.append("Register No,Student,Department,Batch,CGPA,Active Backlogs,Email,Phone,Status,Current Stage,Applied On");
        for (Round r : p.rounds()) {
            csv.append(',').append(Csv.cell("R" + r.roundNumber() + " " + r.roundName()));
        }
        csv.append('\n');
        for (Applicant a : p.applicants()) {
            Map<Long, String> results = new HashMap<>();
            a.roundResults().forEach(r -> results.put(r.roundId(), r.result()));
            csv.append(Csv.cell(a.registerNumber())).append(',')
                    .append(Csv.cell(a.studentName())).append(',')
                    .append(Csv.cell(a.departmentCode())).append(',')
                    .append(Csv.cell(a.batch())).append(',')
                    .append(a.cgpa() == null ? "" : a.cgpa().toPlainString()).append(',')
                    .append(a.activeBacklogs() == null ? "" : a.activeBacklogs()).append(',')
                    .append(Csv.cell(a.email())).append(',')
                    .append(Csv.cell(a.phone())).append(',')
                    .append(a.status()).append(',')
                    .append(Csv.cell(a.currentStage())).append(',')
                    .append(a.appliedOn() == null ? "" : a.appliedOn().toLocalDate());
            for (Round r : p.rounds()) {
                csv.append(',').append(results.getOrDefault(r.id(), ""));
            }
            csv.append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ helpers

    static String academicYearOf(Job job) {
        LocalDate date = job.getPostedDate() != null ? job.getPostedDate()
                : job.getCreatedAt() != null ? job.getCreatedAt().toLocalDate() : LocalDate.now();
        return PlacementRecordService.academicYearOf(date);
    }

    private Job findJob(Long jobId) {
        return jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job", "id", jobId));
    }

    private Job findEditableJob(Long jobId) {
        Job job = findJob(jobId);
        if (isDeleted(job)) {
            throw new BadRequestException("This job was deleted. Its recruitment history is read-only.");
        }
        return job;
    }

    private static JobSelectionRound findRound(Job job, Long roundId) {
        return job.getSelectionRounds().stream()
                .filter(r -> Objects.equals(r.getId(), roundId))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("Selection round does not belong to this job"));
    }

    private static boolean isDeleted(Job job) {
        return Boolean.TRUE.equals(job.getIsDeleted());
    }

    private static boolean isArchived(Job job) {
        return Boolean.TRUE.equals(job.getRecruitmentArchived());
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
