package com.soundly.ui.screens.settings.pages

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.soundly.R
import com.soundly.ui.screens.settings.SettingsLayout
import java.util.Calendar
import kotlin.math.roundToInt
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiLinearGauge
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.chart.MochiBarChart
import ui.feice.mochi.chart.MochiChartPoint
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor

@Composable
fun SafePlaybackPage(
    onBack: () -> Unit,
    viewModel: AudioViewModel
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val limitMinutes = when {
        settings.userAge < 12 -> 60
        settings.userAge < 18 -> 90
        else -> 120
    }
    val estimatedDb by rememberEstimatedDb()

    SettingsLayout(
        title = stringResource(R.string.audio_safe_playback_title),
        onBack = onBack
    ) {
        SettingsPageColumn {
            if (settings.isResting) {
                RestingNotice(endTime = settings.restEndTime, onCancel = viewModel::cancelRest)
            }

            ExposureCard(
                exposureMinutes = settings.dailyExposureMinutes,
                limitMinutes = limitMinutes,
                estimatedDb = estimatedDb,
                warnLoudness = settings.safePlaybackEnabled && settings.dbMonitoringEnabled,
            )

            WeeklyExposureCard(
                weeklyMinutes = settings.weeklyExposureMinutes,
                limitMinutes = limitMinutes,
            )

            SettingsGroup(
                title = stringResource(R.string.safe_playback_section_protection),
                footer = if (settings.safePlaybackEnabled) null else stringResource(R.string.audio_safe_playback_desc),
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.audio_safe_playback_title),
                    icon = Icons.Rounded.HealthAndSafety,
                    checked = settings.safePlaybackEnabled,
                    onCheckedChange = viewModel::toggleSafePlayback,
                )
                // El motor solo consulta estas opciones con la protección activa.
                if (settings.safePlaybackEnabled) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.audio_safe_playback_intelligent_volume),
                        subtitle = stringResource(R.string.audio_safe_playback_intelligent_volume_desc),
                        icon = Icons.Rounded.AutoFixHigh,
                        checked = settings.intelligentVolumeReduction,
                        onCheckedChange = viewModel::toggleIntelligentVolume,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.audio_safe_playback_forced_rest),
                        subtitle = stringResource(R.string.audio_safe_playback_forced_rest_desc),
                        icon = Icons.Rounded.Timer,
                        checked = settings.forcedRestEnabled,
                        onCheckedChange = viewModel::toggleForcedRest,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.audio_safe_playback_db_monitoring),
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        checked = settings.dbMonitoringEnabled,
                        onCheckedChange = viewModel::toggleDbMonitoring,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.audio_safe_playback_ignore_speaker),
                        icon = Icons.Rounded.HearingDisabled,
                        checked = settings.ignoreSpeakerExposure,
                        onCheckedChange = viewModel::toggleIgnoreSpeaker,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.audio_safe_playback_notifications_title),
                        icon = Icons.Rounded.NotificationsActive,
                        checked = settings.safePlaybackNotificationsEnabled,
                        onCheckedChange = viewModel::toggleSafeNotifications,
                    )
                }
            }

            AgeGroup(age = settings.userAge, onAgeChange = viewModel::setUserAge)
        }
    }
}

/** Nivel aproximado a partir del volumen del sistema: 40 dB de base más hasta 50 dB de rango. */
@Composable
private fun rememberEstimatedDb(): State<Float> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    fun read(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return 40f + audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 50f / max
    }
    return produceState(initialValue = read(), audioManager, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = read()
                delay(VOLUME_POLL_MS)
            }
        }
    }
}

