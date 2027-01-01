package com.soundly.ui.componentes

import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soundly.R
import java.util.Date
import java.util.Locale
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiAlign
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDropdown
import ui.feice.mochi.basic.MochiDropdownColors
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.picker.MochiDurationPicker
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.theme.MochiTheme

private val SleepPresetsMinutes = listOf(10, 15, 20, 30, 45, 60, 90, 120)
private const val DEFAULT_SLEEP_MINUTES = 30
private const val MAX_SLEEP_HOURS = 12

/**
 * Temporizador de apagado. [endsAtMs] está en la base de `SystemClock.elapsedRealtime()`; la cuenta
 * atrás se calcula aquí para no despertar el estado del reproductor cada segundo.
 */
@Composable
internal fun SleepTimerSheet(
    endsAtMs: Long?,
    durationMs: Long,
    onSelect: (minutes: Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var selectedSeconds by rememberSaveable { mutableLongStateOf(DEFAULT_SLEEP_MINUTES * 60L) }

    SoundlyMochiSheet(
        title = stringResource(R.string.menu_sleep_timer),
        onDismissRequest = onDismiss,
    ) {
        AnimatedContent(
            targetState = endsAtMs?.takeUnless { editing },
            contentKey = { it != null },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "sleepTimerContent",
            modifier = Modifier.fillMaxWidth(),
        ) { activeEndsAtMs ->
            if (activeEndsAtMs != null) {
                ActiveSleepTimer(
                    endsAtMs = activeEndsAtMs,
                    durationMs = durationMs,
                    onChange = { editing = true },
                    onCancelTimer = onCancelTimer,
                )
            } else {
                SleepTimerPicker(
                    seconds = selectedSeconds,
                    onSecondsChange = { selectedSeconds = it },
                    onStart = { minutes ->
                        editing = false
                        onSelect(minutes)
                    },
                )
            }
        }
    }
}

@Composable
private fun SleepTimerPicker(
    seconds: Long,
    onSecondsChange: (Long) -> Unit,
    onStart: (minutes: Int) -> Unit,
) {
    val minutes = (seconds / 60L).toInt()
    var presetsOpen by remember { mutableStateOf(false) }
    val presetLabels = SleepPresetsMinutes.map { sleepDurationLabel(it) }
    val presetItems = remember(presetLabels) { presetLabels.map { MochiItem(it) }.toImmutableList() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SheetGutter),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.timer_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            MochiDropdown(
                expanded = presetsOpen,
                onExpandedChange = { presetsOpen = it },
                items = presetItems,
                onItemClick = { index ->
                    SleepPresetsMinutes.getOrNull(index)?.let { onSecondsChange(it * 60L) }
                },
                selectedIndex = SleepPresetsMinutes.indexOf(minutes),
                colors = rememberSoundlyDropdownColors(MaterialTheme.colorScheme.surface),
                behavior = MochiDropdownDefaults.behavior(align = MochiAlign.End, liquidCover = false),
                menuWidth = 184.dp,
                buttonMinHeight = 38.dp,
                buttonPadding = PaddingValues(start = 16.dp, end = 12.dp),
            ) {
                MochiBlurText(
                    text = sleepDurationLabel(minutes),
                    style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                    color = MochiContentColor.current,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = MochiContentColor.current.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        MochiDurationPicker(
            seconds = seconds,
            onSecondsChange = onSecondsChange,
            modifier = Modifier.fillMaxWidth(),
            maxHours = MAX_SLEEP_HOURS,
            showSeconds = false,
            hourLabel = stringResource(R.string.timer_unit_hours),
            minuteLabel = stringResource(R.string.timer_unit_minutes),
        )

        MochiButton(
            onClick = { onStart(minutes) },
            enabled = minutes > 0,
            minHeight = 52.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.timer_start_format, sleepDurationLabel(minutes)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MochiContentColor.current,
            )
        }
    }
}

@Composable
private fun ActiveSleepTimer(
    endsAtMs: Long,
    durationMs: Long,
    onChange: () -> Unit,
    onCancelTimer: () -> Unit,
) {
    val context = LocalContext.current
    val remainingMs by produceState(initialValue = remainingUntil(endsAtMs), endsAtMs) {
        while (true) {
            value = remainingUntil(endsAtMs)
            if (value == 0L) break
            delay(500L)
        }
    }
    val stopsAt = remember(context, endsAtMs) {
        DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + remainingUntil(endsAtMs)))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SheetGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        MochiProgressRing(
            progress = if (durationMs > 0L) (remainingMs.toFloat() / durationMs).coerceIn(0f, 1f) else 1f,
            size = 176.dp,
            strokeWidth = 10.dp,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = formatCountdown(remainingMs),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.timer_stops_at, stopsAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiButton(
                onClick = onChange,
                style = MochiButtonStyle.Tonal,
                minHeight = 52.dp,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.timer_change), color = MochiContentColor.current, maxLines = 1)
            }
            MochiButton(
                onClick = onCancelTimer,
                minHeight = 52.dp,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.timer_turn_off), color = MochiContentColor.current, maxLines = 1)
            }
        }
    }
}

private fun remainingUntil(endsAtMs: Long): Long =
    (endsAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

internal fun formatCountdown(ms: Long): String {
    // Hacia arriba: recién iniciado muestra el tiempo completo y llega a cero justo al apagarse.
    val total = (ms + 999L) / 1_000L
    val hours = total / 3_600L
    val minutes = (total % 3_600L) / 60L
    val seconds = total % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%02d:%02d".format(Locale.ROOT, minutes, seconds)
    }
}

@Composable
private fun sleepDurationLabel(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> stringResource(R.string.timer_min_label, rest)
        rest == 0 -> stringResource(R.string.timer_hours_label, hours)
        else -> stringResource(R.string.timer_hours_minutes_label, hours, rest)
    }
}

/** Colores del popup de Mochi sobre [surfaceColor], también legibles con temas monocromos. */
@Composable
internal fun rememberSoundlyDropdownColors(surfaceColor: Color): MochiDropdownColors {
    val cs = MochiTheme.colorScheme
    val isMonoTonal = cs.secondaryContainer == cs.surface || cs.secondaryContainer == cs.background
    val buttonColor = remember(cs, surfaceColor, isMonoTonal) {
        if (isMonoTonal) {
            cs.onSurface.copy(alpha = if (cs.isDark) 0.14f else 0.085f).compositeOver(surfaceColor)
        } else {
            cs.secondaryContainer.compositeOver(surfaceColor)
        }
    }
    val buttonContentColor = if (isMonoTonal) cs.onSurface else cs.onSecondaryContainer
    val panelColor = if (cs.isDark) cs.surfaceContainerHigh else Color.White
    val isMonoSelected = cs.tertiaryContainer == cs.surface || cs.tertiaryContainer == cs.background
    val selectedColor = remember(cs, panelColor, isMonoSelected) {
        if (isMonoSelected) {
            cs.onSurface.copy(alpha = if (cs.isDark) 0.12f else 0.08f).compositeOver(panelColor)
        } else {
            cs.tertiaryContainer
        }
    }
    val selectedContentColor = if (isMonoSelected) cs.onSurface else cs.onTertiaryContainer

    return MochiDropdownDefaults.dropdownColors(
        buttonColor = buttonColor,
        buttonContentColor = buttonContentColor,
        panelColor = panelColor,
        panelContentColor = cs.onSurface,
        selectedColor = selectedColor,
        selectedContentColor = selectedContentColor,
    )
}
