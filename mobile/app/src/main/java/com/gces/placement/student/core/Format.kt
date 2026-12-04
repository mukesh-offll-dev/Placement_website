package com.gces.placement.student.core

import com.gces.placement.student.data.JobApplication
import com.gces.placement.student.data.JobSummary
import com.gces.placement.student.data.StudentProfile
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Server dates have no zone; they are India time. */
val SERVER_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

object Dates {
    private val dateFmt = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.US)
    private val shortFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
    private val dateTimeFmt = DateTimeFormatter.ofPattern("MMM dd, yyyy, h:mm a", Locale.US)

    fun localDate(s: String?): LocalDate? = s?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.substring(0, 10)) }.getOrNull() }

    fun dateTime(s: String?): LocalDateTime? = s?.let {
        runCatching { LocalDateTime.parse(it.removeSuffix("Z").substringBefore('+')) }.getOrNull()
            ?: localDate(it)?.atStartOfDay()
    }

    fun today(): LocalDate = LocalDate.now(SERVER_ZONE)

    /** "Mar 05, 2026"; null when missing. */
    fun format(s: String?): String? = localDate(s)?.format(dateFmt)
    fun formatShort(s: String?): String? = localDate(s)?.format(shortFmt)
    fun formatDateTime(s: String?): String? = dateTime(s)?.format(dateTimeFmt)

    /** "Just now", "5 minutes ago", "3 hours ago", "2 days ago", then the date. */
    fun relative(s: String?, now: LocalDateTime = LocalDateTime.now(SERVER_ZONE)): String {
        val t = dateTime(s) ?: return ""
        val d = Duration.between(t, now)
        val minutes = d.toMinutes()
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "$minutes minute${if (minutes == 1L) "" else "s"} ago"
            d.toHours() < 24 -> d.toHours().let { "$it hour${if (it == 1L) "" else "s"} ago" }
            d.toDays() < 7 -> d.toDays().let { "$it day${if (it == 1L) "" else "s"} ago" }
            else -> t.format(dateFmt)
        }
    }

    /** Days from today to the deadline (negative when past). */
    fun daysUntil(s: String?): Long? = localDate(s)?.let { ChronoUnit.DAYS.between(today(), it) }
}

object Ctc {
    /** null/<=0 → null; values >= 1000 are rupees (→ LPA). "₹4.5 LPA". */
    fun format(v: Double?): String? {
        if (v == null || v <= 0) return null
        val lpa = if (v >= 1000) v / 100000 else v
        return "₹${trim(lpa)} LPA"
    }

    fun lpa(v: Double?): Double? = v?.takeIf { it > 0 }?.let { if (it >= 1000) it / 100000 else it }

    fun trim(v: Double): String = BigDecimal(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}

fun trimNumber(v: Double?): String = v?.let { Ctc.trim(it) } ?: ""

object Jobs {
    val OPEN = setOf("ACTIVE", "CLOSING_SOON")

    fun typeLabel(t: String?) = when (t) {
        "FULL_TIME" -> "Full Time"; "INTERNSHIP" -> "Internship"; "PART_TIME" -> "Part Time"; "CONTRACT" -> "Contract"
        else -> t?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "—"
    }

    fun companyName(j: JobSummary) = j.company?.name ?: j.company?.shortName ?: "Company"

    fun ctc(j: JobSummary) = j.ctcText?.takeIf { it.isNotBlank() } ?: j.ctcValue?.takeIf { it > 0 }?.let { Ctc.format(it) } ?: "Not Disclosed"

    fun ctcShort(j: JobSummary): String = j.ctcText?.takeIf { it.isNotBlank() }
        ?: Ctc.format(j.ctcValue)?.removePrefix("₹") ?: "CTC TBD"

    fun statusLabel(j: JobSummary): String {
        if (j.expired == true) return "Expired"
        val days = Dates.daysUntil(j.applicationDeadline)
        if (j.status in OPEN && days != null && days in 0..5) return "Closing Soon"
        return when (j.status) {
            "DRAFT" -> "Draft"; "ACTIVE" -> "Open"; "CLOSING_SOON" -> "Closing Soon"; "CLOSED" -> "Closed"
            else -> j.status ?: "Open"
        }
    }

    fun closingInfo(j: JobSummary): String {
        if (j.status == "DRAFT") return "Draft: not open yet"
        if (j.expired == true || j.status == "CLOSED") return "Closed"
        val days = Dates.daysUntil(j.applicationDeadline) ?: return "No closing date"
        return when {
            days < 0 -> "Closed"
            days == 0L -> "Closes today"
            days == 1L -> "Closes tomorrow"
            else -> "Closes in $days days"
        }
    }

    /** Dashboard badge: "Closed", "Due today", "12d left". */
    fun daysLeftBadge(deadline: String?): String? {
        val d = Dates.daysUntil(deadline) ?: return null
        return when {
            d < 0 -> "Closed"; d == 0L -> "Due today"; else -> "${d}d left"
        }
    }

    fun monogram(name: String?): String =
        (name ?: "").filter { it.isLetterOrDigit() }.take(2).uppercase().ifEmpty { "CO" }

