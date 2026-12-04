package com.gces.placement.student.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.gces.placement.student.StudentApp
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.data.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.net.URLDecoder
import java.util.Locale

/** Picking, checking, downloading and opening files (verification uploads, resumes, project media). */
object Files {

    const val MAX_UPLOAD_BYTES = 10L * 1024 * 1024
    val DEFAULT_EXTENSIONS = listOf("pdf", "png", "jpg", "jpeg", "webp")
    val PDF_ONLY = listOf("pdf")
    val PROJECT_MEDIA = listOf("jpg", "jpeg", "png", "webp", "pdf")

    data class Picked(val name: String, val mimeType: String?, val bytes: ByteArray)

    /** Reads a picked document; checks its type and size exactly like the web's VerificationFileField. */
    suspend fun read(context: Context, uri: Uri, allowed: List<String>): Picked = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        val mime = resolver.getType(uri)
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US).ifEmpty {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty()
        }
        if (ext !in allowed) {
            throw ApiException(400, "Invalid file format (.${ext.ifEmpty { "unknown" }}). Allowed formats: ${allowed.joinToString(", ") { ".$it" }}")
        }
        if (size > MAX_UPLOAD_BYTES) throw tooBig(size)
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw ApiException(400, "The file could not be read.")
        if (bytes.size > MAX_UPLOAD_BYTES) throw tooBig(bytes.size.toLong())
        if (bytes.isEmpty()) throw ApiException(400, "Uploaded file is empty")
        if (!name.contains('.')) name = "$name.$ext"
        Picked(name, mime ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext), bytes)
    }

    private fun tooBig(size: Long) =
        ApiException(413, "File size (${"%.1f".format(Locale.US, size / (1024.0 * 1024.0))}MB) exceeds maximum allowed size of 10MB.")

    /** Display name from a stored file URL ("/api/files/download/verification/abc123_v4_resume.pdf" → "resume.pdf"). */
    fun displayName(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val last = URLDecoder.decode(url.substringBefore('?').substringAfterLast('/'), "UTF-8")
        val m = Regex("^[A-Za-z0-9]{12}_v\\d+_(.+)$").find(last)
        return m?.groupValues?.get(1) ?: last
    }

    /**
     * Opens a stored file. External http(s) links open in the browser; files served by the API are
     * downloaded with the bearer token (the server accepts it only in the header) and opened with
     * the matching viewer app.
     */
    suspend fun open(context: Context, pathOrUrl: String, preferredName: String? = null) {
        val app = context.applicationContext as StudentApp
        val client = app.api.client
        val full = client.url(pathOrUrl)
        if (!client.isOwnHost(full)) {
            openExternal(context, full)
            return
        }
        val file = withContext(Dispatchers.IO) {
            val response = client.slowHttp.newCall(Request.Builder().url(full).build()).await()
            response.use { r ->
                if (!r.isSuccessful) {
                    val body = r.body?.string()
                    val envelope = runCatching { com.gces.placement.student.data.AppJson.parseToJsonElement(body.orEmpty()) as? kotlinx.serialization.json.JsonObject }.getOrNull()
                    throw client.toException(r.code, envelope, full)
                }
                val disposition = r.header("Content-Disposition").orEmpty()
                val name = fileNameFrom(disposition) ?: preferredName?.takeIf { it.isNotBlank() } ?: displayName(full).ifEmpty { "file" }
                val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
                val out = File(dir, name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
                r.body?.byteStream()?.use { input -> out.outputStream().use { input.copyTo(it) } }
                out to (r.body?.contentType()?.let { "${it.type}/${it.subtype}" })
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file.first)
        val mime = file.second?.takeIf { it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.first.extension.lowercase(Locale.US)) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(Intent.createChooser(intent, file.first.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            throw ApiException(0, "No app on this phone can open this file.")
        }
    }

    fun openExternal(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            throw ApiException(0, "No app on this phone can open this link.")
        }
    }

    fun fileNameFrom(disposition: String): String? {
        Regex("filename\\*=(?:UTF-8'')?([^;]+)", RegexOption.IGNORE_CASE).find(disposition)?.let {
            return URLDecoder.decode(it.groupValues[1].trim().trim('"'), "UTF-8")
        }
        Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(disposition)?.let { return it.groupValues[1].trim() }
        return null
    }
}
