package com.soundly.feature.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.BuildConfig
import com.soundly.R
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.Text as MochiText
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor

@Composable
internal fun rememberAppUpdateSheetState() =
    rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))

@Composable
internal fun HomeUpdatePrompt(
    sheetState: MochiSheetState,
    enabled: Boolean,
    canShow: Boolean,
    viewModel: AppUpdateViewModel = hiltViewModel(),
) {
    val check by viewModel.check.collectAsStateWithLifecycle()
    val resumed = isUpdateHostResumed()
    var activeRelease by rememberSaveable(stateSaver = AppReleaseSaver) { mutableStateOf<AppRelease?>(null) }

    LifecycleResumeEffect(enabled) {
        if (enabled) viewModel.checkForUpdate()
        onPauseOrDispose { }
    }

    val release = (check as? UpdateCheck.Available)?.release
    LaunchedEffect(enabled, canShow, resumed, release, activeRelease) {
        if (enabled && canShow && resumed && activeRelease == null && release != null) {
            delay(viewModel.reminderDelayMillis(release))
            activeRelease = release
            sheetState.show()
        }
    }
    val sheetCheck = activeRelease?.let { UpdateCheck.Available(it) } ?: UpdateCheck.Idle
    AppUpdateSheet(sheetState, sheetCheck, viewModel) { activeRelease = null }
}

@Composable
internal fun AppUpdateSheet(
    state: MochiSheetState,
    check: UpdateCheck,
    viewModel: AppUpdateViewModel,
    onDismiss: () -> Unit = {},
) {
    var visibleRelease by rememberSaveable(state, stateSaver = AppReleaseSaver) { mutableStateOf<AppRelease?>(null) }
    LaunchedEffect(state.isVisible, check) {
        if (state.isVisible) visibleRelease = (check as? UpdateCheck.Available)?.release
    }
    MochiSheet(
        state = state,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        onDismiss = {
            visibleRelease?.let(viewModel::remindLater)
            visibleRelease = null
            onDismiss()
        },
    ) {
        Crossfade(
            targetState = if (check == UpdateCheck.Idle) UpdateCheck.Checking else check,
            modifier = Modifier.fillMaxSize(),
            label = "Update check",
        ) { status ->
            if (status is UpdateCheck.Available) {
                UpdateDetails(status.release, state, viewModel)
            } else {
                UpdateCheckDetails(
                    check = status,
                    onClose = state::hide,
                    onRetry = { viewModel.checkForUpdate(force = true) },
                )
            }
        }
    }
}