    fun isOpen(status: String?, expired: Boolean?) = expired != true && status in OPEN
}

/** Mirrors frontend/src/utils/jobEligibility.js and the server's JobEligibility. */
object Eligibility {
    fun reasons(
        minCgpa: Double?, backlogsAllowed: Boolean?, graduationYear: Int?,
        eligibleDepartments: List<String>, eligibleDegrees: List<String>, profile: StudentProfile?,
    ): List<String> {
        if (profile == null) return emptyList()
        val out = mutableListOf<String>()
        if (minCgpa != null) {
            val cgpa = profile.cgpa
            if (cgpa == null || cgpa < minCgpa) {
                out += "This job requires a minimum CGPA of ${trimNumber(minCgpa)}" +
                    if (cgpa == null) " and your profile has no CGPA on file" else ""
            }
        }
        if (backlogsAllowed == false && (profile.activeBacklogs ?: 0) > 0) out += "This job does not allow active backlogs"
        if (graduationYear != null) {
            val batch = profile.batch?.trim().orEmpty()
            if (!batch.endsWith(graduationYear.toString())) out += "This job is only open to the $graduationYear graduating batch"
        }
        if (eligibleDepartments.isNotEmpty()) {
            val code = profile.departmentCode?.trim().orEmpty()
            if (eligibleDepartments.none { it.trim().equals(code, ignoreCase = true) }) out += "This job is not open to your department"
        }
        if (eligibleDegrees.isNotEmpty()) {
            val norm = { s: String -> s.replace(Regex("[.\\s]"), "").uppercase() }
            val degree = profile.degree?.trim().orEmpty()
            val whole = norm(degree)
            val first = norm(degree.split(Regex("[\\s\\-/(,]+")).firstOrNull().orEmpty())
            val allowed = eligibleDegrees.map(norm).filter { it.isNotEmpty() }
            if (whole.isEmpty() || (whole !in allowed && first !in allowed)) out += "This job is not open to your degree"
        }
        return out
    }

    /** Dashboard chip. */
    fun chip(minCgpa: Double?, cgpa: Double?): String = when {
        minCgpa == null -> "Open CGPA"
        cgpa != null && cgpa >= minCgpa -> "Eligible"
        else -> "${trimNumber(minCgpa)}+ CGPA"
    }
}

/** Application statuses, pipeline and grouping (frontend/src/utils/placement.js). */
object Applications {
    val PIPELINE = listOf("APPLIED", "UNDER_REVIEW", "SHORTLISTED", "INTERVIEW", "SELECTED")
    val PIPELINE_LABELS = listOf("Applied", "Review", "Shortlisted", "Interview", "Selected")
    val WITHDRAWABLE = setOf("APPLIED", "UNDER_REVIEW", "SHORTLISTED", "INTERVIEW")

    fun label(status: String?, dashboard: Boolean = false) = when (status) {
        "APPLIED" -> "Applied"; "UNDER_REVIEW" -> "Under Review"; "SHORTLISTED" -> "Shortlisted"
        "INTERVIEW" -> "Interview"; "REJECTED" -> if (dashboard) "Not Selected" else "Rejected"
        "SELECTED" -> "Selected"; "WITHDRAWN" -> "Withdrawn"
        else -> status ?: "Applied"
    }

    fun group(status: String?) = when (status) {
        "SELECTED" -> "OFFERS"; "REJECTED", "WITHDRAWN" -> "CLOSED"; else -> "IN_PROGRESS"
    }

    data class Summary(val total: Int, val inProgress: Int, val offers: Int, val closed: Int, val interviews: Int)

    fun summarize(list: List<JobApplication>) = Summary(
        total = list.size,
        inProgress = list.count { group(it.status) == "IN_PROGRESS" },
        offers = list.count { group(it.status) == "OFFERS" },
        closed = list.count { group(it.status) == "CLOSED" },
        interviews = list.count { it.status == "INTERVIEW" },
    )

    /** Index in the 5-step pipeline (0-based), -1 when closed. */
    fun step(status: String?) = PIPELINE.indexOf(status ?: "APPLIED")
}

fun greeting(hour: Int = LocalDateTime.now().hour) = when {
    hour < 12 -> "Good morning,"; hour < 17 -> "Good afternoon,"; else -> "Good evening,"
}

fun firstName(full: String?) = full?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "Student"

/** "#1D4ED8" → ARGB long, or null when not a valid hex colour. */
fun parseHexColor(hex: String?): Long? {
    val h = hex?.trim()?.removePrefix("#") ?: return null
    if (!Regex("^[0-9A-Fa-f]{6}$|^[0-9A-Fa-f]{3}$").matches(h)) return null
    val full = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h
    return 0xFF000000 or full.toLong(16)
}

fun formatBytes(size: Long?): String {
    if (size == null || size <= 0) return ""
    return when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> "${"%.1f".format(Locale.US, size / 1024.0)} KB"
        else -> "${"%.1f".format(Locale.US, size / (1024.0 * 1024.0))} MB"
    }
}
