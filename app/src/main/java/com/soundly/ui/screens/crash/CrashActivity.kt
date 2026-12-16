package com.soundly.ui.screens.crash

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/**
 * Manejador global de excepciones no capturadas.
 *
 * Captura cualquier fallo fatal en cualquier hilo, sanitiza rutas y credenciales, guarda el
 * reporte completo en `cacheDir/crash_reports/` y, si la app está en primer plano, lanza
 * [CrashActivity] en un proceso aislado (`:crash`) pasando solo un resumen y la ruta del
 * archivo para evitar `TransactionTooLargeException`. Si el fallo ocurrió en segundo plano,
 * persiste el reporte y delega al manejador por defecto del sistema.
 */
object GlobalCrashHandler : Thread.UncaughtExceptionHandler {

    private const val CRASH_REPORTS_DIR = "crash_reports"
    private const val MAX_SAVED_REPORTS = 10
    private const val MAX_SUMMARY_CHARS = 500
    private const val MAX_INLINE_FALLBACK_CHARS = 8_192

    private var defaultHandler: Thread.UncaughtExceptionHandler? = null
    private lateinit var appContext: Context
    private val startedActivities = AtomicInteger(0)
    private val installed = AtomicBoolean(false)
    private val handlingCrash = AtomicBoolean(false)

    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9\-._~+/]+=*""")
    private val SAPISID_HASH_REGEX = Regex("""(?i)\b(SAPISIDHASH)\s+[0-9]+_[A-Za-z0-9]+""")
    private val AUTH_COOKIE_PAIR_REGEX = Regex(
        """(?i)\b(SAPISID|__Secure-[13]PAPISID|__Secure-[13]PSID(?:TS)?|APISID|HSID|SSID|SID|SIDCC|LOGIN_INFO|media-user-token|access_token|refresh_token|client_id)\s*=\s*[^;\s,'"\)]+"""
    )
    private val AUTH_HEADER_LINE_REGEX = Regex(
        """(?i)\b(Cookie|Set-Cookie|Authorization|X-YouTube-Identity-Token|Media-User-Token|X-Goog-Api-Key)\s*:\s*[^\r\n]+"""
    )
    private val SENSITIVE_QUERY_PARAM_REGEX = Regex(
        """(?i)([?&](?:token|access_token|key|api_key|client_id|sig|signature|sapisid|cookie)=)[^&\s'"]+"""
    )
    private val PRIVATE_APP_DATA_PATH_REGEX = Regex(
        """/(?:data/user/\d+|data/data)/[^\s:'")\]]+/(?:files|datastore|shared_prefs|databases)/[^\s:'")\]]*"""
    )
    private val COOKIE_FILE_PATH_REGEX = Regex(
        """(?i)[^\s:'")\]]*cookie[^\s:'")\]]*\.(?:txt|json|db|preferences_pb)"""
    )
    private val STORAGE_PATH_REGEX = Regex("""/storage/emulated/\d+/[^\s:'")\]]+""")

    fun install(application: Application) {
        // No reinstalar dentro del proceso de la pantalla de error para evitar bucles.
        val currentProcess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName().orEmpty()
        } else {
            ""
        }
        if (currentProcess.endsWith(":crash")) return
        if (!installed.compareAndSet(false, true)) return

        appContext = application.applicationContext
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
                override fun onActivityStarted(activity: Activity) {
                    startedActivities.incrementAndGet()
                }
                override fun onActivityResumed(activity: Activity) {}
                override fun onActivityPaused(activity: Activity) {}
                override fun onActivityStopped(activity: Activity) {
                    val remaining = startedActivities.decrementAndGet()
                    if (remaining < 0) startedActivities.compareAndSet(remaining, 0)
                }
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
                override fun onActivityDestroyed(activity: Activity) {}
            }
        )
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        if (!handlingCrash.compareAndSet(false, true)) {
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }
        try {
            val rawStackTrace = Log.getStackTraceString(throwable)
            val fallbackMsg = if (::appContext.isInitialized) {
                runCatching { appContext.getString(R.string.crash_no_message) }.getOrDefault("No message")
            } else {
                "No message"
            }
            val rawSummary = "${throwable::class.java.simpleName}: ${throwable.message ?: fallbackMsg}"
            val sanitizedSummary = sanitizeCrashText(rawSummary).take(MAX_SUMMARY_CHARS)
            val sanitizedStackTrace = sanitizeCrashText(rawStackTrace)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())

            Log.e("GlobalCrashHandler", "$sanitizedSummary (thread=${thread.name})\n$sanitizedStackTrace")

            val reportFile = writeReportToDisk(sanitizedStackTrace)

            if (!isAppInForeground()) {
                val handler = defaultHandler
                if (handler != null) {
                    handler.uncaughtException(thread, throwable)
                } else {
                    Process.killProcess(Process.myPid())
                    exitProcess(10)
                }
                return
            }

            val intent = Intent(appContext, CrashActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                putExtra(CrashActivity.EXTRA_SUMMARY, sanitizedSummary)
                if (reportFile != null) {
                    putExtra(CrashActivity.EXTRA_REPORT_PATH, reportFile.absolutePath)
                } else {
                    putExtra(CrashActivity.EXTRA_STACKTRACE, sanitizedStackTrace.take(MAX_INLINE_FALLBACK_CHARS))
                }
                putExtra(CrashActivity.EXTRA_THREAD, thread.name)
                putExtra(CrashActivity.EXTRA_TIMESTAMP, timestamp)
            }
            appContext.startActivity(intent)
            Process.killProcess(Process.myPid())
            exitProcess(10)
        } catch (_: Throwable) {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun isAppInForeground(): Boolean {
        if (startedActivities.get() > 0) return true
        return runCatching {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }.getOrDefault(false)
    }

    private fun writeReportToDisk(stackTrace: String): File? = runCatching {
        val reportsDir = File(appContext.cacheDir, CRASH_REPORTS_DIR).apply { mkdirs() }
        val existing = reportsDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (existing.size >= MAX_SAVED_REPORTS) {
            existing.drop(MAX_SAVED_REPORTS - 1).forEach { it.delete() }
        }
        val reportFile = File(reportsDir, "crash_${System.currentTimeMillis()}.txt")
        reportFile.writeText(stackTrace, Charsets.UTF_8)
        reportFile
    }.getOrNull()

    internal fun sanitizeCrashText(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .let { BEARER_REGEX.replace(it, "Bearer [REDACTED]") }
            .let { SAPISID_HASH_REGEX.replace(it, "$1 [REDACTED]") }
            .let { AUTH_HEADER_LINE_REGEX.replace(it, "$1: [REDACTED]") }
            .let { AUTH_COOKIE_PAIR_REGEX.replace(it, "$1=[REDACTED]") }
            .let { SENSITIVE_QUERY_PARAM_REGEX.replace(it, "$1[REDACTED]") }
            .let { PRIVATE_APP_DATA_PATH_REGEX.replace(it, "[APP_DATA_PATH]") }
            .let { COOKIE_FILE_PATH_REGEX.replace(it, "[COOKIE_PATH]") }
            .let { STORAGE_PATH_REGEX.replace(it, "[STORAGE_PATH]") }
    }
}

class CrashActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SUMMARY = "extra_crash_summary"
        const val EXTRA_STACKTRACE = "extra_crash_stacktrace"
        const val EXTRA_REPORT_PATH = "extra_crash_report_path"
        const val EXTRA_THREAD = "extra_crash_thread"
        const val EXTRA_TIMESTAMP = "extra_crash_timestamp"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val summary = GlobalCrashHandler.sanitizeCrashText(
            intent.getStringExtra(EXTRA_SUMMARY) ?: getString(R.string.crash_unexpected_error)
        )
        val inlineFallback = GlobalCrashHandler.sanitizeCrashText(
            intent.getStringExtra(EXTRA_STACKTRACE) ?: getString(R.string.crash_no_details)
        )
        val reportPath = intent.getStringExtra(EXTRA_REPORT_PATH)
        val threadName = intent.getStringExtra(EXTRA_THREAD) ?: "main"
        val timestamp = intent.getStringExtra(EXTRA_TIMESTAMP) ?: ""

        val packageInfo = runCatching {
            packageManager.getPackageInfo(packageName, 0)
        }.getOrNull()
        val versionName = packageInfo?.versionName ?: "?"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo?.longVersionCode ?: 0L
        } else {
            @Suppress("DEPRECATION")
            (packageInfo?.versionCode ?: 0).toLong()
        }

        val deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        val androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val appVersion = "v$versionName ($versionCode)"

        setContent {
            var stackTrace by remember(reportPath) { mutableStateOf(inlineFallback) }
            LaunchedEffect(reportPath) {
                if (reportPath.isNullOrBlank()) return@LaunchedEffect
                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        val reportsRoot = File(cacheDir, "crash_reports").canonicalFile
                        val target = File(reportPath).canonicalFile
                        val insideReportsDir = target.path.startsWith(reportsRoot.path + File.separator)
                        if (insideReportsDir && target.isFile) {
                            GlobalCrashHandler.sanitizeCrashText(target.readText(Charsets.UTF_8))
                        } else {
                            null
                        }
                    }.getOrNull()
                }
                if (!loaded.isNullOrBlank()) {
                    stackTrace = loaded
                }
            }

            SoundlyTheme(darkTheme = true) {
                CrashScreen(
                    summary = summary,
                    stackTrace = stackTrace,
                    deviceModel = deviceModel,
                    androidVersion = androidVersion,
                    appVersion = appVersion,
                    threadName = threadName,
                    onCopy = {
                        val fullReport = buildString {
                            appendLine(getString(R.string.crash_report_header))
                            if (timestamp.isNotBlank()) appendLine(getString(R.string.crash_report_date, timestamp))
                            appendLine(getString(R.string.crash_report_device, deviceModel))
                            appendLine(getString(R.string.crash_report_system, androidVersion))
                            appendLine(getString(R.string.crash_report_app, appVersion))
                            appendLine(getString(R.string.crash_report_thread, threadName))
                            appendLine(getString(R.string.crash_report_summary, summary))
                            appendLine()
                            appendLine("--- Stacktrace ---")
                            appendLine(stackTrace)
                        }
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.crash_report_clip_label), fullReport))
                    },
                    onRestart = {
                        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        }
                        if (launchIntent != null) {
                            startActivity(launchIntent)
                        }
                        finishAffinity()
                        Process.killProcess(Process.myPid())
                        exitProcess(0)
                    },
                )
            }
        }
    }
}

