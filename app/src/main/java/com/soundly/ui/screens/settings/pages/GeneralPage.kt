package com.soundly.ui.screens.settings.pages

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ui.feice.mochi.navigation.rememberMochiNavSettled
import com.soundly.BuildConfig
import com.soundly.R
import com.soundly.feature.update.AppUpdateSheet
import com.soundly.feature.update.AppUpdateViewModel
import com.soundly.feature.update.UpdateCheck
import com.soundly.feature.update.rememberAppUpdateSheetState
import com.soundly.ui.components.AboutMochiSheet
import com.soundly.ui.components.AboutProfileCache
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBadgedBox
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.shape.MochiCapsule

@Composable
fun GeneralPage(
    onBack: () -> Unit,
    onLanguageClick: () -> Unit = {},
    viewModel: GeneralViewModel = hiltViewModel(),
    onSoundCloudClick: () -> Unit = {},
    onAppModeClick: () -> Unit = {},
    appModeDescription: String? = null,
) {
    val selectedLanguageCode by viewModel.selectedLanguageCode.collectAsStateWithLifecycle()
    val maxPerformance by viewModel.maxPerformance.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val updateViewModel: AppUpdateViewModel = hiltViewModel()
    val updateCheck by updateViewModel.check.collectAsStateWithLifecycle()
    val updateSheetState = rememberAppUpdateSheetState()
    var showBatteryStep by remember { mutableStateOf(false) }
    var showConfirmStep by remember { mutableStateOf(false) }
    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        showConfirmStep = true
    }

    val navSettled by rememberMochiNavSettled()
    LaunchedEffect(context, navSettled) {
        if (!navSettled) return@LaunchedEffect
        updateViewModel.checkForUpdate(force = false)
        runCatching { AboutProfileCache.warmUp(context) }
    }

    val availableUpdateVersion = (updateCheck as? UpdateCheck.Available)?.release?.tag

    Box(Modifier.fillMaxSize()) {
        GeneralPageContent(
            selectedLanguageCode = selectedLanguageCode,
            maxPerformance = maxPerformance,
            availableUpdateVersion = availableUpdateVersion,
            onBack = onBack,
            onLanguageClick = onLanguageClick,
            onSoundCloudClick = onSoundCloudClick,
            onAppModeClick = onAppModeClick,
            appModeDescription = appModeDescription,
            onMaxPerformanceChange = { enabled ->
                if (enabled) showBatteryStep = true
                else viewModel.setMaxPerformance(false)
            },
            onCheckForUpdates = {
                // Siempre se pregunta a GitHub: la que se encontró hace horas puede no ser ya la última.
                updateViewModel.checkForUpdate(force = true)
                updateSheetState.show()
            },
        )
    }
    AppUpdateSheet(updateSheetState, updateCheck, updateViewModel)

    MochiDialog(
        visible = showBatteryStep,
        onDismissRequest = { showBatteryStep = false },
        title = stringResource(R.string.max_performance_before_title),
        message = stringResource(R.string.max_performance_before_body),
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.max_performance_open_battery),
                role = MochiDialogActionRole.Primary,
                onClick = {
                    showBatteryStep = false
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    val settingsIntent = intent.takeIf {
                        it.resolveActivity(context.packageManager) != null
                    } ?: Intent(Settings.ACTION_SETTINGS)
                    batterySettingsLauncher.launch(settingsIntent)
                },
            ),
            MochiDialogAction(
                label = stringResource(R.string.audio_vocal_removal_not_yet),
                role = MochiDialogActionRole.Cancel,
                onClick = { showBatteryStep = false },
            ),
        ),
    )
    MochiDialog(
        visible = showConfirmStep,
        onDismissRequest = { showConfirmStep = false },
        title = stringResource(R.string.max_performance_confirm_title),
        message = stringResource(R.string.max_performance_confirm_body),
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.audio_vocal_removal_enable),
                role = MochiDialogActionRole.Primary,
                onClick = {
                    showConfirmStep = false
                    viewModel.setMaxPerformance(true)
                },
            ),
            MochiDialogAction(
                label = stringResource(R.string.audio_vocal_removal_not_yet),
                role = MochiDialogActionRole.Cancel,
                onClick = { showConfirmStep = false },
            ),
        ),
    )
}

