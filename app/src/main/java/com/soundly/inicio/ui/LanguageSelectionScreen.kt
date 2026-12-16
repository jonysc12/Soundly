package com.soundly.inicio.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.soundly.R
import com.soundly.inicio.viewmodel.LanguageSelectionViewModel
import com.soundly.ui.screens.settings.LocalSettingsRouteTitle
import com.soundly.ui.theme.SoundlyTheme
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.utils.rememberMochiHaptics

@Immutable
data class LanguageItem(val name: String, val nativeName: String, val code: String)

@Composable
fun LanguageSelectionScreen(
    onLanguageSelected: () -> Unit,
    onBack: (() -> Unit)? = null,
    viewModel: LanguageSelectionViewModel = hiltViewModel()
) {
    val selectedCodeState by viewModel.selectedLanguageCode.collectAsStateWithLifecycle()
    val selectedCode = selectedCodeState ?: ""

    val systemName = stringResource(R.string.language_selection_system)
    val systemDesc = stringResource(R.string.language_selection_system_desc)

    val baseLanguages = remember(systemName, systemDesc) {
        listOf(
            LanguageItem(systemName, systemDesc, ""),
            LanguageItem("Inglés", "English", "en"),
            LanguageItem("Español", "Español", "es"),
            LanguageItem("Chinese (Simplified)", "简体中文", "zh-CN"),
            LanguageItem("Indonesio", "Bahasa Indonesia", "in"),
            LanguageItem("Alemán", "Deutsch", "de"),
            LanguageItem("Portugués (Brasil)", "Português (Brasil)", "pt-BR"),
            LanguageItem("Ruso", "Русский", "ru")
        )
    }

    val languages = remember(baseLanguages, selectedCode) {
        val current = baseLanguages.find { it.code == selectedCode } ?: baseLanguages[0]
        val rest = baseLanguages.filter { it.code != current.code }
        mutableStateListOf<LanguageItem>().apply {
            add(current)
            addAll(rest)
        }
    }

    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberMochiHaptics()
    val routeTitle = LocalSettingsRouteTitle.current
    val flowStep = LocalInicioFlowStep.current
    val showBack = onBack != null && (flowStep == null || flowStep.canGoBack)

    Box(modifier = Modifier.fillMaxSize()) {
        MochiLazyCompactTitleScaffold(
            title = "",
            background = MaterialTheme.colorScheme.background,
            navigationIcon = if (showBack) {
                {
                    MochiBackButton(
                        history = routeTitle,
                        onClick = {
                            haptics.tick()
                            onBack?.invoke()
                        },
                    )
                }
            } else {
                null
            },
            contentSpacing = 0.dp,
        ) {
            item {
                InicioHeroHeader(
                    icon = Icons.Rounded.Translate,
                    title = stringResource(R.string.language_selection_title),
                    subtitle = stringResource(R.string.language_selection_description),
                    bounceKey = selectedCode,
                )
                Spacer(modifier = Modifier.height(20.dp))
            }

            item {
                LanguageGroupHeader(
                    title = stringResource(R.string.language_selection_select),
                    modifier = Modifier.inicioStaggeredEnter(0),
                )
            }

            val visibleLanguages = if (isExpanded) languages else languages.take(3)

            itemsIndexed(
                items = visibleLanguages,
                key = { _, lang -> lang.code }
            ) { index, lang ->
                LanguageCard(
                    lang = lang,
                    isSelected = selectedCode == lang.code,
                    modifier = Modifier
                        .inicioStaggeredEnter(index + 1)
                        .animateItem(
                            placementSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                    onClick = {
                        haptics.tick()
                        if (selectedCode != lang.code) {
                            moveLanguageToTop(languages, lang)
                            viewModel.selectLanguage(lang.code)
                        }
                    }
                )
            }

            if (languages.size > 3) {
                item(key = "expand_button") {
                    LanguageExpandCollapseCard(
                        isExpanded = isExpanded,
                        onClick = {
                            haptics.tick()
                            isExpanded = !isExpanded
                        },
                        modifier = Modifier
                            .inicioStaggeredEnter(4)
                            .animateItem(),
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(140.dp))
            }
        }

        InicioContinueButton(
            onClick = onLanguageSelected,
            contentDescription = stringResource(R.string.onboarding_continue_button),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 28.dp),
        )
    }
}

@Composable
private fun LanguageGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(horizontal = 28.dp, vertical = 8.dp)
    )
}

@Composable
private fun LanguageCard(
    lang: LanguageItem,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.98f),
        shape = InicioCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .mochiBounce(isSelected)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (lang.code.isEmpty()) Icons.Rounded.SettingsBackupRestore else Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lang.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = lang.nativeName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MochiSelectionCheck(isSelected)
        }
    }
}

@Composable
private fun LanguageExpandCollapseCard(
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.98f),
        shape = InicioCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .mochiBounce(isExpanded)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isExpanded) stringResource(R.string.language_selection_see_less) else stringResource(R.string.language_selection_see_more),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isExpanded) stringResource(R.string.language_selection_see_less_desc) else stringResource(R.string.language_selection_see_more_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun moveLanguageToTop(languages: SnapshotStateList<LanguageItem>, lang: LanguageItem) {
    val index = languages.indexOfFirst { it.code == lang.code }
    if (index > 0) {
        val item = languages.removeAt(index)
        languages.add(0, item)
    }
}

@Preview(showBackground = true)
@Composable
fun LanguageSelectionScreenPreview() {
    SoundlyTheme {
        LanguageSelectionScreen(
            onLanguageSelected = {}
        )
    }
}
