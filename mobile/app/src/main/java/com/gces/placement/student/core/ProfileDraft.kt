package com.gces.placement.student.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.net.URI
import java.time.LocalDate

/**
 * The student's profile draft (ProfileData), kept as JSON so every field — including EDUCATION and
 * DOCUMENTS, which have no editor — survives a save untouched. Port of frontend/src/utils/profileDraft.js.
 */
object ProfileDraft {

    val SECTION_KEYS = listOf("PERSONAL", "ACADEMIC", "SKILLS", "EDUCATION", "EXPERIENCE", "PROJECTS",
        "CERTIFICATIONS", "ACHIEVEMENTS", "RESUME", "DOCUMENTS")

    val SECTION_FIELDS = mapOf(
        "PERSONAL" to "personal", "ACADEMIC" to "academic", "SKILLS" to "skills", "EDUCATION" to "education",
        "EXPERIENCE" to "experience", "PROJECTS" to "projects", "CERTIFICATIONS" to "certifications",
        "ACHIEVEMENTS" to "achievements", "RESUME" to "resume", "DOCUMENTS" to "documents",
    )

    private val SECTION_LABELS = mapOf(
        "PERSONAL" to "Personal details", "ACADEMIC" to "Academic record", "SKILLS" to "Skills",
        "EDUCATION" to "Education", "EXPERIENCE" to "Internships & experience", "PROJECTS" to "Projects",
        "CERTIFICATIONS" to "Certifications", "ACHIEVEMENTS" to "Achievements", "RESUME" to "Resume",
        "DOCUMENTS" to "Supporting documents", "EVIDENCE" to "Evidence",
    )

    fun sectionLabel(key: String?): String {
        val k = key.orEmpty().uppercase()
        return SECTION_LABELS[k] ?: k.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    const val MAX_ITEMS = 50
    val PROFICIENCIES = listOf("BEGINNER", "INTERMEDIATE", "ADVANCED")
    val EXPERIENCE_TYPES = listOf("INTERNSHIP", "FULL_TIME", "PART_TIME", "FREELANCE")
    val DOCUMENT_TYPES = listOf("MARKSHEET", "CERTIFICATE", "ID_PROOF", "OTHER")

    // ------------------------------------------------------------------ JSON access

    fun JsonObject?.obj(key: String): JsonObject = (this?.get(key) as? JsonObject) ?: JsonObject(emptyMap())
    fun JsonObject?.list(key: String): List<JsonObject> = ((this?.get(key) as? JsonArray) ?: JsonArray(emptyList()))
        .mapNotNull { it as? JsonObject }
    fun JsonObject?.str(key: String): String = (this?.get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()
    fun JsonObject?.bool(key: String): Boolean = (this?.get(key) as? JsonPrimitive)?.booleanOrNull ?: false
    fun JsonObject?.strings(key: String): List<String> = ((this?.get(key) as? JsonArray) ?: JsonArray(emptyList()))
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    fun JsonObject.with(key: String, value: JsonElement?): JsonObject =
        JsonObject(toMutableMap().apply { put(key, value ?: JsonNull) })

    fun JsonObject.withString(key: String, value: String?): JsonObject =
        with(key, value?.trim()?.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) } ?: JsonNull)

    fun JsonObject.withList(key: String, items: List<JsonObject>): JsonObject = with(key, JsonArray(items))

