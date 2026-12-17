package com.gces.placement.student.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.gces.placement.student.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A newer build of the app published on GitHub Releases. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val notes: String,
)

/**
 * In-app updates without the Play Store. Every push that changes `mobile/` makes the
 * "Mobile app release" GitHub Action build a signed APK and publish it as a release tagged
 * `<prefix><versionCode>` (mobile-b for sandbox, mobile-prod-b for production builds). The app reads the public releases list, and when a release carries a
 * higher versionCode than the installed one it offers to download and install it.
 */
object AppUpdater {
    const val REPO = "mukesh-offll-dev/Placement_website"
    /** mobile-b for sandbox builds, mobile-prod-b for production builds (set at build time). */
    val TAG_PREFIX: String = BuildConfig.UPDATE_TAG_PREFIX
    private const val RELEASES_URL = "https://api.github.com/repos/$REPO/releases?per_page=20"

    /** The newest build found by the last check, or null when the app is up to date. */
    val available = MutableStateFlow<UpdateInfo?>(null)

    /** Whether the update dialog is showing. */
    val dialogOpen = MutableStateFlow(false)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Only sideloaded release builds update themselves. Debug builds are signed with another key, and the
     * Google Play build gets its updates from Play (Play policy forbids self-updating).
     */
    val enabled: Boolean get() = BuildConfig.SELF_UPDATE && !BuildConfig.DEBUG

    /** Opens the app's Play Store page (Play build: "Check for updates"). */
    fun openStore(context: Context) {
        val pkg = context.packageName
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(market)
        } catch (e: Exception) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /**
     * Picks the newest app build in a GitHub releases list (JSON array) that is newer than
     * [currentCode]. Drafts, other tags and releases without an APK are ignored.
     */
    fun pickLatest(releasesJson: String, currentCode: Int): UpdateInfo? {
        val releases = runCatching { json.parseToJsonElement(releasesJson).jsonArray }.getOrNull() ?: return null
        return releases.mapNotNull { el ->
            val r = el as? JsonObject ?: return@mapNotNull null
            if (r["draft"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            val tag = r["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!tag.startsWith(TAG_PREFIX)) return@mapNotNull null
            val code = tag.removePrefix(TAG_PREFIX).toIntOrNull() ?: return@mapNotNull null
            val apk = (r["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                .firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk") == true } ?: return@mapNotNull null
            val url = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            UpdateInfo(
                versionCode = code,
                versionName = r["name"]?.jsonPrimitive?.contentOrNull?.substringAfterLast(' ')?.takeIf { it.isNotBlank() } ?: "build $code",
                apkUrl = url,
                sizeBytes = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                notes = r["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            )
        }.maxByOrNull { it.versionCode }?.takeIf { it.versionCode > currentCode }
    }

    /** Looks for a newer build. Returns null when up to date; throws only when [quiet] is false. */
    suspend fun check(quiet: Boolean = true): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(RELEASES_URL)
                .header("Accept", "application/vnd.github+json")
                .build()
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                pickLatest(res.body?.string().orEmpty(), BuildConfig.VERSION_CODE)
            }.also { available.value = it }
        } catch (e: Exception) {
            if (quiet) null else throw e
        }
    }

    /** Downloads the APK into the app's cache (shared through the FileProvider), reporting progress 0..1. */
    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("update-") }?.forEach { it.delete() }
        val target = File(dir, "update-${info.versionCode}.apk")
        http.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            val body = res.body ?: throw IOException("Empty download")
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPercent = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val percent = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else -1
                        if (percent != lastPercent) { lastPercent = percent; onProgress(percent / 100f) }
                    }
                }
            }
        }
        target
    }

    /** Android asks once per app before it may install other APKs. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Hands the APK to the system installer, which shows its own "Update" confirmation. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
