package com.gces.placement.student.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

/** Every backend call the student app makes (see the endpoint table in the spec). */
class StudentApi(val client: ApiClient) {

    // ------------------------------------------------------------------ auth

    suspend fun login(registerNumber: String, password: String): AuthResponse = client.decode(
        client.post("/auth/login", buildJsonObject {
            put("registerNumber", registerNumber.trim().uppercase())
            put("password", password)
            put("expectedRole", "STUDENT")
        }, auth = false)
    )

    suspend fun setup(newPassword: String, fullName: String, email: String, phone: String): AuthResponse = client.decode(
        client.post("/student/account/setup", buildJsonObject {
            put("newPassword", newPassword)
            put("fullName", fullName.trim())
            put("email", email.trim())
            put("phone", phone.trim())
        })
    )

    suspend fun changePassword(currentPassword: String, newPassword: String): AuthResponse = client.decode(
        client.post("/student/account/change-password", buildJsonObject {
            put("currentPassword", currentPassword)
            put("newPassword", newPassword)
        })
    )

    suspend fun forgotPassword(identifier: String): String? =
        client.postForMessage("/auth/forgot-password", buildJsonObject { put("identifier", identifier.trim()) }, auth = false)

    /** Where a reset code went (partly hidden) and how long it lasts. */
    data class ResetCodeSent(val maskedEmail: String, val expiresInMinutes: Int)

    /** Emails a 6-digit reset code to the address on this register number. */
    suspend fun sendResetCode(registerNumber: String): ResetCodeSent {
        val data = client.post("/auth/student/reset-code", buildJsonObject { put("registerNumber", registerNumber.trim()) }, auth = false)
        val obj = data as? JsonObject
        return ResetCodeSent(
            maskedEmail = (obj?.get("maskedEmail") as? JsonPrimitive)?.content ?: "your email",
            expiresInMinutes = (obj?.get("expiresInMinutes") as? JsonPrimitive)?.content?.toIntOrNull() ?: 10,
        )
    }

    /** Sets a new password with the emailed code. */
    suspend fun resetPasswordWithCode(registerNumber: String, code: String, newPassword: String) {
        client.post("/auth/student/reset-password", buildJsonObject {
            put("registerNumber", registerNumber.trim())
            put("code", code.trim())
            put("newPassword", newPassword)
        }, auth = false)
    }

    /** Returns the account's role. */
    suspend fun resetPassword(token: String, newPassword: String): String? {
        val data = client.post("/auth/reset-password", buildJsonObject {
            put("token", token)
            put("newPassword", newPassword)
        }, auth = false)
        return ((data as? JsonObject)?.get("role") as? JsonPrimitive)?.content
    }

    suspend fun me(): UserResponse = client.decode(client.get("/auth/me"))

    // ------------------------------------------------------------------ profile

    suspend fun dashboard(): DashboardSummary = client.decode(client.get("/student/dashboard"))

    suspend fun profile(): StudentProfile = client.decode(client.get("/student/profile"))

    suspend fun setOpenToOpportunities(open: Boolean) {
        client.patch("/student/profile/preferences", buildJsonObject { put("isOpenToOpportunities", open) })
    }

    suspend fun resume(profileId: Long): ResumeInfo? = try {
        client.decode<ResumeInfo>(client.get("/students/$profileId/resume"))
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }

    // ------------------------------------------------------------------ jobs

    suspend fun jobsPage(page: Int, size: Int): PageData<JobSummary> = client.decode(client.get("/jobs?page=$page&size=$size"))

    /** Every open drive (server pages of 100). */
    suspend fun allJobs(): List<JobSummary> {
        val all = mutableListOf<JobSummary>()
        var page = 0
        do {
            val p = jobsPage(page, 100)
            all += p.content
            page++
        } while (page < p.totalPages && page < 50)
        return all
    }

    suspend fun job(id: Long): Job = client.decode(client.get("/jobs/$id"))

    // ------------------------------------------------------------------ applications

    suspend fun allApplications(): List<JobApplication> {
        val all = mutableListOf<JobApplication>()
        var page = 0
        do {
            val p: PageData<JobApplication> = client.decode(client.get("/student/applications?page=$page&size=100"))
            all += p.content
            page++
        } while (page < p.totalPages && page < 50)
        return all
    }

    suspend fun application(id: Long): JobApplication = client.decode(client.get("/student/applications/$id"))

    suspend fun apply(request: ApplyRequest): JobApplication = client.decode(
        client.post("/student/applications", AppJson.encodeToJsonElement(ApplyRequest.serializer(), request))
    )

    suspend fun withdraw(id: Long): JobApplication = client.decode(client.patch("/student/applications/$id/withdraw"))

    // ------------------------------------------------------------------ notifications

    suspend fun notifications(): List<AppNotification> {
        val p: PageData<AppNotification> = client.decode(client.get("/notifications?page=0&size=50&unreadOnly=false"))
        return p.content
    }

    suspend fun unreadCount(): Long =
        ((client.get("/notifications/unread-count")) as? JsonPrimitive)?.longOrNull ?: 0L

    suspend fun markRead(id: Long) { client.patch("/notifications/$id/read") }
    suspend fun markUnread(id: Long) { client.patch("/notifications/$id/unread") }
    suspend fun markAllRead() { client.patch("/notifications/read-all") }
    suspend fun dismiss(id: Long) { client.delete("/notifications/$id") }

    // ------------------------------------------------------------------ draft / verification

    suspend fun draft(): DraftResponse = client.decode(client.get("/student/profile/draft"))

    /** Saves the working copy. UI-only keys (starting with "_") are stripped by [ProfileDraft.forServer]. */
    suspend fun saveDraft(data: JsonObject, studentNote: String? = null): DraftResponse = client.decode(
        client.put("/student/profile/draft", buildJsonObject {
            put("data", data)
            if (!studentNote.isNullOrBlank()) put("studentNote", studentNote.trim())
        })
    )

    suspend fun discardDraft() { client.delete("/student/profile/draft") }

    suspend fun submitDraft(studentNote: String?): DraftResponse = client.decode(
        client.post("/student/profile/draft/submit", buildJsonObject {
            if (!studentNote.isNullOrBlank()) put("studentNote", studentNote.trim())
        })
    )

    suspend fun withdrawDraft(): DraftResponse = client.decode(client.post("/student/profile/draft/withdraw"))

    suspend fun verifications(): List<VersionSummary> {
        val data = client.get("/student/verifications")
        return if (data is JsonObject && data["content"] != null) {
            client.decode<PageData<VersionSummary>>(data).content
        } else {
            client.decode(data)
        }
    }

    suspend fun verification(id: Long): VersionDetail = client.decode(client.get("/student/verifications/$id"))

    suspend fun uploadVerificationFile(fileName: String, mimeType: String?, bytes: ByteArray, section: String?): UploadedFile {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, bytes.toRequestBody(mimeType?.toMediaTypeOrNull()))
            .apply { if (section != null) addFormDataPart("section", section) }
            .build()
        return client.decode(client.upload("/student/verification/files", body))
    }

    // ------------------------------------------------------------------ push devices

    suspend fun registerDevice(token: String) {
        client.post("/student/devices", buildJsonObject { put("token", token); put("platform", "ANDROID") })
    }

    suspend fun unregisterDevice(token: String) {
        client.post("/student/devices/unregister", buildJsonObject { put("token", token); put("platform", "ANDROID") })
    }
}