    fun obj(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to toJson(v) })

    fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is JsonElement -> v
        is String -> if (v.isBlank()) JsonNull else JsonPrimitive(v.trim())
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is List<*> -> JsonArray(v.map { toJson(it) })
        else -> JsonPrimitive(v.toString())
    }

    /** The section's data (object for PERSONAL/ACADEMIC/RESUME, list otherwise). */
    fun section(data: JsonObject?, key: String): JsonElement {
        val field = SECTION_FIELDS[key] ?: return JsonNull
        return data?.get(field) ?: if (key in setOf("PERSONAL", "ACADEMIC", "RESUME")) JsonObject(emptyMap()) else JsonArray(emptyList())
    }

    // ------------------------------------------------------------------ comparison

    /** Blank → null, trimmed strings, numeric strings → numbers, false → null, "_" keys dropped, sorted keys. */
    fun canonical(v: JsonElement?): JsonElement {
        return when (v) {
            null, JsonNull -> JsonNull
            is JsonPrimitive -> {
                if (v.isString) {
                    val s = v.content.trim()
                    when {
                        s.isEmpty() -> JsonNull
                        Regex("^-?\\d+(\\.\\d+)?$").matches(s) -> JsonPrimitive(s.toDouble())
                        else -> JsonPrimitive(s)
                    }
                } else {
                    v.booleanOrNull?.let { if (it) JsonPrimitive(true) else JsonNull }
                        ?: v.doubleOrNull?.let { JsonPrimitive(it) } ?: v
                }
            }
            is JsonArray -> JsonArray(v.map { canonical(it) })
            is JsonObject -> {
                val out = sortedMapOf<String, JsonElement>()
                v.keys.filter { !it.startsWith("_") }.forEach { k ->
                    val c = canonical(v[k])
                    if (c != JsonNull && !(c is JsonArray && c.isEmpty())) out[k] = c
                }
                JsonObject(out)
            }
        }
    }

    fun same(a: JsonElement?, b: JsonElement?) = canonical(a).toString() == canonical(b).toString()

    private fun sectionValue(data: JsonObject?, key: String): JsonElement {
        if (key == "RESUME") {
            val r = data.obj("resume")
            return JsonObject(mapOf("resumeUrl" to (r["resumeUrl"] ?: JsonNull)))
        }
        return section(data, key)
    }

    fun sectionDiffers(key: String, a: JsonObject?, b: JsonObject?) = !same(sectionValue(a, key), sectionValue(b, key))

    fun changedSections(data: JsonObject?, official: JsonObject?) = SECTION_KEYS.filter { sectionDiffers(it, data, official) }

    fun equal(a: JsonObject?, b: JsonObject?) = same(a ?: JsonObject(emptyMap()), b ?: JsonObject(emptyMap()))

    /** Strips client-only keys (starting with "_") recursively before sending. */
    fun forServer(data: JsonObject): JsonObject = strip(data) as JsonObject

    private fun strip(v: JsonElement): JsonElement = when (v) {
        is JsonObject -> JsonObject(v.filterKeys { !it.startsWith("_") }.mapValues { strip(it.value) })
        is JsonArray -> JsonArray(v.map { strip(it) })
        else -> v
    }

    // ------------------------------------------------------------------ validation

    fun isHttpUrl(value: String?): Boolean {
        val s = value?.trim().orEmpty()
        if (s.isEmpty()) return true
        return runCatching {
            val u = URI(s)
            (u.scheme == "http" || u.scheme == "https") && !u.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun isIsoDate(value: String?): Boolean {
        val s = value?.trim().orEmpty()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(s)) return false
        return runCatching { LocalDate.parse(s).toString() == s }.getOrDefault(false)
    }

    private fun tooLong(v: String, max: Int) = v.trim().length > max
    private val PHONE = Regex("^[+0-9][0-9 ()-]{6,19}$")

    fun validatePersonal(p: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        val name = p.str("fullName")
        if (name.isBlank()) e["fullName"] = "Full name is required."
        else if (tooLong(name, 120)) e["fullName"] = "Full name cannot exceed 120 characters."
        val phone = p.str("phone").trim()
        if (phone.isNotEmpty() && !PHONE.matches(phone)) e["phone"] = "Enter a valid phone number."
        if (tooLong(p.str("address"), 255)) e["address"] = "Address cannot exceed 255 characters."
        if (tooLong(p.str("about"), 2000)) e["about"] = "About cannot exceed 2000 characters."
        listOf("githubUrl" to "GitHub URL", "linkedinUrl" to "LinkedIn URL", "portfolioUrl" to "Portfolio URL").forEach { (f, label) ->
            if (!isHttpUrl(p.str(f))) e[f] = "$label must start with http:// or https://."
            else if (tooLong(p.str(f), 255)) e[f] = "$label cannot exceed 255 characters."
        }
        return e
    }

    fun validateAcademic(a: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        val cgpaRaw = a.str("cgpa").trim()
        if (cgpaRaw.isNotEmpty()) {
            val cgpa = cgpaRaw.toDoubleOrNull()
            if (cgpa == null || cgpa < 0 || cgpa > 10) e["cgpa"] = "CGPA must be between 0 and 10."
            else if (!Regex("^\\d{1,2}(\\.\\d{1,2})?$").matches(cgpaRaw))
                e["cgpa"] = "CGPA can have at most two decimal places."
        }
        fun intField(f: String, label: String): Int? {
            val raw = a.str(f).trim()
            if (raw.isEmpty()) return null
            val n = raw.toDoubleOrNull()
            if (n == null || n % 1.0 != 0.0 || n < 0) { e[f] = "$label must be a whole number of 0 or more."; return null }
            if (n > 99) { e[f] = "$label cannot exceed 99."; return null }
            return n.toInt()
        }
        val total = intField("totalBacklogs", "Total backlogs")
        val active = intField("activeBacklogs", "Active backlogs")
        if (total != null && active != null && active > total) e["activeBacklogs"] = "Active backlogs cannot exceed total backlogs."
        val sem = a.str("semester").trim()
        if (sem.isNotEmpty()) {
            val n = sem.toDoubleOrNull()
            if (n == null || n % 1.0 != 0.0 || n < 1 || n > 8) e["semester"] = "Semester must be between 1 and 8."
        }
        return e
    }

    fun validateSkill(s: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        val n = s.str("skillName")
        if (n.isBlank()) e["skillName"] = "Skill name is required."
        else if (tooLong(n, 60)) e["skillName"] = "Skill name cannot exceed 60 characters."
        val p = s.str("proficiency")
        if (p.isNotEmpty() && p !in PROFICIENCIES) e["proficiency"] = "Choose a proficiency level."
        return e
    }

    fun validateEducation(ed: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        if (ed.str("institutionName").isBlank()) e["institutionName"] = "Institution name is required."
        else if (tooLong(ed.str("institutionName"), 150)) e["institutionName"] = "Institution name cannot exceed 150 characters."
        if (ed.str("degree").isBlank()) e["degree"] = "Degree is required."
        else if (tooLong(ed.str("degree"), 120)) e["degree"] = "Degree cannot exceed 120 characters."
        if (tooLong(ed.str("boardOrUniversity"), 150)) e["boardOrUniversity"] = "Board or university cannot exceed 150 characters."
        if (tooLong(ed.str("grade"), 30)) e["grade"] = "Grade cannot exceed 30 characters."
        val start = ed.str("startYear").toDoubleOrNull()
        if (ed.str("startYear").isBlank()) e["startYear"] = "Start year is required."
        else if (start == null || start % 1.0 != 0.0 || start < 1950 || start > 2100) e["startYear"] = "Start year must be between 1950 and 2100."
        if (!ed.bool("isCurrent") && ed.str("endYear").isNotBlank()) {
            val end = ed.str("endYear").toDoubleOrNull()
            if (end == null || end % 1.0 != 0.0 || end < 1950 || end > 2100) e["endYear"] = "End year must be between 1950 and 2100."
            else if (!e.containsKey("startYear") && start != null && end < start) e["endYear"] = "End year cannot be earlier than the start year."
        }
        return e
    }

    fun validateExperience(x: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        if (x.str("jobRole").isBlank()) e["jobRole"] = "Role is required."
        else if (tooLong(x.str("jobRole"), 120)) e["jobRole"] = "Role cannot exceed 120 characters."
        if (x.str("company").isBlank()) e["company"] = "Company is required."
        else if (tooLong(x.str("company"), 150)) e["company"] = "Company cannot exceed 150 characters."
        val type = x.str("experienceType")
        if (type.isNotEmpty() && type !in EXPERIENCE_TYPES) e["experienceType"] = "Choose a valid type."
        if (tooLong(x.str("location"), 120)) e["location"] = "Location cannot exceed 120 characters."
        if (x.str("startDate").isBlank()) e["startDate"] = "Start date is required."
        else if (!isIsoDate(x.str("startDate"))) e["startDate"] = "Enter a valid start date."
        if (!x.bool("isCurrent") && x.str("endDate").isNotBlank()) {
            if (!isIsoDate(x.str("endDate"))) e["endDate"] = "Enter a valid end date."
            else if (!e.containsKey("startDate") && x.str("endDate") < x.str("startDate")) e["endDate"] = "End date cannot be earlier than the start date."
        }
        if (tooLong(x.str("description"), 2000)) e["description"] = "Description cannot exceed 2000 characters."
        return e
    }

    /** Tech stack limit is the server's 20 (the web form allowed 30, which the server then refused). */
    const val MAX_TECH = 20

    fun validateProject(p: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        if (p.str("title").isBlank()) e["title"] = "Project title is required."
        else if (tooLong(p.str("title"), 150)) e["title"] = "Project title cannot exceed 150 characters."
        if (tooLong(p.str("description"), 2000)) e["description"] = "Description cannot exceed 2000 characters."
        if (!isHttpUrl(p.str("liveUrl"))) e["liveUrl"] = "Live URL must start with http:// or https://."
        else if (tooLong(p.str("liveUrl"), 1000)) e["liveUrl"] = "Live URL is too long."
        if (!isHttpUrl(p.str("repoUrl"))) e["repoUrl"] = "Repository URL must start with http:// or https://."
        else if (tooLong(p.str("repoUrl"), 1000)) e["repoUrl"] = "Repository URL is too long."
        val tech = p.strings("techStack")
        if (tech.size > MAX_TECH) e["techStack"] = "Use at most $MAX_TECH technologies."
        else if (tech.any { tooLong(it, 60) }) e["techStack"] = "Each technology can be at most 60 characters."
        return e
    }

    fun validateCertification(c: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        if (c.str("name").isBlank()) e["name"] = "Certification name is required."
        else if (tooLong(c.str("name"), 150)) e["name"] = "Certification name cannot exceed 150 characters."
        if (tooLong(c.str("issuer"), 150)) e["issuer"] = "Issuer cannot exceed 150 characters."
        if (c.str("issueDate").isNotBlank() && !isIsoDate(c.str("issueDate"))) e["issueDate"] = "Enter a valid issue date."
        if (c.str("expiryDate").isNotBlank()) {
            if (!isIsoDate(c.str("expiryDate"))) e["expiryDate"] = "Enter a valid expiry date."
            else if (c.str("issueDate").isNotBlank() && !e.containsKey("issueDate") && c.str("expiryDate") < c.str("issueDate"))
                e["expiryDate"] = "Expiry date cannot be before the issue date."
        }
        if (tooLong(c.str("credentialId"), 100)) e["credentialId"] = "Credential ID cannot exceed 100 characters."
        if (!isHttpUrl(c.str("credentialUrl"))) e["credentialUrl"] = "Credential URL must start with http:// or https://."
        else if (tooLong(c.str("credentialUrl"), 1000)) e["credentialUrl"] = "Credential URL is too long."
        return e
    }

    fun validateAchievement(a: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        if (a.str("title").isBlank()) e["title"] = "Title is required."
        else if (tooLong(a.str("title"), 150)) e["title"] = "Title cannot exceed 150 characters."
        if (tooLong(a.str("description"), 2000)) e["description"] = "Description cannot exceed 2000 characters."
        if (a.str("achievedOn").isNotBlank() && !isIsoDate(a.str("achievedOn"))) e["achievedOn"] = "Enter a valid date."
        return e
    }

    fun validateDocument(d: JsonObject): Map<String, String> {
        val e = linkedMapOf<String, String>()
        if (d.str("documentName").isBlank()) e["documentName"] = "Document name is required."
        else if (tooLong(d.str("documentName"), 150)) e["documentName"] = "Document name cannot exceed 150 characters."
        if (d.str("documentType") !in DOCUMENT_TYPES) e["documentType"] = "Choose a document type."
        if (d.str("fileUrl").isBlank()) e["fileUrl"] = "Upload the document file."
        return e
    }

    private data class ListRule(
        val validate: (JsonObject) -> Map<String, String>,
        val name: (JsonObject) -> String,
        val dupKey: ((JsonObject) -> String)? = null,
        val dupMsg: String = "",
    )

    private val LIST_RULES = linkedMapOf(
        "SKILLS" to ListRule(::validateSkill, { it.str("skillName").ifEmpty { "Skill" } }, { it.str("skillName").trim().lowercase() }, "Skill names must be unique"),
        "EDUCATION" to ListRule(::validateEducation, { it.str("institutionName").ifEmpty { "Education entry" } }),
        "EXPERIENCE" to ListRule(::validateExperience, { it.str("jobRole").ifEmpty { "Experience entry" } }),
        "PROJECTS" to ListRule(::validateProject, { it.str("title").ifEmpty { "Project" } }, { it.str("title").trim().lowercase() }, "Project titles must be unique"),
        "CERTIFICATIONS" to ListRule(::validateCertification, { it.str("name").ifEmpty { "Certification" } }),
        "ACHIEVEMENTS" to ListRule(::validateAchievement, { it.str("title").ifEmpty { "Achievement" } }),
        "DOCUMENTS" to ListRule(::validateDocument, { it.str("documentName").ifEmpty { "Document" } }),
    )

    /** Messages per section key; empty when the draft is valid. */
    fun validate(data: JsonObject?): Map<String, List<String>> {
        val errors = linkedMapOf<String, MutableList<String>>()
        fun push(k: String, m: String) = errors.getOrPut(k) { mutableListOf() }.add(m)
        validatePersonal(data.obj("personal")).values.forEach { push("PERSONAL", it) }
        validateAcademic(data.obj("academic")).values.forEach { push("ACADEMIC", it) }
        LIST_RULES.forEach { (key, rule) ->
            val list = data.list(SECTION_FIELDS.getValue(key))
            if (list.size > MAX_ITEMS) push(key, "At most $MAX_ITEMS entries are allowed.")
            list.forEach { item -> rule.validate(item).values.firstOrNull()?.let { push(key, "${rule.name(item)}: $it") } }
            rule.dupKey?.let { dk ->
                val seen = mutableSetOf<String>(); val dups = linkedSetOf<String>()
                list.forEach { val k = dk(it); if (k.isNotEmpty()) { if (!seen.add(k)) dups += k } }
                if (dups.isNotEmpty()) push(key, "${rule.dupMsg} (${dups.joinToString(", ")}).")
            }
        }
        if (data.list("evidence").size > MAX_ITEMS) push("DOCUMENTS", "At most $MAX_ITEMS evidence files are allowed.")
        return errors
    }

    fun flatten(errors: Map<String, List<String>>) = errors.flatMap { (k, msgs) -> msgs.map { "${sectionLabel(k)}: $it" } }

    // ------------------------------------------------------------------ status

    fun isEditable(canEdit: Boolean?, status: String?, lifecycle: String?) =
        canEdit != false && status != "PENDING" && (lifecycle == null || lifecycle == "ACTIVE")

    /** PENDING | REJECTED | CHANGES | VERIFIED | NOT_SUBMITTED */
    fun bannerState(status: String?, verification: String?, hasUnsaved: Boolean, changed: List<String>): String = when {
        status == "PENDING" -> "PENDING"
        status == "REJECTED" && !hasUnsaved -> "REJECTED"
        hasUnsaved || changed.isNotEmpty() -> "CHANGES"
        verification == "VERIFIED" -> "VERIFIED"
        else -> "NOT_SUBMITTED"
    }

    // ------------------------------------------------------------------ verification diffs

    private val FIELD_LABELS = mapOf(
        "fullName" to "Full name", "phone" to "Phone", "address" to "Address", "about" to "About", "avatarUrl" to "Photo",
        "githubUrl" to "GitHub", "linkedinUrl" to "LinkedIn", "portfolioUrl" to "Portfolio", "cgpa" to "CGPA",
        "totalBacklogs" to "Total backlogs", "activeBacklogs" to "Active backlogs", "semester" to "Semester",
        "skillName" to "Skill", "proficiency" to "Proficiency", "institutionName" to "Institution", "degree" to "Degree",
        "boardOrUniversity" to "Board / university", "startYear" to "Start year", "endYear" to "End year", "grade" to "Grade",
        "isCurrent" to "Current", "jobRole" to "Role", "company" to "Company", "experienceType" to "Type",
        "location" to "Location", "startDate" to "Start date", "endDate" to "End date", "description" to "Description",
        "title" to "Title", "liveUrl" to "Live URL", "repoUrl" to "Repository URL", "mediaUrl" to "Media",
        "techStack" to "Tech stack", "name" to "Name", "issuer" to "Issuer", "issueDate" to "Issue date",
        "expiryDate" to "Expiry date", "credentialId" to "Credential ID", "credentialUrl" to "Credential URL",
        "fileUrl" to "File", "achievedOn" to "Date", "resumeUrl" to "Resume file", "fileName" to "File name",
        "documentName" to "Document", "documentType" to "Document type", "fileSize" to "File size",
    )

    fun fieldLabel(f: String) = FIELD_LABELS[f] ?: f.replace(Regex("([A-Z])"), " $1").replaceFirstChar { it.uppercase() }

    val FILE_FIELDS = setOf("avatarUrl", "mediaUrl", "fileUrl", "resumeUrl")

    fun itemLabel(key: String, i: JsonObject): String = when (key) {
        "SKILLS" -> i.str("skillName").ifEmpty { "Skill" }
        "EDUCATION" -> listOf(i.str("degree"), i.str("institutionName")).filter { it.isNotBlank() }.joinToString(" — ").ifEmpty { "Education entry" }
        "EXPERIENCE" -> listOf(i.str("jobRole"), i.str("company")).filter { it.isNotBlank() }.joinToString(" at ").ifEmpty { "Experience entry" }
        "PROJECTS" -> i.str("title").ifEmpty { "Project" }
        "CERTIFICATIONS" -> i.str("name").ifEmpty { "Certification" }
        "ACHIEVEMENTS" -> i.str("title").ifEmpty { "Achievement" }
        "DOCUMENTS" -> i.str("documentName").ifEmpty { "Document" }
        else -> "Item"
    }

    private fun identity(key: String, i: JsonObject): String {
        fun l(f: String) = i.str(f).trim().lowercase()
        return when (key) {
            "SKILLS" -> l("skillName"); "EDUCATION" -> "${l("institutionName")}|${l("degree")}"
            "EXPERIENCE" -> "${l("jobRole")}|${l("company")}"; "PROJECTS" -> l("title"); "CERTIFICATIONS" -> l("name")
            "ACHIEVEMENTS" -> l("title"); "DOCUMENTS" -> l("documentName"); else -> ""
        }
    }

    data class FieldRow(val field: String, val label: String, val before: JsonElement, val after: JsonElement, val changed: Boolean)
    data class ListDiff(val added: List<String>, val removed: List<String>, val updated: List<Pair<String, List<FieldRow>>>, val unchanged: Int)
    data class SectionDiff(val rows: List<FieldRow>? = null, val list: ListDiff? = null)

    private fun fieldChanges(before: JsonObject, after: JsonObject): List<FieldRow> =
        (before.keys + after.keys).distinct().filter { !it.startsWith("_") && it != "id" }
            .filter { !same(before[it], after[it]) }
            .map { FieldRow(it, fieldLabel(it), before[it] ?: JsonNull, after[it] ?: JsonNull, true) }

    fun diffSection(key: String, beforeData: JsonObject?, afterData: JsonObject?): SectionDiff {
        val field = SECTION_FIELDS[key] ?: return SectionDiff(rows = emptyList())
        if (key in setOf("PERSONAL", "ACADEMIC", "RESUME")) {
            val b = beforeData.obj(field); val a = afterData.obj(field)
            val keys = (b.keys + a.keys).distinct().filter { !it.startsWith("_") }
            return SectionDiff(rows = keys.map { k -> FieldRow(k, fieldLabel(k), b[k] ?: JsonNull, a[k] ?: JsonNull, !same(b[k], a[k])) })
        }
        val old = beforeData.list(field).map { it to booleanArrayOf(false) }
        val added = mutableListOf<String>(); val updated = mutableListOf<Pair<String, List<FieldRow>>>(); var unchanged = 0
        afterData.list(field).forEach { item ->
            val id = item.str("id")
            var match = if (id.isNotEmpty()) old.firstOrNull { !it.second[0] && it.first.str("id") == id } else null
            if (match == null) {
                val k = identity(key, item)
                if (k.isNotEmpty() && k != "|") match = old.firstOrNull { !it.second[0] && identity(key, it.first) == k }
            }
            if (match == null) { added += itemLabel(key, item); return@forEach }
            match.second[0] = true
            val changes = fieldChanges(match.first, item)
            if (changes.isNotEmpty()) updated += itemLabel(key, item) to changes else unchanged++
        }
        val removed = old.filter { !it.second[0] }.map { itemLabel(key, it.first) }
        return SectionDiff(list = ListDiff(added, removed, updated, unchanged))
    }

    private val ENUM_VALUE = Regex("^(BEGINNER|INTERMEDIATE|ADVANCED|INTERNSHIP|FULL_TIME|PART_TIME|FREELANCE|MARKSHEET|CERTIFICATE|ID_PROOF|OTHER)$")

    fun formatValue(v: JsonElement?): String = when (v) {
        null, JsonNull -> "—"
        is JsonArray -> if (v.isEmpty()) "—" else v.joinToString(", ") { formatValue(it) }
        is JsonObject -> v.toString()
        is JsonPrimitive -> {
            val s = v.contentOrNull?.trim().orEmpty()
            when {
                s.isEmpty() -> "—"
                v.booleanOrNull != null && !v.isString -> if (v.booleanOrNull == true) "Yes" else "No"
                ENUM_VALUE.matches(s) -> enumLabel(s)
                else -> s
            }
        }
    }

    fun enumLabel(s: String) = s.first() + s.drop(1).lowercase().replace('_', ' ')
}
