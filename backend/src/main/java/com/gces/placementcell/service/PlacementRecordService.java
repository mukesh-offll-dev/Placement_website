package com.gces.placementcell.service;

import com.gces.placementcell.dto.recruitment.PlacementRecordRequest;
import com.gces.placementcell.dto.recruitment.PlacementRecordResponse;
import com.gces.placementcell.entity.Company;
import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.JobApplication;
import com.gces.placementcell.entity.PlacementRecord;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import com.gces.placementcell.entity.enums.PlacementRecordSource;
import com.gces.placementcell.entity.enums.PlacementRecordStatus;
import com.gces.placementcell.entity.enums.PlacementStatus;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.CompanyRepository;
import com.gces.placementcell.repository.DepartmentRepository;
import com.gces.placementcell.repository.JobApplicationRepository;
import com.gces.placementcell.repository.PlacementRecordRepository;
import com.gces.placementcell.repository.StudentProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The permanent placement repository. Records are made automatically when an application is
 * SELECTED, by staff for off-campus or older placements, and once at startup for history that
 * predates this table. They are never deleted: a cancelled offer is revoked and can be restored.
 * The student's placement status follows their confirmed records.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlacementRecordService {

    private final PlacementRecordRepository recordRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final JobApplicationRepository applicationRepository;
    private final CompanyRepository companyRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final LiveUpdates liveUpdates;

    /** Academic years run June to May: 15 Aug 2026 -> "2026-27", 10 Mar 2027 -> "2026-27". */
    public static String academicYearOf(LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        int start = d.getMonthValue() >= 6 ? d.getYear() : d.getYear() - 1;
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

    /** First calendar year of an academic year label ("2026-27" -> 2026), or null if malformed. */
    public static Integer startYearOf(String academicYear) {
        if (academicYear == null || !academicYear.matches("\\d{4}-\\d{2}")) {
            return null;
        }
        return Integer.parseInt(academicYear.substring(0, 4));
    }

    // ------------------------------------------------------------------ hooks from applications

    /** An application became SELECTED: create its record, or restore the one revoked earlier. */
    @Transactional
    public void onSelected(JobApplication application, User actor, String outcome) {
        if (application == null || application.getId() == null || application.getStudentProfile() == null) {
            return;
        }
        PlacementRecord record = recordRepository.findByApplicationId(application.getId()).orElse(null);
        if (record != null) {
            if (record.getStatus() == PlacementRecordStatus.REVOKED) {
                record.setStatus(PlacementRecordStatus.CONFIRMED);
                record.setRevokeReason(null);
                record.setRevokedAt(null);
                record.setPlacementDate(LocalDate.now());
                record.setAcademicYear(academicYearOf(record.getPlacementDate()));
                if (outcome != null) {
                    record.setRecruitmentOutcome(clip(outcome, 500));
                }
                record.setUpdatedBy(actor);
                recordRepository.save(record);
            }
            return;
        }
        record = fromApplication(application, LocalDate.now(), PlacementRecordSource.CAMPUS);
        record.setRecruitmentOutcome(clip(outcome, 500));
        record.setCreatedBy(actor);
        record.setUpdatedBy(actor);
        recordRepository.save(record);
    }

    /** An application left SELECTED (offer revoked or declined): revoke its record. */
    @Transactional
    public void onDeselected(JobApplication application, User actor, String reason) {
        if (application == null || application.getId() == null) {
            return;
        }
        recordRepository.findByApplicationId(application.getId())
                .filter(PlacementRecord::isConfirmed)
                .ifPresent(record -> {
                    record.setStatus(PlacementRecordStatus.REVOKED);
                    record.setRevokedAt(LocalDateTime.now());
                    record.setRevokeReason(clip(reason == null || reason.isBlank()
                            ? "Application moved out of Selected" : reason.trim(), 500));
                    record.setUpdatedBy(actor);
                    recordRepository.save(record);
                });
    }

    /**
     * A staff member marked a student PLACED on their profile. Makes sure a confirmed record backs
     * it (a MANUAL one from the profile's company, CTC and date) when none exists.
     */
    @Transactional
    public void onProfileMarkedPlaced(StudentProfile profile, User actor) {
        if (profile == null || profile.getId() == null || profile.getPlacementStatus() != PlacementStatus.PLACED) {
            return;
        }
        if (!recordRepository.findByStudentIdAndStatus(profile.getId(), PlacementRecordStatus.CONFIRMED).isEmpty()) {
            return;
        }
        recordRepository.save(fromProfile(profile, PlacementRecordSource.MANUAL, actor));
    }

    // ------------------------------------------------------------------ staff operations

    @Transactional(readOnly = true)
    public Page<PlacementRecordResponse> search(String search, String academicYear, String department,
                                                PlacementRecordStatus status, String company, String batch,
                                                int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 200),
                Sort.by(Sort.Direction.DESC, "placementDate").and(Sort.by(Sort.Direction.DESC, "id")));
        return query(search, academicYear, department, status, company, batch, pageable)
                .map(PlacementRecordResponse::from);
    }

    private Page<PlacementRecord> query(String search, String academicYear, String department,
                                        PlacementRecordStatus status, String company, String batch,
                                        Pageable pageable) {
        String s = blank(search) ? "" : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        return recordRepository.search(
                blank(academicYear), blank(academicYear) ? "" : academicYear.trim(),
                blank(department), blank(department) ? "" : department.trim().toUpperCase(Locale.ROOT),
                status == null, status == null ? PlacementRecordStatus.CONFIRMED : status,
                blank(company), blank(company) ? "" : company.trim().toLowerCase(Locale.ROOT),
                blank(batch), blank(batch) ? "" : batch.trim(),
                blank(search), s,
                pageable);
    }

    /** Values for the filter menus: years, departments, companies and batches present in records. */
    @Transactional(readOnly = true)
    public Map<String, List<String>> filters() {
        List<PlacementRecord> all = recordRepository.findAll();
        TreeSet<String> years = new TreeSet<>(Comparator.reverseOrder());
        TreeSet<String> departments = new TreeSet<>();
        TreeSet<String> companies = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        TreeSet<String> batches = new TreeSet<>(Comparator.reverseOrder());
        for (PlacementRecord r : all) {
            addIfPresent(years, r.getAcademicYear());
            addIfPresent(departments, r.getDepartmentCode());
            addIfPresent(companies, r.getCompanyName());
            addIfPresent(batches, r.getBatch());
        }
        years.add(academicYearOf(LocalDate.now()));
        return Map.of(
                "academicYears", new ArrayList<>(years),
                "departments", new ArrayList<>(departments),
                "companies", new ArrayList<>(companies),
                "batches", new ArrayList<>(batches));
    }

    @Transactional(readOnly = true)
    public PlacementRecordResponse get(Long id) {
        return PlacementRecordResponse.from(find(id));
    }

    @Transactional
    public PlacementRecordResponse create(String actorEmail, PlacementRecordRequest request) {
        User actor = actor(actorEmail);
        StudentProfile student = resolveStudent(request);
        PlacementRecord record = fromProfile(student, PlacementRecordSource.MANUAL, actor);
        applyEdits(record, request, true);
        PlacementRecord saved = recordRepository.save(record);
        syncStudent(student);
        return PlacementRecordResponse.from(saved);
    }

    @Transactional
    public PlacementRecordResponse update(String actorEmail, Long id, PlacementRecordRequest request) {
        PlacementRecord record = find(id);
        applyEdits(record, request, false);
        record.setUpdatedBy(actor(actorEmail));
        PlacementRecord saved = recordRepository.save(record);
        syncStudent(saved.getStudent());
        return PlacementRecordResponse.from(saved);
    }

    @Transactional
    public PlacementRecordResponse revoke(String actorEmail, Long id, String reason) {
        PlacementRecord record = find(id);
        if (record.getStatus() == PlacementRecordStatus.REVOKED) {
            throw new BadRequestException("This placement record is already revoked");
        }
        record.setStatus(PlacementRecordStatus.REVOKED);
        record.setRevokeReason(clip(reason == null ? null : reason.trim(), 500));
        record.setRevokedAt(LocalDateTime.now());
        record.setUpdatedBy(actor(actorEmail));
        PlacementRecord saved = recordRepository.save(record);
        syncStudent(saved.getStudent());
        return PlacementRecordResponse.from(saved);
    }

    @Transactional
    public PlacementRecordResponse restore(String actorEmail, Long id) {
        PlacementRecord record = find(id);
        if (record.getStatus() == PlacementRecordStatus.CONFIRMED) {
            throw new BadRequestException("This placement record is already confirmed");
        }
        record.setStatus(PlacementRecordStatus.CONFIRMED);
        record.setRevokeReason(null);
        record.setRevokedAt(null);
        record.setUpdatedBy(actor(actorEmail));
        PlacementRecord saved = recordRepository.save(record);
        syncStudent(saved.getStudent());
        return PlacementRecordResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public byte[] exportCsv(String search, String academicYear, String department,
                            PlacementRecordStatus status, String company, String batch) {
        List<PlacementRecord> rows = query(search, academicYear, department, status, company, batch,
                PageRequest.of(0, 100_000, Sort.by(Sort.Direction.DESC, "placementDate"))).getContent();
        StringBuilder csv = new StringBuilder("﻿");
        csv.append("Register No,Student,Department,Batch,Company,Role,Employment Type,CTC (INR),CTC,"
                + "Placement Date,Academic Year,Source,Status,Outcome,Remarks,Revoke Reason\n");
        for (PlacementRecord r : rows) {
            csv.append(Csv.cell(r.getRegisterNumber())).append(',')
                    .append(Csv.cell(r.getStudentName())).append(',')
                    .append(Csv.cell(r.getDepartmentCode())).append(',')
                    .append(Csv.cell(r.getBatch())).append(',')
                    .append(Csv.cell(r.getCompanyName())).append(',')
                    .append(Csv.cell(r.getJobRole())).append(',')
                    .append(Csv.cell(r.getEmploymentType() == null ? null : r.getEmploymentType().name())).append(',')
                    .append(r.getCtcValue() == null ? "" : r.getCtcValue().toPlainString()).append(',')
                    .append(Csv.cell(r.getCtcText())).append(',')
                    .append(r.getPlacementDate() == null ? "" : r.getPlacementDate()).append(',')
                    .append(Csv.cell(r.getAcademicYear())).append(',')
                    .append(r.getSource()).append(',')
                    .append(r.getStatus()).append(',')
                    .append(Csv.cell(r.getRecruitmentOutcome())).append(',')
                    .append(Csv.cell(r.getRemarks())).append(',')
                    .append(Csv.cell(r.getRevokeReason())).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ backfill

    /**
     * Brings history that predates this table into it: every SELECTED application without a record
     * becomes a CAMPUS record, and every PLACED student with no record at all a LEGACY one. Safe to
     * run repeatedly: anything that already has a record is skipped.
     *
     * @return number of records created
     */
    @Transactional
    public int backfill() {
        int created = 0;
        for (JobApplication application : applicationRepository.findSelectedWithoutPlacementRecord()) {
            PlacementRecord record = fromApplication(application, placementDateFor(application),
                    PlacementRecordSource.CAMPUS);
            record.setRecruitmentOutcome(application.getCurrentStage() == null ? "Selected"
                    : clip(application.getCurrentStage(), 500));
            recordRepository.save(record);
            created++;
        }
        for (StudentProfile profile : studentProfileRepository.findPlacedWithoutPlacementRecord()) {
            recordRepository.save(fromProfile(profile, PlacementRecordSource.LEGACY, null));
            created++;
        }
        return created;
    }

    private static LocalDate placementDateFor(JobApplication application) {
        StudentProfile profile = application.getStudentProfile();
        if (profile != null && profile.getPlacedOn() != null && profile.getPlacedCompany() != null
                && application.getJob() != null && application.getJob().getCompany() != null
                && Objects.equals(profile.getPlacedCompany().getId(), application.getJob().getCompany().getId())) {
            return profile.getPlacedOn();
        }
        if (application.getUpdatedAt() != null) {
            return application.getUpdatedAt().toLocalDate();
        }
        return application.getAppliedOn() == null ? LocalDate.now() : application.getAppliedOn().toLocalDate();
    }

    // ------------------------------------------------------------------ helpers

    /** The student's placement status follows their confirmed records. */
    void syncStudent(StudentProfile student) {
        if (student == null || student.getId() == null) {
            return;
        }
        List<PlacementRecord> confirmed = recordRepository.findByStudentIdAndStatus(
                student.getId(), PlacementRecordStatus.CONFIRMED);
        if (!confirmed.isEmpty()) {
            PlacementRecord latest = confirmed.stream()
                    .max(Comparator.comparing(PlacementRecord::getPlacementDate)
                            .thenComparing(PlacementRecord::getId))
                    .orElseThrow();
            student.setPlacementStatus(PlacementStatus.PLACED);
            student.setPlacedCompany(latest.getCompany());
            student.setPlacedCtc(latest.getCtcValue());
            student.setPlacedOn(latest.getPlacementDate());
        } else if (student.getPlacementStatus() == PlacementStatus.PLACED) {
            student.setPlacementStatus(PlacementStatus.ACTIVE);
            student.setPlacedCompany(null);
            student.setPlacedCtc(null);
            student.setPlacedOn(null);
        }
        studentProfileRepository.save(student);
        liveUpdates.toUser(student.getUser(), LiveUpdates.PROFILE);
        liveUpdates.toStaff(LiveUpdates.PLACEMENTS);
    }

    private PlacementRecord fromApplication(JobApplication application, LocalDate date, PlacementRecordSource source) {
        StudentProfile student = application.getStudentProfile();
        Job job = application.getJob();
        PlacementRecord record = snapshotStudent(student);
        record.setApplication(application);
        record.setJob(job);
        if (job != null) {
            record.setCompany(job.getCompany());
            record.setCompanyName(clip(job.getCompany() == null ? "Unknown company" : job.getCompany().getName(), 150));
            record.setJobRole(clip(job.getJobRole() == null ? "Unknown role" : job.getJobRole(), 150));
            record.setEmploymentType(job.getEmploymentType());
            record.setCtcValue(job.getCtcValue());
            record.setCtcText(clip(job.getCtcText(), 30));
        }
        record.setPlacementDate(date);
        record.setAcademicYear(academicYearOf(date));
        record.setSource(source);
        record.setStatus(PlacementRecordStatus.CONFIRMED);
        return record;
    }

    private PlacementRecord fromProfile(StudentProfile student, PlacementRecordSource source, User actor) {
        PlacementRecord record = snapshotStudent(student);
        Company company = student.getPlacedCompany();
        record.setCompany(company);
        record.setCompanyName(company == null ? "Not recorded" : clip(company.getName(), 150));
        record.setJobRole("Not recorded");
        record.setCtcValue(student.getPlacedCtc());
        LocalDate date = student.getPlacedOn() != null ? student.getPlacedOn() : LocalDate.now();
        record.setPlacementDate(date);
        record.setAcademicYear(academicYearOf(date));
        record.setSource(source);
        record.setStatus(PlacementRecordStatus.CONFIRMED);
        record.setCreatedBy(actor);
        record.setUpdatedBy(actor);
        return record;
    }

    private PlacementRecord snapshotStudent(StudentProfile student) {
        String code = student.getDepartmentCode();
        String deptName = student.getDepartment();
        if (code != null && !code.isBlank()) {
            deptName = departmentRepository.findByCodeIgnoreCase(code).map(d -> d.getName()).orElse(deptName);
        }
        return PlacementRecord.builder()
                .student(student)
                .registerNumber(clip(student.getRollNo() == null ? "-" : student.getRollNo(), 20))
                .studentName(clip(student.getFullName() == null || student.getFullName().isBlank()
                        ? "Unnamed student" : student.getFullName().trim(), 120))
                .departmentCode(clip(code == null ? null : code.toUpperCase(Locale.ROOT), 10))
                .departmentName(clip(deptName, 100))
                .batch(clip(student.getBatch(), 20))
                .degree(clip(student.getDegree(), 100))
                .build();
    }

    private void applyEdits(PlacementRecord record, PlacementRecordRequest request, boolean creating) {
        if (request.companyId() != null) {
            Company company = companyRepository.findById(request.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Company", "id", request.companyId()));
            record.setCompany(company);
            record.setCompanyName(clip(company.getName(), 150));
        } else if (!blank(request.companyName())) {
            String name = request.companyName().trim();
            record.setCompany(companyRepository.findByNameIgnoreCase(name).orElse(null));
            record.setCompanyName(clip(name, 150));
        } else if (creating) {
            throw new BadRequestException("Company is required");
        }
        if (!blank(request.jobRole())) {
            record.setJobRole(clip(request.jobRole().trim(), 150));
        } else if (creating) {
            throw new BadRequestException("Role is required");
        }
        if (request.employmentType() != null) {
            record.setEmploymentType(request.employmentType());
        }
        if (request.ctcValue() != null) {
            record.setCtcValue(request.ctcValue());
        } else if (creating) {
            record.setCtcValue(null);
        }
        if (request.ctcText() != null) {
            record.setCtcText(blank(request.ctcText()) ? null : request.ctcText().trim());
        }
        if (request.placementDate() != null) {
            if (request.placementDate().isAfter(LocalDate.now().plusYears(1))) {
                throw new BadRequestException("Placement date is too far in the future");
            }
            record.setPlacementDate(request.placementDate());
            record.setAcademicYear(academicYearOf(request.placementDate()));
        } else if (creating) {
            record.setPlacementDate(LocalDate.now());
            record.setAcademicYear(academicYearOf(LocalDate.now()));
        }
        if (!blank(request.academicYear())) {
            if (startYearOf(request.academicYear().trim()) == null) {
                throw new BadRequestException("Academic year must look like 2026-27");
            }
            record.setAcademicYear(request.academicYear().trim());
        }
        if (request.recruitmentOutcome() != null) {
            record.setRecruitmentOutcome(blank(request.recruitmentOutcome()) ? null : request.recruitmentOutcome().trim());
        }
        if (request.remarks() != null) {
            record.setRemarks(blank(request.remarks()) ? null : request.remarks().trim());
        }
    }

    private StudentProfile resolveStudent(PlacementRecordRequest request) {
        if (request.studentId() != null) {
            return studentProfileRepository.findById(request.studentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student", "id", request.studentId()));
        }
        if (!blank(request.registerNumber())) {
            String reg = request.registerNumber().trim().toUpperCase(Locale.ROOT);
            return studentProfileRepository.findByRollNo(reg)
                    .orElseThrow(() -> new BadRequestException("No student has register number " + reg));
        }
        throw new BadRequestException("Choose the student (register number)");
    }

    private PlacementRecord find(Long id) {
        return recordRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Placement record", "id", id));
    }

    private User actor(String email) {
        return email == null ? null : userRepository.findByEmailAndIsDeletedFalse(email).orElse(null);
    }

    private static void addIfPresent(TreeSet<String> set, String value) {
        if (value != null && !value.isBlank()) {
            set.add(value);
        }
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