@Composable
fun GeneralPageContent(
    selectedLanguageCode: String?,
    onBack: () -> Unit,
    onLanguageClick: () -> Unit,
    maxPerformance: Boolean = false,
    availableUpdateVersion: String? = null,
    onMaxPerformanceChange: (Boolean) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onSoundCloudClick: () -> Unit = {},
    onAppModeClick: () -> Unit = {},
    appModeDescription: String? = null,
) {
    val aboutSheetState = rememberMochiSheetState(
        detents = listOf(MochiSheetDetent.Large)
    )
    val systemLabel = stringResource(R.string.language_selection_system)
    val languageName = remember(selectedLanguageCode, systemLabel) {
        when (selectedLanguageCode) {
            "en" -> "English"
            "es" -> "Español"
            "zh-CN" -> "简体中文"
            "in" -> "Bahasa Indonesia"
            "de" -> "Deutsch"
            "pt-BR" -> "Português (Brasil)"
            "ru" -> "Русский"
            else -> systemLabel
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        SettingsLayout(title = stringResource(R.string.settings_general_title), onBack = onBack) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                SettingsGroup(title = stringResource(R.string.interface_section_universal)) {
                    MochiListRow(
                        title = stringResource(R.string.app_mode_screen_title),
                        subtitle = appModeDescription ?: stringResource(R.string.app_mode_screen_subtitle),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        chevron = true,
                        onClick = onAppModeClick,
                    )
                    MochiListRow(
                        title = stringResource(R.string.max_performance_title),
                        subtitle = stringResource(R.string.max_performance_desc),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        onClick = { onMaxPerformanceChange(!maxPerformance) },
                        trailing = {
                            MochiSwitch(
                                checked = maxPerformance,
                                onCheckedChange = onMaxPerformanceChange,
                            )
                        },
                    )
                    MochiListRow(
                        title = stringResource(R.string.interface_language_title),
                        subtitle = languageName,
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        chevron = true,
                        onClick = onLanguageClick,
                    )
                    // Desde Android 12 solo quien usa el teléfono puede dar los enlaces de YouTube a otra app.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val context = LocalContext.current
                        MochiListRow(
                            title = stringResource(R.string.open_links_title),
                            subtitle = stringResource(R.string.open_links_desc),
                            leading = {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            leadingStyle = MochiListLeadingStyle.Symbol,
                            chevron = true,
                            onClick = { context.openLinkSettings() },
                        )
                    }
                }

                SettingsGroup(title = stringResource(R.string.settings_about_title)) {
                    MochiListRow(
                        title = stringResource(R.string.settings_check_updates_title),
                        subtitle = stringResource(R.string.app_update_installed_version, BuildConfig.VERSION_NAME),
                        leading = {
                            MochiBadgedBox(badge = if (availableUpdateVersion != null) "" else null) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        status = if (availableUpdateVersion != null) {
                            {
                                Surface(
                                    shape = MochiCapsule,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "${stringResource(R.string.app_update_available_title)} · $availableUpdateVersion",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        chevron = true,
                        onClick = onCheckForUpdates,
                    )
                    MochiListRow(
                        title = stringResource(R.string.settings_about_title),
                        subtitle = stringResource(R.string.settings_about_desc),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        chevron = true,
                        onClick = { aboutSheetState.show() },
                    )
                }
            }
        }
    }

    AboutMochiSheet(state = aboutSheetState)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun Context.openLinkSettings() {
    val app = Uri.fromParts("package", packageName, null)
    runCatching { startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, app)) }
        .recoverCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
}

@Composable
internal fun SettingsGroup(
    title: String,
    footer: String? = null,
    content: @Composable () -> Unit
) {
    MochiListSection(
        header = title,
        footer = footer,
        colors = MochiListDefaults.colors(container = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.mochiPressDeform(scale = 0.98f),
        content = content,
    )
}

@Preview(showBackground = true)
@Composable
fun GeneralPagePreview() {
    SoundlyTheme {
        GeneralPageContent(
            selectedLanguageCode = "es",
            onBack = {},
            onLanguageClick = {}
        )
    }
}
