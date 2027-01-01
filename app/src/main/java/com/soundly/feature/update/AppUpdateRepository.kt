package com.soundly.feature.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.soundly.BuildConfig
import com.soundly.data.network.HttpTransport
import com.soundly.data.network.HttpTransport.executeCancellable
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.safety.Safelist

data class AppRelease(
    val versionCode: Int,
    val tag: String,
    val size: Long,
    val sha256: String,
    val downloadUrl: HttpUrl,
    val notesHtml: String?,
)

sealed interface UpdateCheck {
    data object Idle : UpdateCheck
    data object Checking : UpdateCheck
    data object Current : UpdateCheck
    data object MissingApk : UpdateCheck
    data object Failed : UpdateCheck
    data class Available(val release: AppRelease) : UpdateCheck
}

class InvalidUpdateApk : IOException()

@Singleton
class AppUpdateRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    constructor(context: Context) : this(context, HttpTransport.baseClient)

    private val preferences = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val client = baseHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()
    private val checkLock = Mutex()
    private val downloadLock = Mutex()
    private var lastCheck: Pair<Long, UpdateCheck>? = null
    private val _status = MutableStateFlow<UpdateCheck>(readCachedCheck())
    val status: StateFlow<UpdateCheck> = _status.asStateFlow()

    suspend fun check(force: Boolean): UpdateCheck = checkLock.withLock {
        val now = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        lastCheck?.let { (checkedAt, result) ->
            val interval = when (result) {
                UpdateCheck.Failed, UpdateCheck.MissingApk -> RETRY_INTERVAL_MS
                else -> CHECK_INTERVAL_MS
            }
            if (!force && now - checkedAt < interval) {
                if (result is UpdateCheck.Available || _status.value !is UpdateCheck.Available) {
                    _status.value = result
                }
                return@withLock _status.value
            }
        }

        if (!force && lastCheck == null) {
            val cachedWall = preferences.getLong(KEY_CACHED_CHECK_TIME_MS, 0L)
            val cached = readCachedCheck()
            if (cached != UpdateCheck.Idle && cachedWall > 0L && nowWall - cachedWall in 0 until CHECK_INTERVAL_MS) {
                lastCheck = now to cached
                _status.value = cached
                return@withLock cached
            }
        }

        val result = withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/$GITHUB_REPOSITORY/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .build()
                client.executeCancellable(request, timeoutSeconds = 30L) { response ->
                    when {
                        response.code == 404 -> UpdateCheck.Failed
                        !response.isSuccessful -> UpdateCheck.Failed
                        else -> {
                            val jsonText = readBoundedReleaseBody(response)
                                ?: throw IOException("Empty release")
                            readLatestRelease(JSONObject(jsonText), BuildConfig.VERSION_CODE)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                UpdateCheck.Failed
            } catch (_: JSONException) {
                UpdateCheck.Failed
            }
        }
        lastCheck = now to result
        when (result) {
            is UpdateCheck.Available, UpdateCheck.Current -> {
                if (result == UpdateCheck.Current) deleteDownloadedApks()
                writeCachedCheck(result, nowWall)
                _status.value = result
                result
            }
            else -> {
                val preserved = _status.value.takeIf { !force && it is UpdateCheck.Available }
                if (preserved != null) {
                    preserved
                } else {
                    _status.value = result
                    result
                }
            }
        }
    }

    /** Ya instalada, la actualización descargada solo ocupa sitio. */
    private suspend fun deleteDownloadedApks() {
        if (!downloadLock.tryLock()) return
        try {
            withContext(Dispatchers.IO) { File(context.cacheDir, "app_updates").deleteRecursively() }
        } finally {
            downloadLock.unlock()
        }
    }

    private fun readCachedCheck(): UpdateCheck {
        val cachedInstalled = preferences.getInt(KEY_CACHED_INSTALLED_VERSION, -1)
        if (cachedInstalled != BuildConfig.VERSION_CODE) return UpdateCheck.Idle
        return when (preferences.getString(KEY_CACHED_STATE, null)) {
            STATE_AVAILABLE -> {
                val versionCode = preferences.getInt(KEY_CACHED_RELEASE_VERSION_CODE, 0)
                val tag = preferences.getString(KEY_CACHED_RELEASE_TAG, null).orEmpty()
                val size = preferences.getLong(KEY_CACHED_RELEASE_SIZE, 0L)
                val sha256 = preferences.getString(KEY_CACHED_RELEASE_SHA256, null).orEmpty()
                val url = preferences.getString(KEY_CACHED_RELEASE_URL, null)?.toHttpUrlOrNull()
                val notesHtml = preferences.getString(KEY_CACHED_RELEASE_NOTES_HTML, null)
                if (versionCode > BuildConfig.VERSION_CODE &&
                    TAG_NAME.matches(tag) &&
                    size in 1..MAX_APK_SIZE &&
                    HEX_SHA256.matches(sha256) &&
                    url != null &&
                    isExpectedReleaseDownloadUrl(url, tag)
                ) {
                    UpdateCheck.Available(AppRelease(versionCode, tag, size, sha256, url, notesHtml))
                } else {
                    UpdateCheck.Idle
                }
            }
            STATE_CURRENT -> UpdateCheck.Current
            else -> UpdateCheck.Idle
        }
    }

    private fun writeCachedCheck(result: UpdateCheck, checkedAtWallMs: Long) {
        val editor = preferences.edit()
            .putInt(KEY_CACHED_INSTALLED_VERSION, BuildConfig.VERSION_CODE)
            .putLong(KEY_CACHED_CHECK_TIME_MS, checkedAtWallMs)
        when (result) {
            is UpdateCheck.Available -> {
                val release = result.release
                editor
                    .putString(KEY_CACHED_STATE, STATE_AVAILABLE)
                    .putInt(KEY_CACHED_RELEASE_VERSION_CODE, release.versionCode)
                    .putString(KEY_CACHED_RELEASE_TAG, release.tag)
                    .putLong(KEY_CACHED_RELEASE_SIZE, release.size)
                    .putString(KEY_CACHED_RELEASE_SHA256, release.sha256)
                    .putString(KEY_CACHED_RELEASE_URL, release.downloadUrl.toString())
                    .putString(KEY_CACHED_RELEASE_NOTES_HTML, release.notesHtml)
            }
            UpdateCheck.Current -> {
                editor
                    .putString(KEY_CACHED_STATE, STATE_CURRENT)
                    .remove(KEY_CACHED_RELEASE_VERSION_CODE)
                    .remove(KEY_CACHED_RELEASE_TAG)
                    .remove(KEY_CACHED_RELEASE_SIZE)
                    .remove(KEY_CACHED_RELEASE_SHA256)
                    .remove(KEY_CACHED_RELEASE_URL)
                    .remove(KEY_CACHED_RELEASE_NOTES_HTML)
            }
            else -> Unit
        }
        editor.apply()
    }

    companion object {
        val CHECK_INTERVAL_MS: Long = TimeUnit.HOURS.toMillis(6)
        val RETRY_INTERVAL_MS: Long = TimeUnit.MINUTES.toMillis(15)

        private const val KEY_CACHED_INSTALLED_VERSION = "cached_installed_version"
        private const val KEY_CACHED_CHECK_TIME_MS = "cached_check_time_ms"
        private const val KEY_CACHED_STATE = "cached_state"
        private const val KEY_CACHED_RELEASE_VERSION_CODE = "cached_release_version_code"
        private const val KEY_CACHED_RELEASE_TAG = "cached_release_tag"
        private const val KEY_CACHED_RELEASE_SIZE = "cached_release_size"
        private const val KEY_CACHED_RELEASE_SHA256 = "cached_release_sha256"
        private const val KEY_CACHED_RELEASE_URL = "cached_release_url"
        private const val KEY_CACHED_RELEASE_NOTES_HTML = "cached_release_notes_html"
        private const val STATE_AVAILABLE = "available"
        private const val STATE_CURRENT = "current"
    }

    fun reminderDelayMillis(release: AppRelease): Long {
        if (preferences.getInt("snoozed_version", 0) != release.versionCode) return 0
        return (preferences.getLong("snoozed_until", 0) - System.currentTimeMillis()).coerceAtLeast(0)
    }

    fun remindLater(release: AppRelease) {
        preferences.edit()
            .putInt("snoozed_version", release.versionCode)
            .putLong("snoozed_until", System.currentTimeMillis() + TimeUnit.HOURS.toMillis(24))
            .apply()
    }

    suspend fun download(release: AppRelease, onProgress: (Float) -> Unit): File =
        downloadLock.withLock {
            withContext(Dispatchers.IO) {
                val directory = File(context.cacheDir, "app_updates")
                if (!directory.isDirectory && !directory.mkdirs()) {
                    throw IOException("Update cache could not be created")
                }

                val apk = File(directory, "Soundly-${release.versionCode}-${release.sha256}.apk")
                if (apk.length() == release.size && apk.sha256() == release.sha256) {
                    verifyApk(apk, release)
                    return@withContext apk
                }

                val partial = File(directory, "download.apk.part")
                try {
                    downloadTo(release, partial, onProgress)
                    // Keep the .apk extension for PackageManager archive parsing.
                    if (!partial.renameTo(apk)) throw IOException("Could not save the APK")
                    verifyApk(apk, release)
                    val expiredBefore = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
                    directory.listFiles()?.filter { it != apk && it.lastModified() < expiredBefore }
                        ?.forEach { it.delete() }
                    apk
                } finally {
                    partial.delete()
                }
            }
        }

    private suspend fun downloadTo(release: AppRelease, destination: File, onProgress: (Float) -> Unit) {
        val request = Request.Builder().url(release.downloadUrl).build()
        val digest = MessageDigest.getInstance("SHA-256")
        val coroutineContext = currentCoroutineContext()
        client.executeCancellable(request) { response ->
            if (!response.isSuccessful) throw IOException("APK download returned ${response.code}")
            val body = response.body ?: throw IOException("Empty APK")
            body.byteStream().use { input ->
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var received = 0L
                    var reportedPercent = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        if (received > release.size) throw InvalidUpdateApk()
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        val percent = (received * 100 / release.size).toInt()
                        if (percent != reportedPercent) {
                            reportedPercent = percent
                            onProgress(percent / 100f)
                        }
                    }
                    if (received != release.size) throw IOException("Incomplete APK")
                }
            }
        }
        if (digest.hex() != release.sha256) throw InvalidUpdateApk()
    }

    private suspend fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val coroutineContext = currentCoroutineContext()
        inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                coroutineContext.ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.hex()
    }

    @Suppress("DEPRECATION")
    internal fun verifyApk(apk: File, release: AppRelease) {
        val packages = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = packages.getPackageArchiveInfo(apk.absolutePath, flags)
        val installed = packages.getPackageInfo(context.packageName, flags)
        val installedSigners = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        val archiveSigners = archive?.signingInfo?.apkContentsSigners?.toSet()
        if (archive == null || archive.packageName != context.packageName ||
            archive.longVersionCode != release.versionCode.toLong() ||
            archive.longVersionCode <= installed.longVersionCode ||
            archive.versionName != release.tag.removePrefix("v") ||
            (archive.applicationInfo?.minSdkVersion ?: Int.MAX_VALUE) > Build.VERSION.SDK_INT ||
            installedSigners.isEmpty() || archiveSigners != installedSigners
        ) {
            apk.delete()
            throw InvalidUpdateApk()
        }
    }
}

