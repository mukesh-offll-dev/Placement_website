package com.gces.placement.student.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** One JSON configuration for the whole app: tolerant of fields the server adds later. */
val AppJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
    encodeDefaults = true
}

// ------------------------------------------------------------------ auth

@Serializable
data class AuthResponse(
    val token: String? = null,
    val type: String? = null,
    val userId: Long? = null,
    val email: String? = null,
    val fullName: String? = null,
    val name: String? = null,
    val role: String? = null,
    val message: String? = null,
    val setupRequired: Boolean = false,
    val passwordChangeRequired: Boolean = false,
)

/** What the app keeps about the signed-in student (same shape as the web's placement_user). */
@Serializable
data class SessionUser(
    val userId: Long,
    val email: String? = null,
    val role: String,
    val fullName: String? = null,
    val setupRequired: Boolean = false,
    val passwordChangeRequired: Boolean = false,
)

@Serializable
data class UserResponse(
    val id: Long? = null,
    val email: String? = null,
    val role: String? = null,
    val accountStatus: String? = null,
    val isActive: Boolean? = null,
    val isEmailVerified: Boolean? = null,
    val lastLoginAt: String? = null,
    val createdAt: String? = null,
    val setupRequired: Boolean? = null,
)

// ------------------------------------------------------------------ pages

/** Spring's raw Page (jobs, applications) and PagedResponse (notifications) share these fields. */
@Serializable
data class PageData<T>(
    val content: List<T> = emptyList(),
    val totalPages: Int = 0,
    val totalElements: Long = 0,
    val number: Int? = null,
    val page: Int? = null,
    val size: Int? = null,
    val last: Boolean? = null,
)

// ------------------------------------------------------------------ profile

@Serializable
data class Company(
    val id: Long? = null,
    val name: String? = null,
    val shortName: String? = null,
    val logoUrl: String? = null,
    val logoColor: String? = null,
    val about: String? = null,
    val website: String? = null,
    val industry: String? = null,
)

@Serializable
data class StudentProfile(
    val id: Long? = null,
    val user: UserResponse? = null,
    val rollNo: String? = null,
    val fullName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val address: String? = null,
    val about: String? = null,
    val avatarUrl: String? = null,
    val resumeUrl: String? = null,
    val college: String? = null,
    val degree: String? = null,
    val department: String? = null,
    val departmentCode: String? = null,
    val batch: String? = null,
    val semester: Int? = null,
    val cgpa: Double? = null,
    val totalBacklogs: Int? = null,
    val activeBacklogs: Int? = null,
    val placementStatus: String? = null,
    val isOpenToOpportunities: Boolean? = null,
    val placedCompany: Company? = null,
    val placedCtc: Double? = null,
    val placedOn: String? = null,
    val profileCompletionPercent: Int? = null,
    val githubUrl: String? = null,
    val linkedinUrl: String? = null,
    val portfolioUrl: String? = null,
    val lifecycleStatus: String? = null,
    val profileVerificationStatus: String? = null,
    val profileVerifiedAt: String? = null,
)

@Serializable
data class DashboardSummary(
    val studentEmail: String? = null,
    val studentName: String? = null,
    val appliedJobsCount: Long? = null,
    val activeJobsCount: Long? = null,
    val placementStatus: String? = null,
    val portal: String? = null,
)

// ------------------------------------------------------------------ jobs

@Serializable
data class SelectionRound(
    val id: Long? = null,
    val roundNumber: Int? = null,
    val roundName: String? = null,
    val roundMode: String? = null,
    val scheduledOn: String? = null,
)

@Serializable
data class JobSummary(
    val id: Long,
    val company: Company? = null,
    val jobRole: String? = null,
    val jobType: String? = null,
    val location: String? = null,
    val ctcText: String? = null,
    val ctcValue: Double? = null,
    val vacancies: Int? = null,
    val minCgpa: Double? = null,
    val maxCgpa: Double? = null,
    val backlogsAllowed: Boolean? = null,
    val applicationDeadline: String? = null,
    val postedDate: String? = null,
    val status: String? = null,
    val isActive: Boolean? = null,
    val expired: Boolean? = null,
    val daysRemaining: Long? = null,
)