@Composable
private fun ExposureCard(
    exposureMinutes: Int,
    limitMinutes: Int,
    estimatedDb: Float,
    warnLoudness: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val fraction = (exposureMinutes.toFloat() / limitMinutes).coerceIn(0f, 1f)
    val remaining = (limitMinutes - exposureMinutes).coerceAtLeast(0)
    val tooLoud = warnLoudness && estimatedDb > LOUD_DB

    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            MochiProgressRing(
                progress = fraction,
                size = 116.dp,
                strokeWidth = 10.dp,
                color = if (fraction > 0.9f) colors.error else colors.primary,
                trackColor = colors.surfaceContainerHighest,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$remaining",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.safe_playback_min_left),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.safe_playback_today),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(R.string.safe_playback_today_progress, exposureMinutes, limitMinutes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        MochiLinearGauge(
            value = estimatedDb,
            range = 40f..90f,
            label = stringResource(R.string.safe_playback_estimated_level),
            valueSuffix = " dB",
            color = if (tooLoud) colors.error else colors.primary,
            trackColor = colors.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(visible = tooLoud) {
            Text(
                text = stringResource(R.string.audio_safe_playback_db_alert),
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
    }
}

@Composable
private fun WeeklyExposureCard(weeklyMinutes: Map<Int, Int>, limitMinutes: Int) {
    val colors = MaterialTheme.colorScheme
    val dayLabels = listOf(
        stringResource(R.string.audio_safe_playback_day_sun),
        stringResource(R.string.audio_safe_playback_day_mon),
        stringResource(R.string.audio_safe_playback_day_tue),
        stringResource(R.string.audio_safe_playback_day_wed),
        stringResource(R.string.audio_safe_playback_day_thu),
        stringResource(R.string.audio_safe_playback_day_fri),
        stringResource(R.string.audio_safe_playback_day_sat)
    )
    // Las claves son Calendar.SUNDAY (1) a Calendar.SATURDAY (7); se empieza según la región.
    val week = remember { Calendar.getInstance().firstDayOfWeek.let { first -> List(7) { (first - 1 + it) % 7 + 1 } } }
    val today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    val average = week.sumOf { weeklyMinutes[it] ?: 0 } / week.size
    val hasData = week.any { (weeklyMinutes[it] ?: 0) > 0 }
    val points = remember(weeklyMinutes, limitMinutes, dayLabels, today, colors) {
        week.map { day ->
            val minutes = weeklyMinutes[day] ?: 0
            MochiChartPoint(
                label = dayLabels[day - 1],
                value = minutes.toFloat(),
                color = when {
                    minutes >= limitMinutes -> colors.error
                    day == today -> colors.primary
                    else -> colors.primary.copy(alpha = 0.38f)
                },
            )
        }.toImmutableList()
    }

    SettingsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.audio_safe_playback_weekly_history),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            if (hasData) {
                Text(
                    text = stringResource(R.string.safe_playback_daily_average, average),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (hasData) {
            val unit = stringResource(R.string.timer_unit_minutes)
            MochiBarChart(
                points = points,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
                color = colors.primary,
                yTickCount = 3,
                valueFormatter = { "${it.roundToInt()} $unit" },
                axisValueFormatter = { "${it.roundToInt()}" },
            )
        } else {
            Text(
                text = stringResource(R.string.safe_playback_no_history),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AgeGroup(age: Int, onAgeChange: (Int) -> Unit) {
    val recommendation = when {
        age < 12 -> stringResource(R.string.audio_safe_playback_recommendation_kids)
        age < 18 -> stringResource(R.string.audio_safe_playback_recommendation_teens)
        else -> stringResource(R.string.audio_safe_playback_recommendation_adults)
    }
    SettingsCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.audio_safe_playback_age_guide),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        MochiSegmentedControl(
            items = persistentListOf(
                stringResource(R.string.safe_playback_age_kids_short),
                stringResource(R.string.safe_playback_age_teens_short),
                stringResource(R.string.safe_playback_age_adults_short),
            ),
            selectedIndex = when {
                age < 12 -> 0
                age < 18 -> 1
                else -> 2
            },
            onSelect = { onAgeChange(RepresentativeAges[it]) },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = recommendation.replace("%%", "%"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RestingNotice(endTime: Long, onCancel: () -> Unit) {
    val remainingMinutes by produceState(initialValue = minutesUntil(endTime), endTime) {
        while (true) {
            value = minutesUntil(endTime)
            delay(5_000L)
        }
    }
    SettingsCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsRowIcon(Icons.Rounded.Timer, tint = MaterialTheme.colorScheme.error)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.audio_safe_playback_resting_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.audio_safe_playback_resting_remaining, remainingMinutes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MochiButton(onClick = onCancel, style = MochiButtonStyle.Tonal, minHeight = 40.dp) {
                Text(stringResource(R.string.button_cancel), color = MochiContentColor.current)
            }
        }
    }
}

private const val VOLUME_POLL_MS = 1_000L
private const val LOUD_DB = 85f

/** Edad que se guarda para cada tramo: menos de 12, de 12 a 17 y adulto. */
private val RepresentativeAges = listOf(10, 15, 25)

private fun minutesUntil(endTime: Long): Long =
    ((endTime - System.currentTimeMillis() + 59_999L) / 60_000L).coerceAtLeast(0L)