private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

private fun readBoundedReleaseBody(response: okhttp3.Response): String? {
    val body = response.body ?: return null
    val declaredLength = body.contentLength()
    if (declaredLength > MAX_RELEASE_JSON_BYTES) {
        throw IOException("Release metadata too large: $declaredLength")
    }
    val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
    return body.byteStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val out = ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_RELEASE_JSON_BYTES) {
                throw IOException("Release metadata exceeded $MAX_RELEASE_JSON_BYTES bytes")
            }
            out.write(buffer, 0, count)
        }
        if (out.size() == 0) null else String(out.toByteArray(), charset)
    }
}

private const val GITHUB_REPOSITORY = "jonysc12/Soundly"
private const val MAX_RELEASE_JSON_BYTES = 2L * 1024L * 1024L
private const val MAX_APK_SIZE = 2L * 1024 * 1024 * 1024
// Soundly-<versionCode>.apk vale para todos los teléfonos; con el sufijo de una ABI pesa cerca de la mitad.
private val APK_NAME = Regex("""(?:Soundly|OrenMusic)-([1-9][0-9]*)(?:-(arm64-v8a|armeabi-v7a))?\.apk""")
private val TAG_NAME = Regex("""v[0-9][A-Za-z0-9.+-]{0,63}""")
private val HEX_SHA256 = Regex("""[0-9a-f]{64}""")
private val ASSET_DIGEST = Regex("""sha256:([0-9a-f]{64})""")

