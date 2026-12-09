package com.gces.placementcell.upgrade;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gces.placementcell.entity.Company;
import com.gces.placementcell.entity.Department;
import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.JobApplication;
import com.gces.placementcell.entity.JobSelectionRound;
import com.gces.placementcell.entity.PlacementRecord;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import com.gces.placementcell.entity.enums.EmploymentType;
import com.gces.placementcell.entity.enums.JobStatus;
import com.gces.placementcell.entity.enums.PlacementRecordSource;
import com.gces.placementcell.entity.enums.PlacementRecordStatus;
import com.gces.placementcell.entity.enums.PlacementStatus;
import com.gces.placementcell.entity.enums.TimelineStatus;
import com.gces.placementcell.repository.ApplicationTimelineRepository;
import com.gces.placementcell.repository.CompanyRepository;
import com.gces.placementcell.repository.JobApplicationRepository;
import com.gces.placementcell.repository.JobRepository;
import com.gces.placementcell.repository.NotificationRecipientRepository;
import com.gces.placementcell.repository.PlacementRecordRepository;
import com.gces.placementcell.service.JobRoundSync;
import com.gces.placementcell.service.PlacementRecordService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Job-based recruitment workspace, dynamic rounds, permanent placement records and analytics. */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Recruitment workspace and placement records")
class RecruitmentWorkspaceTest extends UpgradeTestSupport {

    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobApplicationRepository applicationRepository;
    @Autowired private ApplicationTimelineRepository timelineRepository;
    @Autowired private PlacementRecordRepository recordRepository;
    @Autowired private NotificationRecipientRepository recipientRepository;
    @Autowired private PlacementRecordService placementRecordService;
    @Autowired private JobRoundSync roundSync;
    @Autowired private TransactionTemplate tx;

    private Job job(Actor by, JobStatus status) {
        Company company = companyRepository.save(Company.builder().name("Co " + tag()).build());
        return jobRepository.save(Job.builder().company(company).jobRole("SDE " + tag())
                .jobType(EmploymentType.FULL_TIME)
                .applicationDeadline(status == JobStatus.CLOSED ? LocalDate.now().minusDays(1) : LocalDate.now().plusDays(5))
                .status(status).isActive(status != JobStatus.CLOSED)
                .ctcValue(new BigDecimal("650000.00")).ctcText("6.5 LPA").postedBy(by.user()).build());
    }

    private JobApplication apply(Job job, Student s, ApplicationStatus status) {
        return applicationRepository.save(JobApplication.builder().job(job).studentProfile(s.profile())
                .status(status).currentStage("Application Submitted").consentGiven(true).build());
    }

    private ObjectNode round(String name) {
        return json.createObjectNode().put("roundName", name).put("roundMode", "ONLINE");
    }

    private JsonNode act(Actor who, Job job, String action, Long roundId, List<Long> ids, int expected) throws Exception {
        ObjectNode body = json.createObjectNode().put("action", action).put("notifyStudents", true);
        if (roundId != null) {
            body.put("roundId", roundId);
        }
        ArrayNode arr = body.putArray("applicationIds");
        ids.forEach(arr::add);
        return call(post("/admin/recruitment/jobs/" + job.getId() + "/actions"), who.token(), body, expected).path("data");
    }

    private static List<Long> roundIds(JsonNode pipeline) {
        List<Long> ids = new ArrayList<>();
        pipeline.path("rounds").forEach(r -> ids.add(r.path("id").asLong()));
        return ids;
    }

    private JsonNode applicant(JsonNode pipeline, Long applicationId) {
        for (JsonNode a : pipeline.path("applicants")) {
            if (a.path("applicationId").asLong() == applicationId) {
                return a;
            }
        }
        return fail("applicant " + applicationId + " missing");
    }