@Composable
private fun UpdateCheckDetails(
    check: UpdateCheck,
    onClose: () -> Unit,
    onRetry: () -> Unit,
) {
    val (title, description) = when (check) {
        UpdateCheck.Current -> R.string.app_update_current to null
        UpdateCheck.MissingApk -> R.string.app_update_unavailable to R.string.app_update_missing_apk
        UpdateCheck.Failed -> R.string.app_update_check_error_title to R.string.app_update_check_error
        else -> R.string.app_update_checking to R.string.app_update_checking_source
    }
    val canRetry = check == UpdateCheck.Failed || check == UpdateCheck.MissingApk
    UpdateSheetLayout(
        body = { versionSize ->
            UpdateVersion(BuildConfig.VERSION_NAME, R.string.app_update_installed_label, versionSize)
            Column(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                if (description != null) {
                    Text(
                        text = stringResource(description),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (check == UpdateCheck.Checking) {
                    LinearProgressIndicator(modifier = Modifier.width(96.dp).padding(top = 8.dp))
                }
            }
        },
    ) {
        if (canRetry) {
            MochiButton(onClick = onRetry, modifier = Modifier.fillMaxWidth(), minHeight = 56.dp) {
                Text(stringResource(R.string.app_update_retry), color = MochiContentColor.current)
            }
        }
        MochiButton(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth(),
            minHeight = if (canRetry) 44.dp else 56.dp,
            style = if (canRetry) MochiButtonStyle.Text else MochiButtonStyle.Filled,
        ) {
            Text(stringResource(R.string.button_close), color = MochiContentColor.current)
        }
    }
}

private sealed interface InstallStep {
    data object Idle : InstallStep
    data object Downloading : InstallStep
    data object Confirming : InstallStep
    data class Ready(val apk: File) : InstallStep
    data class NeedsPermission(val apk: File) : InstallStep
    data class Error(@StringRes val message: Int) : InstallStep
}

private val AppReleaseSaver: Saver<AppRelease?, Any> = Saver(
    save = { release ->
        if (release == null) {
            false
        } else {
            arrayListOf(
                release.versionCode.toString(),
                release.tag,
                release.size.toString(),
                release.sha256,
                release.downloadUrl.toString(),
                release.notesHtml.orEmpty(),
            )
        }
    },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        val list = saved as? List<String> ?: return@Saver null
        if (list.size < 6) return@Saver null
        val versionCode = list[0].toIntOrNull() ?: return@Saver null
        val size = list[2].toLongOrNull() ?: return@Saver null
        val url = list[4].toHttpUrlOrNull() ?: return@Saver null
        AppRelease(
            versionCode = versionCode,
            tag = list[1],
            size = size,
            sha256 = list[3],
            downloadUrl = url,
            notesHtml = list[5].takeIf { it.isNotEmpty() },
        )
    },
)

private val InstallStepSaver: Saver<InstallStep, List<String>> = Saver(
    save = { step ->
        when (step) {
            InstallStep.Idle, InstallStep.Downloading, InstallStep.Confirming -> listOf("idle")
            is InstallStep.Ready -> listOf("ready", step.apk.absolutePath)
            is InstallStep.NeedsPermission -> listOf("needs_permission", step.apk.absolutePath)
            is InstallStep.Error -> listOf("error", step.message.toString())
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "ready" -> saved.getOrNull(1)?.let(::File)?.takeIf(File::isFile)?.let(InstallStep::Ready)
                ?: InstallStep.Idle
            "needs_permission" -> saved.getOrNull(1)?.let(::File)?.takeIf(File::isFile)
                ?.let(InstallStep::NeedsPermission)
                ?: InstallStep.Idle
            "error" -> saved.getOrNull(1)?.toIntOrNull()?.let(InstallStep::Error)
                ?: InstallStep.Idle
            else -> InstallStep.Idle
        }
    },
)

@Composable
private fun UpdateDetails(
    release: AppRelease,
    sheetState: MochiSheetState,
    viewModel: AppUpdateViewModel,
) {
    val context = LocalContext.current
    val resumed = isUpdateHostResumed()
    val scope = rememberCoroutineScope()
    var step by rememberSaveable(release.sha256, stateSaver = InstallStepSaver) {
        mutableStateOf<InstallStep>(InstallStep.Idle)
    }
    var progress by remember { mutableFloatStateOf(0f) }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        when (result.resultCode) {
            Activity.RESULT_OK -> sheetState.hide()
            Activity.RESULT_CANCELED -> step = InstallStep.Idle
            else -> step = InstallStep.Error(R.string.app_update_install_error)
        }
    }
    val permissionSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val pending = step as? InstallStep.NeedsPermission
        if (pending != null) {
            step = if (context.packageManager.canRequestPackageInstalls()) {
                InstallStep.Ready(pending.apk)
            } else {
                InstallStep.Error(R.string.app_update_permission_error)
            }
        }
    }

    LaunchedEffect(step, resumed, sheetState.isVisible) {
        val ready = step as? InstallStep.Ready ?: return@LaunchedEffect
        if (!resumed || !sheetState.isVisible) return@LaunchedEffect
        try {
            val updatesDir = File(context.cacheDir, "app_updates").canonicalFile
            val apkFile = ready.apk.canonicalFile
            val updatesPrefix = if (updatesDir.path.endsWith(File.separator)) updatesDir.path else updatesDir.path + File.separator
            if (!apkFile.isFile || !apkFile.path.startsWith(updatesPrefix)) {
                step = InstallStep.Idle
                return@LaunchedEffect
            }
            viewModel.verifyCachedApk(apkFile, release)
            if (context.packageManager.canRequestPackageInstalls()) {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                step = InstallStep.Confirming
                installer.launch(installIntent(uri))
            } else {
                step = InstallStep.NeedsPermission(apkFile)
                permissionSettings.launch(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                )
            }
        } catch (_: InvalidUpdateApk) {
            step = InstallStep.Error(R.string.app_update_install_error)
        } catch (_: IOException) {
            step = InstallStep.Error(R.string.app_update_install_error)
        } catch (_: ActivityNotFoundException) {
            step = InstallStep.Error(R.string.app_update_install_error)
        } catch (_: SecurityException) {
            step = InstallStep.Error(R.string.app_update_install_error)
        } catch (_: IllegalArgumentException) {
            step = InstallStep.Error(R.string.app_update_install_error)
        }
    }

    val notes = remember(release.notesHtml) { release.notesHtml?.let { AnnotatedString.fromHtml(it) } }
    UpdateSheetLayout(
        body = { versionSize ->
            UpdateVersion(release.tag.removePrefix("v"), R.string.app_update_available_title, versionSize)
            if (notes != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_update_release_notes),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.app_update_available_description),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        },
    ) {
        val colors = MaterialTheme.colorScheme
        Text(
            text = stringResource(R.string.app_update_download_details, Formatter.formatFileSize(context, release.size)),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        when (val currentStep = step) {
            InstallStep.Downloading -> LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
            )
            is InstallStep.Error -> Text(
                text = stringResource(currentStep.message),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            else -> Unit
        }
        MochiButton(
            modifier = Modifier.fillMaxWidth(),
            minHeight = 56.dp,
            enabled = step is InstallStep.Idle || step is InstallStep.Error,
            onClick = {
                progress = 0f
                step = InstallStep.Downloading
                scope.launch {
                    try {
                        val apk = viewModel.download(release) { progress = it }
                        step = InstallStep.Ready(apk)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: InvalidUpdateApk) {
                        step = InstallStep.Error(R.string.app_update_invalid_apk)
                    } catch (_: IOException) {
                        step = InstallStep.Error(R.string.app_update_download_error)
                    } catch (_: Exception) {
                        step = InstallStep.Error(R.string.app_update_download_error)
                    }
                }
            },
        ) {
            val label = when (step) {
                InstallStep.Downloading ->
                    if (progress < 1f) R.string.app_update_downloading else R.string.app_update_preparing
                InstallStep.Idle -> R.string.app_update_install
                is InstallStep.Error -> R.string.app_update_retry
                else -> R.string.app_update_preparing
            }
            Icon(Icons.Rounded.Download, contentDescription = null, tint = MochiContentColor.current)
            Text(stringResource(label), color = MochiContentColor.current)
        }
        MochiButton(
            modifier = Modifier.fillMaxWidth(),
            minHeight = 44.dp,
            onClick = sheetState::hide,
            style = MochiButtonStyle.Text,
        ) {
            Text(stringResource(R.string.app_update_remind_later), color = MochiContentColor.current)
        }
    }
}