internal fun isExpectedReleaseDownloadUrl(url: HttpUrl, tag: String): Boolean {
    if (url.scheme != "https" || url.host != "github.com") return false
    val expectedPrefix = "/$GITHUB_REPOSITORY/releases/download/$tag/"
    val path = url.encodedPath
    if (!path.startsWith(expectedPrefix)) return false
    val fileName = path.removePrefix(expectedPrefix)
    return APK_NAME.matches(fileName)
}
private const val MAX_RELEASE_NOTES_LENGTH = 16_384
private val releaseNotesParser by lazy { Parser.builder().build() }
private val releaseNotesRenderer by lazy { HtmlRenderer.builder().build() }
private val releaseNotesTags = Safelist.none()
    .addTags("p", "ul", "ol", "li", "strong", "em", "code", "br", "h1", "h2", "h3", "h4", "h5", "h6")

private fun releaseNotesHtml(body: String?): String? {
    if (body.isNullOrBlank()) return null
    val rendered = releaseNotesRenderer.render(releaseNotesParser.parse(body.take(MAX_RELEASE_NOTES_LENGTH)))
    val notes = Jsoup.clean(rendered, releaseNotesTags)
    return notes.takeIf { Jsoup.parseBodyFragment(it).body().hasText() }
}

internal fun readLatestRelease(
    json: JSONObject,
    installedVersion: Int,
    supportedAbis: List<String> = Build.SUPPORTED_ABIS.asList(),
): UpdateCheck {
    if (json.optBoolean("draft") || json.optBoolean("prerelease")) return UpdateCheck.Current
    val tag = json.optString("tag_name")
    if (!TAG_NAME.matches(tag)) return UpdateCheck.MissingApk
    val assets = json.optJSONArray("assets") ?: return UpdateCheck.MissingApk
    val apks = (0 until assets.length()).mapNotNull { index ->
        val asset = assets.optJSONObject(index) ?: return@mapNotNull null
        val name = asset.optString("name")
        val match = APK_NAME.matchEntire(name) ?: return@mapNotNull null
        val versionCode = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
        Triple(versionCode, match.groupValues[2], asset)
    }
    // Todos los APK de una publicación son la misma versión; si no, no se sabe cuál es la buena.
    val versionCode = apks.map { it.first }.distinct().singleOrNull() ?: return UpdateCheck.MissingApk
    val asset = (supportedAbis + "").firstNotNullOfOrNull { abi ->
        apks.filter { it.second == abi }.takeIf { it.isNotEmpty() }
    }?.singleOrNull()?.third ?: return UpdateCheck.MissingApk
    if (versionCode <= installedVersion) return UpdateCheck.Current
    val name = asset.optString("name")
    val size = asset.optLong("size")
    val sha256 = ASSET_DIGEST.matchEntire(asset.optString("digest"))?.groupValues?.get(1)
    val url = asset.optString("browser_download_url").toHttpUrlOrNull()
    val expectedUrl = "https://github.com/$GITHUB_REPOSITORY/releases/download/$tag/$name".toHttpUrlOrNull()
    if (asset.optString("state") != "uploaded" || size !in 1..MAX_APK_SIZE ||
        sha256 == null || url == null || url != expectedUrl
    ) {
        return UpdateCheck.MissingApk
    }
    return UpdateCheck.Available(
        AppRelease(versionCode, tag, size, sha256, url, releaseNotesHtml(json.opt("body") as? String))
    )
}