    @Test
    @DisplayName("Board: current vs archived, archive needs a closed job, deleted jobs are archived and read-only")
    void boardAndArchive() throws Exception {
        Actor officer = officer();
        Job open = job(officer, JobStatus.ACTIVE);
        Job closed = job(officer, JobStatus.CLOSED);
        Job deleted = job(officer, JobStatus.CLOSED);
        Department dept = newDepartment();
        apply(open, student(dept), ApplicationStatus.APPLIED);
        apply(open, student(dept), ApplicationStatus.SHORTLISTED);
        JobApplication old = apply(deleted, student(dept), ApplicationStatus.APPLIED);

        JsonNode current = call(get("/admin/recruitment/jobs").param("search", open.getJobRole()), officer.token(), null, 200).path("data");
        assertEquals(1, current.size());
        assertEquals(2, current.get(0).path("totalApplicants").asLong());
        assertEquals(1, current.get(0).path("statusCounts").path("SHORTLISTED").asLong());
        assertFalse(current.get(0).path("deadlinePassed").asBoolean());

        // An open job cannot be archived; a closed one can, and moves to the archived view.
        call(post("/admin/recruitment/jobs/" + open.getId() + "/archive"), officer.token(), null, 400);
        call(post("/admin/recruitment/jobs/" + closed.getId() + "/archive"), officer.token(), null, 200);
        assertEquals(0, call(get("/admin/recruitment/jobs").param("search", closed.getJobRole()), officer.token(), null, 200).path("data").size());
        JsonNode archived = call(get("/admin/recruitment/jobs").param("view", "ARCHIVED").param("search", closed.getJobRole()),
                officer.token(), null, 200).path("data");
        assertTrue(archived.get(0).path("archived").asBoolean());
        call(post("/admin/recruitment/jobs/" + closed.getId() + "/unarchive"), officer.token(), null, 200);

        // Deleting a job keeps its applicants for the record, read-only.
        deleted.setIsDeleted(true);
        jobRepository.save(deleted);
        JsonNode gone = call(get("/admin/recruitment/jobs").param("view", "ARCHIVED").param("search", deleted.getJobRole()),
                officer.token(), null, 200).path("data");
        assertTrue(gone.get(0).path("deleted").asBoolean());
        JsonNode pipeline = call(get("/admin/recruitment/jobs/" + deleted.getId()), officer.token(), null, 200).path("data");
        assertTrue(pipeline.path("readOnly").asBoolean());
        assertEquals(1, pipeline.path("applicants").size());
        act(officer, deleted, "SHORTLIST", null, List.of(old.getId()), 400);

        // Students cannot reach the workspace.
        call(get("/admin/recruitment/jobs"), student(dept).token(), null, 403);
    }

    @Test
    @DisplayName("Rounds: add, insert, rename, reorder keep ids; a round with candidates cannot be removed")
    void roundsCrud() throws Exception {
        Actor admin = admin();
        Job job = job(admin, JobStatus.ACTIVE);
        String base = "/admin/recruitment/jobs/" + job.getId() + "/rounds";
        call(post(base), admin.token(), round("Aptitude"), 200);
        call(post(base), admin.token(), round("Technical"), 200);
        JsonNode p = call(post(base), admin.token(), round("Coding").put("position", 2), 200).path("data");
        List<Long> ids = roundIds(p);
        assertEquals(List.of("Aptitude", "Coding", "Technical"),
                List.of(p.path("rounds").get(0).path("roundName").asText(), p.path("rounds").get(1).path("roundName").asText(),
                        p.path("rounds").get(2).path("roundName").asText()));

        // Reorder: same rows, new numbers.
        List<Long> reversed = List.of(ids.get(2), ids.get(1), ids.get(0));
        ObjectNode order = json.createObjectNode();
        reversed.forEach(order.putArray("roundIds")::add);
        p = call(put(base + "/order"), admin.token(), order, 200).path("data");
        assertEquals(reversed, roundIds(p));
        assertEquals(1, p.path("rounds").get(0).path("roundNumber").asInt());
        call(put(base + "/order"), admin.token(), json.createObjectNode().set("roundIds", json.createArrayNode().add(ids.get(0))), 400);

        // Edit details.
        p = call(put(base + "/" + ids.get(1)), admin.token(),
                round("Live Coding").put("description", "90 minutes, lab 3").put("scheduledOn", LocalDate.now().plusDays(3).toString()), 200).path("data");
        assertEquals("Live Coding", p.path("rounds").get(1).path("roundName").asText());
        assertEquals("90 minutes, lab 3", p.path("rounds").get(1).path("description").asText());

        // A candidate in the first round blocks its removal.
        Student s = student(newDepartment());
        JobApplication app = apply(job, s, ApplicationStatus.SHORTLISTED);
        act(admin, job, "MOVE_TO_ROUND", reversed.get(0), List.of(app.getId()), 200);
        call(delete(base + "/" + reversed.get(0)), admin.token(), null, 400);
        p = call(delete(base + "/" + reversed.get(2)), admin.token(), null, 200).path("data");
        assertEquals(2, p.path("rounds").size());

        // Editing the job's round names keeps the matching rows (and the candidate's current round).
        Long keptId = reversed.get(0);
        tx.executeWithoutResult(status -> {
            Job j = jobRepository.findById(job.getId()).orElseThrow();
            roundSync.applyNames(j, List.of("HR", "technical", "Live Coding"));
        });
        p = call(get("/admin/recruitment/jobs/" + job.getId()), admin.token(), null, 200).path("data");
        assertEquals(3, p.path("rounds").size());
        assertEquals(keptId, p.path("rounds").get(1).path("id").asLong(), "Technical kept its id");
        assertEquals(keptId, applicant(p, app.getId()).path("currentRoundId").asLong());
    }