@Serializable
data class Job(
    val id: Long,
    val company: Company? = null,
    val jobRole: String? = null,
    val jobDescription: String? = null,
    val jobType: String? = null,
    val location: String? = null,
    val ctcText: String? = null,
    val ctcValue: Double? = null,
    val vacancies: Int? = null,
    val bond: String? = null,
    val minCgpa: Double? = null,
    val maxCgpa: Double? = null,
    val backlogsAllowed: Boolean? = null,
    val graduationYear: Int? = null,
    val applicationDeadline: String? = null,
    val status: String? = null,
    val expired: Boolean? = null,
    val isActive: Boolean? = null,
    val daysRemaining: Long? = null,
    val postedDate: String? = null,
    val createdAt: String? = null,
    val contactEmail: String? = null,
    val skills: List<String> = emptyList(),
    val requirements: List<String> = emptyList(),
    val responsibilities: List<String> = emptyList(),
    val perks: List<String> = emptyList(),
    val eligibleDepartments: List<String> = emptyList(),
    val eligibleDegrees: List<String> = emptyList(),
    val selectionRounds: List<SelectionRound> = emptyList(),
) {
    fun toSummary() = JobSummary(
        id = id, company = company, jobRole = jobRole, jobType = jobType, location = location, ctcText = ctcText,
        ctcValue = ctcValue, vacancies = vacancies, minCgpa = minCgpa, maxCgpa = maxCgpa,
        backlogsAllowed = backlogsAllowed, applicationDeadline = applicationDeadline, postedDate = postedDate,
        status = status, isActive = isActive, expired = expired, daysRemaining = daysRemaining,
    )
}

// ------------------------------------------------------------------ applications

@Serializable
data class TimelineItem(
    val id: Long? = null,
    val stageLabel: String? = null,
    val stageDate: String? = null,
    val status: String? = null,
    val displayOrder: Int? = null,
    val remarks: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class JobApplication(
    val id: Long,
    val job: JobSummary? = null,
    val appliedOn: String? = null,
    val coverLetter: String? = null,
    val resumeUrl: String? = null,
    val consentGiven: Boolean? = null,
    val status: String? = null,
    val currentStage: String? = null,
    val currentRound: SelectionRound? = null,
    val remarks: String? = null,
    val timeline: List<TimelineItem> = emptyList(),
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class ApplyRequest(
    val jobId: Long,
    val coverLetter: String? = null,
    val resumeUrl: String? = null,
    val consentGiven: Boolean = true,
)

@Serializable
data class ResumeInfo(
    val documentId: Long? = null,
    val studentId: Long? = null,
    val fileName: String? = null,
    val resumeUrl: String? = null,
    val downloadUrl: String? = null,
    val fileSize: Long? = null,
    val status: String? = null,
    val uploadedAt: String? = null,
)

// ------------------------------------------------------------------ notifications

@Serializable
data class AppNotification(
    val id: Long,
    val title: String? = null,
    val message: String? = null,
    val notificationType: String? = null,
    val priority: String? = null,
    val relatedJobId: Long? = null,
    val relatedJobRole: String? = null,
    val publishedAt: String? = null,
    val isRead: Boolean = false,
    val readAt: String? = null,
    val createdAt: String? = null,
    val actionUrl: String? = null,
)

// ------------------------------------------------------------------ profile draft / verification

/** The draft's data is kept as raw JSON so every field (including EDUCATION and DOCUMENTS) round-trips untouched. */
@Serializable
data class DraftResponse(
    val versionId: Long? = null,
    val versionNumber: Int? = null,
    val status: String = "NONE",
    val data: JsonObject? = null,
    val official: JsonObject? = null,
    val changedSections: List<String> = emptyList(),
    val reviewComment: String? = null,
    val sectionComments: Map<String, String> = emptyMap(),
    val submittedAt: String? = null,
    val updatedAt: String? = null,
    val canEdit: Boolean? = null,
    val canSubmit: Boolean? = null,
    val lifecycleStatus: String? = null,
    val profileVerificationStatus: String? = null,
)

@Serializable
data class VersionSummary(
    val id: Long,
    val versionNumber: Int? = null,
    val status: String? = null,
    val departmentCode: String? = null,
    val changedSections: List<String> = emptyList(),
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
    val reviewerName: String? = null,
    val reviewComment: String? = null,
)

@Serializable
data class EvidenceFile(
    val section: String? = null,
    val fileUrl: String? = null,
    val fileName: String? = null,
    val contentType: String? = null,
    val size: Long? = null,
    val note: String? = null,
)

@Serializable
data class VersionEvent(
    val action: String? = null,
    val actorName: String? = null,
    val actorRole: String? = null,
    val comment: String? = null,
    val at: String? = null,
)

@Serializable
data class VersionDetail(
    val id: Long,
    val versionNumber: Int? = null,
    val status: String? = null,
    val departmentCode: String? = null,
    val changedSections: List<String> = emptyList(),
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
    val reviewerName: String? = null,
    val reviewComment: String? = null,
    val studentNote: String? = null,
    val proposed: JsonObject? = null,
    val base: JsonObject? = null,
    val current: JsonObject? = null,
    val sectionComments: Map<String, String> = emptyMap(),
    val evidence: List<EvidenceFile> = emptyList(),
    val events: List<VersionEvent> = emptyList(),
)

@Serializable
data class UploadedFile(
    val fileUrl: String,
    val fileName: String? = null,
    val contentType: String? = null,
    val size: Long? = null,
)
