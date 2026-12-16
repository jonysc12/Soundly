package com.soundly.inicio.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.repository.FontMode
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.getTypographyForMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.utils.rememberMochiHaptics
import java.io.File
import java.io.FileOutputStream

@Composable
fun FontSelectionScreen(
    currentFont: FontMode,
    onFontSelected: (FontMode) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onCustomFontImported: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptics = rememberMochiHaptics()
    val flowStep = LocalInicioFlowStep.current
    val showBack = flowStep == null || flowStep.canGoBack

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val success = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        val fontDir = File(context.filesDir, "fonts")
                        if (!fontDir.exists()) fontDir.mkdirs()

                        val customFontFile = File(fontDir, "custom_font.ttf")
                        FileOutputStream(customFontFile).use { outputStream ->
                            inputStream.copyTo(outputStream)
                        }
                        true
                    } ?: false
                }.getOrDefault(false)

                withContext(Dispatchers.Main) {
                    if (success) {
                        haptics.confirm()
                        Toast.makeText(context, context.getString(R.string.font_import_success), Toast.LENGTH_SHORT).show()
                        if (onCustomFontImported != null) {
                            onCustomFontImported()
                        } else {
                            if (currentFont == FontMode.CUSTOM) {
                                onFontSelected(FontMode.SYSTEM)
                            }
                            onFontSelected(FontMode.CUSTOM)
                        }
                    } else {
                        Toast.makeText(context, context.getString(R.string.font_import_error), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = "",
            onBack = onBack,
            showBackButton = showBack,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                InicioHeroHeader(
                    icon = Icons.Rounded.TextFields,
                    title = stringResource(R.string.interface_section_font),
                    subtitle = stringResource(R.string.font_hero_subtitle),
                    bounceKey = currentFont,
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.font_section_default),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .inicioStaggeredEnter(0)
                        .padding(horizontal = 28.dp, vertical = 8.dp),
                )

                FontRadioCard(
                    title = stringResource(R.string.interface_font_soundly),
                    description = stringResource(R.string.font_soundly_desc),
                    previewMode = FontMode.SOUNDLY,
                    selected = currentFont == FontMode.SOUNDLY,
                    modifier = Modifier.inicioStaggeredEnter(1),
                    onClick = {
                        haptics.tick()
                        onFontSelected(FontMode.SOUNDLY)
                    },
                )

                FontRadioCard(
                    title = stringResource(R.string.interface_font_nunito),
                    description = stringResource(R.string.font_nunito_desc),
                    previewMode = FontMode.NUNITO,
                    selected = currentFont == FontMode.NUNITO,
                    modifier = Modifier.inicioStaggeredEnter(2),
                    onClick = {
                        haptics.tick()
                        onFontSelected(FontMode.NUNITO)
                    },
                )

                FontRadioCard(
                    title = stringResource(R.string.interface_font_system),
                    description = stringResource(R.string.font_system_desc),
                    previewMode = FontMode.SYSTEM,
                    selected = currentFont == FontMode.SYSTEM,
                    modifier = Modifier.inicioStaggeredEnter(3),
                    onClick = {
                        haptics.tick()
                        onFontSelected(FontMode.SYSTEM)
                    },
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.font_section_advanced),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .inicioStaggeredEnter(4)
                        .padding(horizontal = 28.dp, vertical = 8.dp),
                )

                Surface(
                    onClick = {
                        haptics.tick()
                        filePickerLauncher.launch("font/*")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .inicioStaggeredEnter(5)
                        .mochiPressDeform(scale = 0.98f),
                    shape = InicioHeroCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudUpload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.interface_font_import),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.font_import_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }

                AnimatedVisibility(
                    visible = currentFont == FontMode.CUSTOM,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    FontRadioCard(
                        title = stringResource(R.string.font_custom_active_title),
                        description = stringResource(R.string.font_custom_active_desc),
                        previewMode = FontMode.CUSTOM,
                        selected = true,
                        onClick = {},
                    )
                }

                Spacer(modifier = Modifier.height(140.dp))
            }
        }

        InicioContinueButton(
            onClick = onContinue,
            contentDescription = stringResource(R.string.onboarding_continue_button),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 28.dp),
        )
    }
}

@Composable
private fun FontRadioCard(
    title: String,
    description: String,
    previewMode: FontMode,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val previewTypography = remember(context, previewMode) {
        getTypographyForMode(context, previewMode)
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.98f),
        shape = InicioCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = previewTypography.titleMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = previewTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            MochiSelectionCheck(selected)
        }
    }
}