    @Test
    @DisplayName("Bulk moves: shortlist, rounds, clear, reject, select -> placement record; skips explained")
    void bulkPipeline() throws Exception {
        Actor officer = officer();
        Job job = job(officer, JobStatus.CLOSED); // deadline passed: staff still manage
        String base = "/admin/recruitment/jobs/" + job.getId() + "/rounds";
        call(post(base), officer.token(), round("Aptitude"), 200);
        List<Long> rounds = roundIds(call(post(base), officer.token(), round("Technical"), 200).path("data"));

        Department dept = newDepartment();
        Student a = student(dept);
        Student b = student(dept);
        Student c = student(dept);
        Student w = student(dept);
        JobApplication appA = apply(job, a, ApplicationStatus.APPLIED);
        JobApplication appB = apply(job, b, ApplicationStatus.APPLIED);
        JobApplication appC = apply(job, c, ApplicationStatus.APPLIED);
        JobApplication appW = apply(job, w, ApplicationStatus.WITHDRAWN);
        List<Long> all = List.of(appA.getId(), appB.getId(), appC.getId(), appW.getId());

        JsonNode r = act(officer, job, "SHORTLIST", null, all, 200);
        assertEquals(3, r.path("updated").size());
        assertEquals(1, r.path("skipped").size(), "withdrawn application is skipped");
        assertEquals(appW.getId(), r.path("skipped").get(0).path("applicationId").asLong());

        act(officer, job, "MOVE_TO_ROUND", rounds.get(0), List.of(appA.getId(), appB.getId(), appC.getId()), 200);
        waitUntil("one grouped notice per student", () ->
                recipientRepository.findByUserIdOrderByCreatedAtDesc(a.user().getId()).size() >= 2);

        // A and B clear Aptitude -> Technical; C is rejected in Aptitude.
        act(officer, job, "CLEAR_ROUND", null, List.of(appA.getId(), appB.getId()), 200);
        act(officer, job, "REJECT", null, List.of(appC.getId()), 200);
        JsonNode p = call(get("/admin/recruitment/jobs/" + job.getId()), officer.token(), null, 200).path("data");
        assertEquals(rounds.get(1), applicant(p, appA.getId()).path("currentRoundId").asLong());
        assertEquals("Round 2: Technical", applicant(p, appA.getId()).path("currentStage").asText());
        assertEquals("Not cleared Round 1: Aptitude", applicant(p, appC.getId()).path("currentStage").asText());
        assertEquals(2, p.path("rounds").get(0).path("cleared").asLong());
        assertEquals(1, p.path("rounds").get(0).path("notCleared").asLong());
        assertEquals(2, p.path("rounds").get(1).path("inRound").asLong());
        assertTrue(timelineRepository.findByJobApplicationIdOrderByDisplayOrderAsc(appC.getId()).stream()
                .anyMatch(t -> t.getStatus() == TimelineStatus.FAILED));

        // Clearing the last round waits for the final decision; then A is selected.
        act(officer, job, "CLEAR_ROUND", null, List.of(appA.getId()), 200);
        p = call(get("/admin/recruitment/jobs/" + job.getId()), officer.token(), null, 200).path("data");
        assertEquals("INTERVIEW", applicant(p, appA.getId()).path("status").asText());
        r = act(officer, job, "SELECT", null, List.of(appA.getId(), appC.getId()), 200);
        assertEquals(1, r.path("updated").size());
        assertEquals(1, r.path("skipped").size(), "a rejected application is not selected");

        PlacementRecord record = recordRepository.findByApplicationId(appA.getId()).orElseThrow();
        assertEquals(PlacementRecordSource.CAMPUS, record.getSource());
        assertEquals(PlacementRecordStatus.CONFIRMED, record.getStatus());
        assertEquals(new BigDecimal("650000.00"), record.getCtcValue());
        assertEquals(a.profile().getRollNo(), record.getRegisterNumber());
        assertEquals(PlacementStatus.PLACED, studentProfileRepository.findById(a.id()).orElseThrow().getPlacementStatus());

        // Offer withdrawn: the record is revoked (kept), the student is no longer placed.
        act(officer, job, "REJECT", null, List.of(appA.getId()), 200);
        record = recordRepository.findByApplicationId(appA.getId()).orElseThrow();
        assertEquals(PlacementRecordStatus.REVOKED, record.getStatus());
        assertNotEquals(PlacementStatus.PLACED, studentProfileRepository.findById(a.id()).orElseThrow().getPlacementStatus());

        // Reopen C and export.
        act(officer, job, "REOPEN", null, List.of(appC.getId()), 200);
        MvcResult csv = mockMvc.perform(get("/admin/recruitment/jobs/" + job.getId() + "/export")
                .header("Authorization", "Bearer " + officer.token())).andReturn();
        assertEquals(200, csv.getResponse().getStatus());
        assertTrue(csv.getResponse().getContentAsString().contains("R2 Technical"));
    }