@Composable
private fun CrashScreen(
    summary: String,
    stackTrace: String,
    deviceModel: String,
    androidVersion: String,
    appVersion: String,
    threadName: String,
    onCopy: () -> Unit,
    onRestart: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { visible = true }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "crashIconPulse")
    val iconScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "crashIconScale",
    )

    val bg = MaterialTheme.colorScheme.background
    val errorColor = MaterialTheme.colorScheme.error

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bg,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            errorColor.copy(alpha = 0.14f),
                            bg,
                            bg,
                        ),
                    ),
                )
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(Modifier.height(4.dp))

                    // Cabecera animada
                    AnimatedVisibility(
                        visible = visible,
                        enter = fadeIn(tween(380)) + slideInVertically(tween(420)) { -it / 3 },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .scale(iconScale)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(errorColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BugReport,
                                    contentDescription = null,
                                    tint = errorColor,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.crash_title),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.crash_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Tarjeta de información del dispositivo
                    AnimatedVisibility(
                        visible = visible,
                        enter = fadeIn(tween(420, delayMillis = 90)) +
                            slideInVertically(tween(440, delayMillis = 90)) { it / 4 },
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhoneAndroid,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.crash_device_info_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                DeviceInfoRow(stringResource(R.string.crash_label_device), deviceModel)
                                DeviceInfoRow(stringResource(R.string.crash_label_system), androidVersion)
                                DeviceInfoRow(stringResource(R.string.crash_label_app_version), appVersion)
                                DeviceInfoRow(stringResource(R.string.crash_label_thread), threadName)
                            }
                        }
                    }

                    // Tarjeta del error y stacktrace
                    AnimatedVisibility(
                        visible = visible,
                        enter = fadeIn(tween(460, delayMillis = 160)) +
                            slideInVertically(tween(460, delayMillis = 160)) { it / 4 },
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.crash_error_detail_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(errorColor.copy(alpha = 0.12f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = errorColor,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 140.dp, max = 300.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .verticalScroll(rememberScrollState())
                                        .horizontalScroll(rememberScrollState())
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = stackTrace,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Botones inferiores (Copiar / Reiniciar app)
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(tween(480, delayMillis = 220)) +
                        slideInVertically(tween(480, delayMillis = 220)) { it / 2 },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onCopy()
                                copied = true
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                        ) {
                            AnimatedContent(
                                targetState = copied,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
                                label = "copyButtonState",
                            ) { isCopied ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(if (isCopied) R.string.crash_btn_copied else R.string.crash_btn_copy),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onRestart,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.crash_btn_restart),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
