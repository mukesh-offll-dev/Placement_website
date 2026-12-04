package com.gces.placement.student

import com.gces.placement.student.core.*
import com.gces.placement.student.data.AppJson
import com.gces.placement.student.data.JobApplication
import com.gces.placement.student.data.JobSummary
import com.gces.placement.student.data.SessionUser
import com.gces.placement.student.data.StudentProfile
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class CoreLogicTest {

    private fun json(s: String): JsonObject = AppJson.parseToJsonElement(s).jsonObject

    private val profile = StudentProfile(cgpa = 7.5, activeBacklogs = 0, batch = "2022-2026", departmentCode = "CSE", degree = "B.E CSE")

    // ------------------------------------------------------------------ eligibility (mirrors jobEligibility.js)

    @Test fun eligibleWhenAllRulesPass() {
        assertTrue(Eligibility.reasons(7.0, false, 2026, listOf("cse", "ECE"), listOf("B.E"), profile).isEmpty())
    }

    @Test fun ineligibilityReasonsInOrder() {
        val p = profile.copy(cgpa = 6.0, activeBacklogs = 2, batch = "2021-2025", departmentCode = "MECH", degree = "B.Tech IT")
        val r = Eligibility.reasons(7.0, false, 2026, listOf("CSE"), listOf("B.E"), p)
        assertEquals(
            listOf(
                "This job requires a minimum CGPA of 7",
                "This job does not allow active backlogs",
                "This job is only open to the 2026 graduating batch",
                "This job is not open to your department",
                "This job is not open to your degree",
            ), r,
        )
    }

    @Test fun missingCgpaSaysSo() {
        val r = Eligibility.reasons(6.5, null, null, emptyList(), emptyList(), profile.copy(cgpa = null))
        assertEquals("This job requires a minimum CGPA of 6.5 and your profile has no CGPA on file", r.single())
    }

    @Test fun nullBacklogsAllowedIsTreatedAsAllowedOnClient() {
        assertTrue(Eligibility.reasons(null, null, null, emptyList(), emptyList(), profile.copy(activeBacklogs = 3)).isEmpty())
    }

    @Test fun dashboardChip() {
        assertEquals("Open CGPA", Eligibility.chip(null, 8.0))
        assertEquals("Eligible", Eligibility.chip(7.0, 7.0))
        assertEquals("8.5+ CGPA", Eligibility.chip(8.5, 7.0))
    }

    // ------------------------------------------------------------------ formatting / pipeline

    @Test fun ctcFormatting() {
        assertEquals("₹4.5 LPA", Ctc.format(450000.0))
        assertEquals("₹12 LPA", Ctc.format(12.0))
        assertNull(Ctc.format(0.0))
        assertEquals(4.5, Ctc.lpa(450000.0)!!, 0.0001)
    }

    @Test fun jobStatusAndClosingInfo() {
        val today = Dates.today()
        val soon = JobSummary(1, status = "ACTIVE", applicationDeadline = today.plusDays(3).toString())
        assertEquals("Closing Soon", Jobs.statusLabel(soon))
        assertEquals("Closes in 3 days", Jobs.closingInfo(soon))
        assertEquals("Closes today", Jobs.closingInfo(soon.copy(applicationDeadline = today.toString())))
        assertEquals("Closes tomorrow", Jobs.closingInfo(soon.copy(applicationDeadline = today.plusDays(1).toString())))
        assertEquals("Open", Jobs.statusLabel(soon.copy(applicationDeadline = today.plusDays(30).toString())))
        assertEquals("Expired", Jobs.statusLabel(soon.copy(expired = true)))
        assertEquals("Draft: not open yet", Jobs.closingInfo(soon.copy(status = "DRAFT")))
        assertEquals("12d left", Jobs.daysLeftBadge(today.plusDays(12).toString()))
        assertEquals("Due today", Jobs.daysLeftBadge(today.toString()))
    }

    @Test fun applicationSummaryAndGroups() {
        val list = listOf("APPLIED", "INTERVIEW", "SELECTED", "REJECTED", "WITHDRAWN", "SHORTLISTED").mapIndexed { i, s -> JobApplication(i.toLong(), status = s) }
        val s = Applications.summarize(list)
        assertEquals(6, s.total); assertEquals(3, s.inProgress); assertEquals(1, s.offers); assertEquals(2, s.closed); assertEquals(1, s.interviews)
        assertEquals("Not Selected", Applications.label("REJECTED", dashboard = true))
        assertEquals("Rejected", Applications.label("REJECTED"))
        assertFalse("SELECTED" in Applications.WITHDRAWABLE)
    }

    @Test fun relativeTime() {
        val now = java.time.LocalDateTime.of(2026, 1, 10, 12, 0)
        assertEquals("Just now", Dates.relative("2026-01-10T11:59:40", now))
        assertEquals("5 minutes ago", Dates.relative("2026-01-10T11:55:00", now))
        assertEquals("1 hour ago", Dates.relative("2026-01-10T11:00:00", now))
        assertEquals("2 days ago", Dates.relative("2026-01-08T11:00:00.123456", now))
        assertEquals("Dec 25, 2025", Dates.relative("2025-12-25T09:00:00", now))
    }

    // ------------------------------------------------------------------ passwords

    @Test fun passwordRules() {
        assertTrue(Passwords.validateNew("Secret123", "Secret123", "21CS001").isEmpty())
        assertEquals("The password does not meet all the rules below", Passwords.validateNew("secret", "secret", null)["password"])
        assertEquals("The password does not meet all the rules below", Passwords.validateNew("Ab12345678", "Ab12345678", "ab12345678")["password"])
        assertEquals("Passwords do not match", Passwords.validateNew("Secret123", "Secret124", null)["confirm"])
        assertEquals(4, Passwords.rules("x", null).size)
        assertEquals(5, Passwords.rules("x", "REG").size)
    }

    // ------------------------------------------------------------------ profile draft

    private val official = json("""
        {"personal":{"fullName":"Asha","phone":"9876543210","about":null},
         "academic":{"cgpa":8.5,"semester":6,"totalBacklogs":0,"activeBacklogs":0},
         "skills":[{"id":1,"skillName":"Java","proficiency":"ADVANCED"}],
         "education":[{"id":4,"institutionName":"GCE","degree":"B.E","startYear":2022}],
         "projects":[],"resume":{"resumeUrl":"/api/files/download/verification/abcdefghijkl_v1_cv.pdf","fileName":"cv.pdf"}}
    """)

    @Test fun noChangesWhenOnlyBlanksDiffer() {
        val draft = json("""
            {"personal":{"fullName":" Asha ","phone":"9876543210","about":""},
             "academic":{"cgpa":"8.50","semester":6,"totalBacklogs":0,"activeBacklogs":0},
             "skills":[{"id":1,"skillName":"Java","proficiency":"ADVANCED","_key":"x"}],
             "education":[{"id":4,"institutionName":"GCE","degree":"B.E","startYear":2022,"isCurrent":false}],
             "resume":{"resumeUrl":"/api/files/download/verification/abcdefghijkl_v1_cv.pdf","fileName":"renamed.pdf"}}
        """)
        assertEquals(emptyList<String>(), ProfileDraft.changedSections(draft, official))
    }

    @Test fun detectsChangedSections() {
        val draft = json("""{"personal":{"fullName":"Asha R"},"academic":{"cgpa":8.5,"semester":7},"skills":[],"education":[{"id":4,"institutionName":"GCE","degree":"B.E","startYear":2022}]}""")
        assertEquals(listOf("PERSONAL", "ACADEMIC", "SKILLS", "RESUME"), ProfileDraft.changedSections(draft, official))
    }

    @Test fun forServerStripsUiKeysButKeepsEverythingElse() {
        val draft = json("""{"projects":[{"title":"A","_mediaUrlName":"x.png","techStack":["Go"]}],"documents":[{"id":9,"documentName":"Marks","documentType":"MARKSHEET","fileUrl":"/api/files/download/verification/x"}]}""")
        val out = ProfileDraft.forServer(draft).toString()
        assertFalse(out.contains("_mediaUrlName"))
        assertTrue(out.contains("\"documentName\":\"Marks\""))
    }

    @Test fun validationMatchesWebMessages() {
        val bad = json("""
            {"personal":{"fullName":"","phone":"12","githubUrl":"github.com/x"},
             "academic":{"cgpa":"10.5","totalBacklogs":1,"activeBacklogs":2,"semester":9},
             "skills":[{"skillName":"Java"},{"skillName":"java"}],
             "experience":[{"jobRole":"Intern","company":"X","startDate":"2025-05-10","endDate":"2025-04-01"}],
             "projects":[{"title":"P","techStack":["a","b","c","d","e","f","g","h","i","j","k","l","m","n","o","p","q","r","s","t","u"]}],
             "certifications":[{"name":"AWS","issueDate":"2025-02-01","expiryDate":"2024-01-01"}]}
        """)
        val e = ProfileDraft.validate(bad)
        assertTrue(e.getValue("PERSONAL").contains("Full name is required."))
        assertTrue(e.getValue("PERSONAL").contains("Enter a valid phone number."))
        assertTrue(e.getValue("PERSONAL").contains("GitHub URL must start with http:// or https://."))
        assertTrue(e.getValue("ACADEMIC").contains("CGPA must be between 0 and 10."))
        assertTrue(e.getValue("ACADEMIC").contains("Active backlogs cannot exceed total backlogs."))
        assertTrue(e.getValue("ACADEMIC").contains("Semester must be between 1 and 8."))
        assertTrue(e.getValue("SKILLS").single().startsWith("Skill names must be unique"))
        assertEquals("Intern: End date cannot be earlier than the start date.", e.getValue("EXPERIENCE").single())
        assertEquals("P: Use at most 20 technologies.", e.getValue("PROJECTS").single())
        assertEquals("AWS: Expiry date cannot be before the issue date.", e.getValue("CERTIFICATIONS").single())
        assertTrue(ProfileDraft.validate(official).isEmpty())
    }

    @Test fun diffListsAddedRemovedUpdated() {
        val before = json("""{"skills":[{"id":1,"skillName":"Java","proficiency":"BEGINNER"},{"id":2,"skillName":"Go"}]}""")
        val after = json("""{"skills":[{"id":1,"skillName":"Java","proficiency":"ADVANCED"},{"skillName":"Kotlin"}]}""")
        val d = ProfileDraft.diffSection("SKILLS", before, after).list!!
        assertEquals(listOf("Kotlin"), d.added)
        assertEquals(listOf("Go"), d.removed)
        assertEquals("Java", d.updated.single().first)
        assertEquals("Advanced", ProfileDraft.formatValue(d.updated.single().second.single().after))
    }

    @Test fun bannerState() {
        assertEquals("PENDING", ProfileDraft.bannerState("PENDING", null, true, listOf("SKILLS")))
        assertEquals("REJECTED", ProfileDraft.bannerState("REJECTED", "REJECTED", false, listOf("SKILLS")))
        assertEquals("CHANGES", ProfileDraft.bannerState("REJECTED", "REJECTED", true, emptyList()))
        assertEquals("VERIFIED", ProfileDraft.bannerState("NONE", "VERIFIED", false, emptyList()))
        assertEquals("NOT_SUBMITTED", ProfileDraft.bannerState("NONE", "NOT_SUBMITTED", false, emptyList()))
        assertFalse(ProfileDraft.isEditable(true, "PENDING", "ACTIVE"))
        assertFalse(ProfileDraft.isEditable(true, "DRAFT", "ARCHIVED"))
        assertTrue(ProfileDraft.isEditable(null, "NONE", null))
    }

    @Test fun fileDisplayNames() {
        assertEquals("my resume.pdf", Files.displayName("/api/files/download/verification/Ab3dEf6hIj9k_v12_my%20resume.pdf"))
        assertEquals("logo.png", Files.displayName("https://res.cloudinary.com/x/logo.png?v=1"))
        assertEquals("cv.pdf", Files.fileNameFrom("attachment; filename=\"cv.pdf\""))
        assertEquals("résumé.pdf", Files.fileNameFrom("attachment; filename*=UTF-8''r%C3%A9sum%C3%A9.pdf"))
    }

    // ------------------------------------------------------------------ session token checks

    private fun jwt(claims: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        return enc.encodeToString("{\"alg\":\"HS256\"}".toByteArray()) + "." + enc.encodeToString(claims.toByteArray()) + ".sig"
    }

    @Test fun sessionValidity() {
        val future = System.currentTimeMillis() / 1000 + 3600
        val user = SessionUser(userId = 7, role = "STUDENT")
        assertTrue(SessionStore.isValid(SessionStore.Session(jwt("""{"sub":"a@b.c","uid":7,"role":"STUDENT","exp":$future}"""), user)))
        assertFalse("expired", SessionStore.isValid(SessionStore.Session(jwt("""{"uid":7,"role":"STUDENT","exp":1000}"""), user)))
        assertFalse("other user", SessionStore.isValid(SessionStore.Session(jwt("""{"uid":8,"role":"STUDENT","exp":$future}"""), user)))
        assertFalse("other role", SessionStore.isValid(SessionStore.Session(jwt("""{"uid":7,"role":"ADMIN","exp":$future}"""), user)))
        assertFalse("garbage", SessionStore.isValid(SessionStore.Session("not-a-jwt", user)))
    }
}