    @Test
    @DisplayName("Records: manual add by register no., officer cannot revoke, admin revokes and restores, no delete")
    void recordsAndAnalytics() throws Exception {
        Actor admin = admin();
        Actor officer = officer();
        Department dept = newDepartment();
        Student s = student(dept, "2022-2026");
        student(dept, "2022-2026");

        ObjectNode body = json.createObjectNode().put("registerNumber", s.profile().getRollNo().toLowerCase())
                .put("companyName", "Offcampus " + tag()).put("jobRole", "Analyst").put("ctcValue", 1200000)
                .put("placementDate", "2026-02-10");
        JsonNode rec = call(post("/admin/placement-records"), officer.token(), body, 200).path("data");
        long id = rec.path("id").asLong();
        assertEquals("MANUAL", rec.path("source").asText());
        assertEquals("2025-26", rec.path("academicYear").asText());
        assertEquals(PlacementStatus.PLACED, studentProfileRepository.findById(s.id()).orElseThrow().getPlacementStatus());

        call(post("/admin/placement-records/" + id + "/revoke"), officer.token(),
                json.createObjectNode().put("reason", "Offer declined"), 403);
        call(delete("/admin/placement-records/" + id), admin.token(), null, 405);

        JsonNode analytics = call(get("/admin/placement-analytics").param("academicYear", "2025-26")
                .param("department", dept.getCode()), officer.token(), null, 200).path("data");
        assertEquals(2, analytics.path("summary").path("studentsInScope").asLong());
        assertEquals(1, analytics.path("summary").path("placedStudents").asLong());
        assertEquals(50.0, analytics.path("summary").path("placementRate").asDouble());
        assertEquals(12.0, analytics.path("summary").path("highestCtcLpa").asDouble());

        JsonNode list = call(get("/admin/placement-records").param("department", dept.getCode()), officer.token(), null, 200).path("data");
        assertEquals(1, list.path("totalElements").asLong());

        call(post("/admin/placement-records/" + id + "/revoke"), admin.token(),
                json.createObjectNode().put("reason", "Offer declined"), 200);
        assertNotEquals(PlacementStatus.PLACED, studentProfileRepository.findById(s.id()).orElseThrow().getPlacementStatus());
        assertEquals(0, call(get("/admin/placement-analytics").param("department", dept.getCode()), admin.token(), null, 200)
                .path("data").path("summary").path("placedStudents").asLong());
        call(post("/admin/placement-records/" + id + "/restore"), admin.token(), null, 200);
        assertEquals(PlacementStatus.PLACED, studentProfileRepository.findById(s.id()).orElseThrow().getPlacementStatus());

        MvcResult csv = mockMvc.perform(get("/admin/placement-records/export").param("department", dept.getCode())
                .header("Authorization", "Bearer " + officer.token())).andReturn();
        assertEquals(200, csv.getResponse().getStatus());
        assertTrue(csv.getResponse().getContentAsString().contains("Analyst"));
        assertTrue(call(get("/admin/placement-records/filters"), officer.token(), null, 200)
                .path("data").path("departments").toString().contains(dept.getCode()));
    }

    @Test
    @DisplayName("Backfill: older PLACED students and SELECTED applications get records once")
    void backfill() throws Exception {
        Actor admin = admin();
        Department dept = newDepartment();
        Student legacy = student(dept);
        legacy.profile().setPlacementStatus(PlacementStatus.PLACED);
        legacy.profile().setPlacedOn(LocalDate.of(2024, 3, 1));
        studentProfileRepository.save(legacy.profile());
        Student selected = student(dept);
        JobApplication app = apply(job(admin, JobStatus.CLOSED), selected, ApplicationStatus.SELECTED);

        placementRecordService.backfill();
        int again = placementRecordService.backfill();
        assertEquals(0, again);
        assertEquals(PlacementRecordSource.CAMPUS, recordRepository.findByApplicationId(app.getId()).orElseThrow().getSource());
        List<PlacementRecord> legacyRecords = recordRepository.findByStudentIdAndStatus(legacy.id(), PlacementRecordStatus.CONFIRMED);
        assertEquals(1, legacyRecords.size());
        assertEquals(PlacementRecordSource.LEGACY, legacyRecords.get(0).getSource());
        assertEquals("2023-24", legacyRecords.get(0).getAcademicYear());
    }
}