@Composable
private fun UpdateSheetLayout(
    body: @Composable ColumnScope.(versionSize: TextUnit) -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(0f to colors.primaryContainer.copy(alpha = 0.55f), 0.82f to Color.Transparent)
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            val viewportHeight = maxHeight
            val compact = viewportHeight < 320.dp
            Column(
                modifier = Modifier
                    .widthIn(max = 528.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = viewportHeight)
                    .padding(start = 26.dp, end = 26.dp, top = 28.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    if (compact) 18.dp else 32.dp,
                    Alignment.CenterVertically,
                ),
            ) {
                body(if (compact) 80.sp else 126.sp)
            }
        }
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
        Column(
            modifier = Modifier
                .widthIn(max = 528.dp)
                .fillMaxWidth()
                .padding(horizontal = 26.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = footer,
        )
    }
}

@Composable
private fun UpdateVersion(version: String, @StringRes label: Int, size: TextUnit) {
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        MochiText(
            text = version,
            color = colors.primary,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = size,
                lineHeight = 1.06.em,
                letterSpacing = (-0.055).em,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
            ),
            maxLines = 2,
            minFontScale = 0.3f,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun isUpdateHostResumed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    return state.isAtLeast(Lifecycle.State.RESUMED)
}

private fun installIntent(apk: Uri) = Intent(Intent.ACTION_VIEW)
    .setDataAndType(apk, "application/vnd.android.package-archive")
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
