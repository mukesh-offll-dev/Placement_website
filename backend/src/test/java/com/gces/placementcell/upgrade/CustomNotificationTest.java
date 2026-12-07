package com.gces.placementcell.upgrade;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gces.placementcell.entity.Company;
import com.gces.placementcell.entity.Department;
import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.JobApplication;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import com.gces.placementcell.entity.enums.EmploymentType;
import com.gces.placementcell.entity.enums.JobStatus;
import com.gces.placementcell.repository.AuditLogRepository;
import com.gces.placementcell.repository.CompanyRepository;
import com.gces.placementcell.repository.JobApplicationRepository;
import com.gces.placementcell.repository.JobRepository;
import com.gces.placementcell.repository.NotificationRecipientRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Admins and placement officers send their own notification to students or to a job's applicants. */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Send notification")
class CustomNotificationTest extends UpgradeTestSupport {

    @Autowired private NotificationRecipientRepository recipientRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobApplicationRepository applicationRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    private ObjectNode body(String audience) {
        return json.createObjectNode().put("audience", audience).put("title", "Drive briefing " + tag())
                .put("message", "Report to the seminar hall at 10 AM.").put("sendEmail", false);
    }

    private long inbox(Student s) {
        return recipientRepository.findByUserIdOrderByCreatedAtDesc(s.user().getId()).size();
    }

    @Test
    @DisplayName("Students of one department and batch: preview counts them, send reaches only them, audit records it")
    void studentsByDepartmentAndBatch() throws Exception {
        Department dept = newDepartment();
        Department other = newDepartment();
        Student a = student(dept, "2026");
        Student b = student(dept, "2027");
        Student c = student(other, "2026");

        ObjectNode req = body("STUDENTS").put("department", dept.getCode()).put("batch", "2026");
        JsonNode preview = call(post("/admin/notifications/send/preview"), officer().token(), req, 200).path("data");
        assertEquals(1, preview.path("count").asInt());

        long beforeB = inbox(b);
        long beforeC = inbox(c);
        JsonNode sent = call(post("/admin/notifications/send"), officer().token(), req, 200).path("data");
        assertEquals(1, sent.path("recipients").asInt());
        waitUntil("the chosen student gets it in-app", () -> inbox(a) >= 1);
        assertEquals(beforeB, inbox(b), "other batch untouched");
        assertEquals(beforeC, inbox(c), "other department untouched");
        assertTrue(auditLogRepository.findAll().stream().anyMatch(x -> "NOTIFICATION_SEND".equals(x.getAction())));

        // The whole department (any batch).
        ObjectNode wholeDept = body("STUDENTS").put("department", dept.getCode());
        assertEquals(2, call(post("/admin/notifications/send/preview"), admin().token(), wholeDept, 200)
                .path("data").path("count").asInt());
    }

    @Test
    @DisplayName("A job's applicants: withdrawn ones are left out unless a status is chosen")
    void jobApplicants() throws Exception {
        Department dept = newDepartment();
        Student applied = student(dept);
        Student withdrawn = student(dept);
        Actor admin = admin();
        Company company = companyRepository.save(Company.builder().name("Co " + tag()).build());
        Job job = jobRepository.save(Job.builder().company(company).jobRole("SDE").jobType(EmploymentType.FULL_TIME)
                .applicationDeadline(LocalDate.now().plusDays(5)).status(JobStatus.ACTIVE).isActive(true)
                .ctcValue(new BigDecimal("100000.00")).postedBy(admin.user()).build());
        applicationRepository.save(JobApplication.builder().job(job).studentProfile(applied.profile())
                .status(ApplicationStatus.APPLIED).consentGiven(true).build());
        applicationRepository.save(JobApplication.builder().job(job).studentProfile(withdrawn.profile())
                .status(ApplicationStatus.WITHDRAWN).consentGiven(true).build());

        ObjectNode req = body("JOB_APPLICANTS").put("jobId", job.getId());
        assertEquals(1, call(post("/admin/notifications/send/preview"), admin.token(), req, 200).path("data").path("count").asInt());
        call(post("/admin/notifications/send"), admin.token(), req, 200);
        waitUntil("the applicant gets it", () -> inbox(applied) >= 1);
        assertEquals(0, inbox(withdrawn));

        // Only shortlisted applicants: none, so nothing is sent.
        call(post("/admin/notifications/send"), admin.token(), req.deepCopy().put("applicationStatus", "SHORTLISTED"), 400);
        // A job is required.
        call(post("/admin/notifications/send/preview"), admin.token(), body("JOB_APPLICANTS"), 400);
    }

    @Test
    @DisplayName("One student by register number (any case): only that student gets it; unknown numbers are refused")
    void oneStudentByRegisterNumber() throws Exception {
        Department dept = newDepartment();
        Student target = student(dept);
        Student other = student(dept);
        String regNo = target.profile().getRollNo();

        ObjectNode req = body("STUDENT").put("registerNumber", " " + regNo.toLowerCase() + " ");
        JsonNode preview = call(post("/admin/notifications/send/preview"), officer().token(), req, 200).path("data");
        assertEquals(1, preview.path("count").asInt());
        assertTrue(preview.path("names").get(0).asText().contains(regNo), "preview names the student");

        long beforeOther = inbox(other);
        assertEquals(1, call(post("/admin/notifications/send"), admin().token(), req, 200).path("data").path("recipients").asInt());
        waitUntil("the student gets it in-app", () -> inbox(target) >= 1);
        assertEquals(beforeOther, inbox(other), "nobody else gets it");

        call(post("/admin/notifications/send/preview"), admin().token(), body("STUDENT").put("registerNumber", "NOSUCH" + tag()), 400);
        call(post("/admin/notifications/send/preview"), admin().token(), body("STUDENT"), 400);
    }

    @Test
    @DisplayName("Only admins and placement officers can send; title and message are required")
    void accessAndValidation() throws Exception {
        Student s = student(newDepartment());
        call(post("/admin/notifications/send"), s.token(), body("STUDENTS"), 403);
        call(post("/admin/notifications/send"), faculty(newDepartment()).token(), body("STUDENTS"), 403);
        call(post("/admin/notifications/send"), admin().token(), body("STUDENTS").put("title", " "), 400);
        call(post("/admin/notifications/send"), admin().token(), body("STUDENTS").put("message", ""), 400);
        call(post("/admin/notifications/send"), admin().token(), body("STUDENTS").putNull("audience"), 400);
    }
}
