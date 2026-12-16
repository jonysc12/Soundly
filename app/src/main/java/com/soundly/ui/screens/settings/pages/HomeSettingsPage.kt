package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.core.*
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.ui.componentes.SoundlyToast
import com.soundly.ui.screens.settings.LocalSettingsRouteTitle
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBarBackdrop
import ui.feice.mochi.effect.mask.mochiScrollEdgeBlur
import ui.feice.mochi.effect.overscroll.MochiScrollDefaults
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.effect.overscroll.rememberMochiOverscrollEffect
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiScrollEdgeDefaults
import ui.feice.mochi.navigation.MochiTitleBar
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.navigation.mochiScrollEdgeFade
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlinx.coroutines.launch

import androidx.compose.ui.res.stringResource
import com.soundly.R

private enum class HomeSettingsModeFilter {
    ALL,
    CLOUD,
    LOCAL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSettingsPage(
    viewModel: HomeSettingsViewModel = hiltViewModel(),
    onBack: () -> Unit
) {
    val sections by viewModel.homeSectionsOrder.collectAsStateWithLifecycle()
    val hiddenSections by viewModel.hiddenSections.collectAsStateWithLifecycle()
    val sectionStyles by viewModel.sectionStyles.collectAsStateWithLifecycle()
    val showSubtitles by viewModel.showSubtitles.collectAsStateWithLifecycle()
    val useLegacyAlbumDesigns by viewModel.useLegacyAlbumDesigns.collectAsStateWithLifecycle()
    val appMode by viewModel.appMode.collectAsStateWithLifecycle()

    var modeFilter by remember { mutableStateOf(HomeSettingsModeFilter.ALL) }
    var editingSection by remember { mutableStateOf<HomeSectionType?>(null) }
    val masterList = remember { mutableStateListOf<HomeSectionType>().apply { addAll(sections) } }
    val visibleList = remember { mutableStateListOf<HomeSectionType>() }

    var showToast by remember { mutableStateOf(false) }

    LaunchedEffect(sections) {
        if (masterList.toList() != sections) {
            masterList.clear()
            masterList.addAll(sections)
        }
    }

    LaunchedEffect(sections, masterList.toList(), modeFilter) {
        val filtered = masterList.filter { section ->
            when (modeFilter) {
                HomeSettingsModeFilter.ALL -> true
                HomeSettingsModeFilter.CLOUD -> section.supportsCloud
                HomeSettingsModeFilter.LOCAL -> section.supportsLocal
            }
        }
        if (visibleList.toList() != filtered) {
            visibleList.clear()
            visibleList.addAll(filtered)
        }
    }

    val background = MaterialTheme.colorScheme.background
    val haptics = rememberMochiHaptics()
    val routeTitle = LocalSettingsRouteTitle.current
    val lazyListState = rememberLazyListState()
    val overscroll = rememberMochiOverscrollEffect()
    val density = LocalDensity.current
    val barBottom = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + MochiTitleBarDefaults.Height
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barBackdrop = rememberMochiBarBackdrop(background = background)
    val scrollProgress = MochiScrollEdgeDefaults.progress(lazyListState, extent = 8.dp)
    val previewCloudContext = when (modeFilter) {
        HomeSettingsModeFilter.CLOUD -> true
        HomeSettingsModeFilter.LOCAL -> false
        HomeSettingsModeFilter.ALL -> appMode == AppMode.ONLINE
    }

    ProvideMochiOverscroll {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
        ) {
            CompositionLocalProvider(LocalMochiBackdrop provides (barBackdrop ?: LocalMochiBackdrop.current)) {
                ReorderableHomeSections(
                    items = visibleList,
                    hiddenSections = hiddenSections,
                    sectionStyles = sectionStyles,
                    isCloudContext = previewCloudContext,
                    onOrderChanged = { reorderedVisible ->
                        val visibleSet = reorderedVisible.toHashSet()
                        val slots = ArrayList<Int>(reorderedVisible.size)
                        masterList.forEachIndexed { idx, s ->
                            if (s in visibleSet) slots.add(idx)
                        }
                        if (slots.size == reorderedVisible.size) {
                            val updated = masterList.toMutableList()
                            slots.forEachIndexed { i, slotIdx ->
                                updated[slotIdx] = reorderedVisible[i]
                            }
                            masterList.clear()
                            masterList.addAll(updated)
                            viewModel.updateOrder(updated)
                        }
                    },
                    onSectionTap = { section ->
                        haptics.tick()
                        editingSection = section
                    },
                    onToggleVisibility = { section, visible ->
                        haptics.tick()
                        viewModel.setSectionVisible(section, visible)
                    },
                    lazyListState = lazyListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .mochiBackdropSource(barBackdrop)
                        .mochiScrollEdgeBlur(barBottom, scrollProgress),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = barBottom + 16.dp,
                        bottom = navBottom + 96.dp,
                    ),
                    overscrollEffect = overscroll,
                    flingBehavior = MochiScrollDefaults.flingBehavior(),
                    autoScrollTopOffsetPx = with(density) { (barBottom + 32.dp).toPx() },
                    headerContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.home_settings_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            HomeToggleSwitchRow(
                                title = stringResource(R.string.home_settings_subtitles_title),
                                description = stringResource(R.string.home_settings_subtitles_desc),
                                checked = showSubtitles,
                                onCheckedChange = { viewModel.updateShowSubtitles(it) }
                            )

                            HomeToggleSwitchRow(
                                title = stringResource(R.string.home_settings_legacy_albums_title),
                                description = stringResource(R.string.home_settings_legacy_albums_desc),
                                checked = useLegacyAlbumDesigns,
                                onCheckedChange = { viewModel.updateUseLegacyAlbumDesigns(it) }
                            )

                            HomeModeSegmentedBar(
                                selected = modeFilter,
                                activeAppMode = appMode,
                                onSelect = {
                                    haptics.tick()
                                    modeFilter = it
                                },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            Text(
                                text = "Mantén presionado para ordenar. Toca una sección para cambiar su estilo o visibilidad.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    },
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .mochiScrollEdgeFade(background, bottom = true)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    MochiButton(
                        onClick = {
                            val defaultOrder = HomeSectionType.entries.toList()
                            masterList.clear()
                            masterList.addAll(defaultOrder)
                            viewModel.resetDefaults()
                            showToast = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        style = MochiButtonStyle.Filled,
                        cornerRadius = 18.dp,
                        minHeight = 52.dp,
                        colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled).copy(
                            container = MaterialTheme.colorScheme.primary,
                            content = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.home_settings_restore_button),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                MochiTitleBar(
                    title = stringResource(R.string.interface_customize_home_title),
                    navigationIcon = {
                        MochiBackButton(
                            history = routeTitle,
                            onClick = {
                                haptics.tick()
                                onBack()
                            },
                        )
                    },
                    background = background,
                    backgroundProgress = scrollProgress,
                    backdrop = barBackdrop,
                )
            }
        }
    }

    editingSection?.let { targetSection ->
        HomeSectionCustomizeSheet(
            section = targetSection,
            isHidden = targetSection in hiddenSections,
            selectedStyle = sectionStyles[targetSection] ?: HomeSectionStyle.DEFAULT,
            isCloudContext = previewCloudContext,
            onDismiss = { editingSection = null },
            onToggleVisibility = { visible -> viewModel.setSectionVisible(targetSection, visible) },
            onSelectStyle = { style -> viewModel.updateSectionStyle(targetSection, style) },
        )
    }

    SoundlyToast(
        message = stringResource(R.string.home_settings_restore_toast),
        isVisible = showToast,
        onDismiss = { showToast = false }
    )
}

@Composable
private fun HomeModeSegmentedBar(
    selected: HomeSettingsModeFilter,
    activeAppMode: AppMode,
    onSelect: (HomeSettingsModeFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        HomeSettingsModeFilter.ALL to stringResource(R.string.home_settings_mode_all),
        HomeSettingsModeFilter.CLOUD to stringResource(R.string.home_settings_mode_cloud),
        HomeSettingsModeFilter.LOCAL to stringResource(R.string.home_settings_mode_local),
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (filter, label) ->
            val isSelected = selected == filter
            val isActiveMode = (filter == HomeSettingsModeFilter.CLOUD && activeAppMode == AppMode.ONLINE) ||
                (filter == HomeSettingsModeFilter.LOCAL && activeAppMode == AppMode.OFFLINE)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.surface
                        else Color.Transparent
                    )
                    .clickable { onSelect(filter) }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isActiveMode) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isSelected) 0.9f else 0.45f))
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeSectionCustomizeSheet(
    section: HomeSectionType,
    isHidden: Boolean,
    selectedStyle: HomeSectionStyle,
    isCloudContext: Boolean,
    onDismiss: () -> Unit,
    onToggleVisibility: (Boolean) -> Unit,
    onSelectStyle: (HomeSectionStyle) -> Unit,
) {
    val availability = when {
        section.supportsCloud && section.supportsLocal -> "Visible en modos Cloud y Local"
        section.supportsCloud -> "Exclusiva de Soundly Cloud"
        else -> "Exclusiva del modo Local"
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(section.titleRes),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = availability,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.home_settings_visibility_show),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                MochiSwitch(
                    checked = !isHidden,
                    onCheckedChange = { show -> onToggleVisibility(show) }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(14.dp)
            ) {
                HomeSectionSkeleton(
                    type = section,
                    style = selectedStyle,
                    isCloudContext = isCloudContext
                )
            }

            if (section.supportedStyles.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.home_settings_style_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        section.supportedStyles.forEachIndexed { idx, styleOption ->
                            val selected = selectedStyle == styleOption
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectStyle(styleOption) }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(styleOption.labelRes),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (idx < section.supportedStyles.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeToggleSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ReorderableHomeSections(
    items: SnapshotStateList<HomeSectionType>,
    hiddenSections: Set<HomeSectionType> = emptySet(),
    sectionStyles: Map<HomeSectionType, HomeSectionStyle> = emptyMap(),
    isCloudContext: Boolean = false,
    onOrderChanged: (List<HomeSectionType>) -> Unit,
    onSectionTap: (HomeSectionType) -> Unit = {},
    onToggleVisibility: (HomeSectionType, Boolean) -> Unit = { _, _ -> },
    lazyListState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = 16.dp),
    overscrollEffect: OverscrollEffect? = null,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    autoScrollTopOffsetPx: Float = 100f,
    headerContent: (@Composable () -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val headerCount = if (headerContent != null) 1 else 0

    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    val dragOffsetYState = remember { mutableFloatStateOf(0f) }

    val releaseAnimatable = remember { Animatable(0f) }
    var isReleasing by remember { mutableStateOf(false) }

    val itemPositions = remember { HashMap<String, Float>() }
    val itemHeights = remember { HashMap<String, Float>() }

    LaunchedEffect(draggingIndex, headerCount, autoScrollTopOffsetPx) {
        draggingIndex ?: return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val activeIdx = draggingIndex ?: break
            val layoutInfo = lazyListState.layoutInfo
            val draggingItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx + headerCount }
            if (draggingItem != null) {
                val viewPortHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
                val itemTop = draggingItem.offset + dragOffsetYState.floatValue
                val itemBottom = itemTop + draggingItem.size

                val bottomThreshold = 100f
                if (itemTop < autoScrollTopOffsetPx) {
                    val scrollAmount = (autoScrollTopOffsetPx - itemTop) / 5f
                    lazyListState.scrollBy(-scrollAmount)
                } else if (itemBottom > viewPortHeight - bottomThreshold) {
                    val scrollAmount = (itemBottom - (viewPortHeight - bottomThreshold)) / 5f
                    lazyListState.scrollBy(scrollAmount)
                }
            }
        }
    }

    LazyColumn(
        state = lazyListState,
        modifier = modifier
            .fillMaxSize()
            .pointerInput(items) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val visibleKeys = lazyListState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key }
                        val sectionName = itemPositions.entries.firstOrNull { entry ->
                            if (entry.key !in visibleKeys) return@firstOrNull false
                            val pos = entry.value
                            val height = itemHeights[entry.key] ?: 0f
                            offset.y >= pos && offset.y <= pos + height
                        }?.key
                        draggingIndex = items.indexOfFirst { it.name == sectionName }.takeIf { it != -1 }
                        dragOffsetYState.floatValue = 0f
                        isReleasing = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val currentIdx = draggingIndex ?: return@detectDragGesturesAfterLongPress
                        dragOffsetYState.floatValue += dragAmount.y

                        val currentSection = items.getOrNull(currentIdx) ?: return@detectDragGesturesAfterLongPress
                        val currentItemHeight = itemHeights[currentSection.name] ?: 0f
                        val threshold = currentItemHeight * 0.6f

                        if (dragOffsetYState.floatValue > threshold && currentIdx < items.size - 1) {
                            val nextIdx = currentIdx + 1
                            val nextSection = items[nextIdx]
                            val nextItemHeight = itemHeights[nextSection.name] ?: 0f

                            val item = items.removeAt(currentIdx)
                            items.add(nextIdx, item)

                            dragOffsetYState.floatValue -= (nextItemHeight + 8.dp.toPx())
                            draggingIndex = nextIdx
                        } else if (dragOffsetYState.floatValue < -threshold && currentIdx > 0) {
                            val prevIdx = currentIdx - 1
                            val prevSection = items[prevIdx]
                            val prevItemHeight = itemHeights[prevSection.name] ?: 0f

                            val item = items.removeAt(currentIdx)
                            items.add(prevIdx, item)

                            dragOffsetYState.floatValue += (prevItemHeight + 8.dp.toPx())
                            draggingIndex = prevIdx
                        }
                    },
                    onDragEnd = {
                        scope.launch {
                            isReleasing = true
                            releaseAnimatable.snapTo(dragOffsetYState.floatValue)
                            releaseAnimatable.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )
                            onOrderChanged(items.toList())
                            draggingIndex = null
                            dragOffsetYState.floatValue = 0f
                            isReleasing = false
                        }
                    },
                    onDragCancel = {
                        draggingIndex = null
                        dragOffsetYState.floatValue = 0f
                    }
                )
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = contentPadding,
        overscrollEffect = overscrollEffect,
        flingBehavior = flingBehavior,
    ) {
        if (headerContent != null) {
            item(key = "home_settings_header") {
                headerContent()
            }
        }
        itemsIndexed(items, key = { _, section -> section.name }) { index, section ->
            val isDragging = draggingIndex == index
            val isHidden = section in hiddenSections
            val activeStyle = sectionStyles[section] ?: HomeSectionStyle.DEFAULT

            val scaleState = animateFloatAsState(
                targetValue = if (isDragging) 1.04f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "scale"
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { layoutNodes ->
                        itemPositions[section.name] = layoutNodes.positionInParent().y
                        itemHeights[section.name] = layoutNodes.size.height.toFloat()
                    }
                    .zIndex(if (isDragging) 2f else 1f)
                    .then(if (isDragging) {
                        Modifier.graphicsLayer {
                            translationY = if (isReleasing) releaseAnimatable.value else dragOffsetYState.floatValue
                        }
                    } else {
                        Modifier.animateItem()
                    })
                    .graphicsLayer {
                        val s = scaleState.value
                        this.scaleX = s
                        this.scaleY = s
                        this.alpha = if (isHidden && !isDragging) 0.48f else 1f
                    }
                    .clip(MaterialTheme.shapes.extraLarge)
                    .clickable(enabled = !isDragging) { onSectionTap(section) },
                shape = MaterialTheme.shapes.extraLarge,
                color = if (isDragging) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(section.titleRes),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        if (section.supportedStyles.size > 1) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(activeStyle.labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (activeStyle != HomeSectionStyle.DEFAULT) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = if (isHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(
                                if (isHidden) R.string.home_settings_visibility_show
                                else R.string.home_settings_visibility_hide
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isHidden) 0.55f else 0.78f),
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable { onToggleVisibility(section, isHidden) }
                                .padding(2.dp)
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    HomeSectionSkeleton(
                        type = section,
                        style = activeStyle,
                        isCloudContext = isCloudContext
                    )
                }
            }
        }
    }
}

@Composable
fun HomeSectionSkeleton(
    type: HomeSectionType,
    style: HomeSectionStyle = HomeSectionStyle.DEFAULT,
    isCloudContext: Boolean = false
) {
    val skeletonColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    val strongSkeleton = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

    val visualPattern = when (style) {
        HomeSectionStyle.CARDS -> "BENTO"
        HomeSectionStyle.LIST -> "LIST"
        HomeSectionStyle.COMPACT -> "COMPACT"
        HomeSectionStyle.CAROUSEL -> "CAROUSEL"
        HomeSectionStyle.GRID -> "GRID"
        HomeSectionStyle.DEFAULT -> when (type) {
            HomeSectionType.USER_PLAYLISTS -> "GRID"
            HomeSectionType.TOP_PICKS -> "TALL_CAROUSEL"
            HomeSectionType.RECENTS -> if (isCloudContext) "BENTO" else "LIST"
            HomeSectionType.DISCOVER_ALBUMS -> "CARDS"
            HomeSectionType.RECENTLY_PLAYED -> "COMPACT"
            HomeSectionType.MONTHLY_RECAP -> "BANNER"
            HomeSectionType.TOP_ARTISTS -> "ARTISTS"
            HomeSectionType.RECENTLY_ADDED -> "CAROUSEL"
            HomeSectionType.RECOMMENDED -> "LIST_2"
            HomeSectionType.CLOUD_RECOMMENDATIONS -> "CARDS"
            HomeSectionType.EXPLORE -> "GRID"
        }
    }

    when (visualPattern) {
        "BENTO" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .width(102.dp)
                        .height(102.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(skeletonColor)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(strongSkeleton))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.width(70.dp).height(7.dp).clip(CircleShape).background(strongSkeleton))
                        Box(Modifier.width(44.dp).height(6.dp).clip(CircleShape).background(skeletonColor))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(2) {
                        Row(
                            modifier = Modifier
                                .width(138.dp)
                                .height(47.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(skeletonColor)
                                .padding(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(strongSkeleton))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.width(64.dp).height(7.dp).clip(CircleShape).background(strongSkeleton))
                                Box(Modifier.width(40.dp).height(6.dp).clip(CircleShape).background(skeletonColor))
                            }
                        }
                    }
                }
            }
        }

        "TALL_CAROUSEL" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(3) {
                    Box(Modifier.width(82.dp).height(106.dp).clip(RoundedCornerShape(14.dp)).background(skeletonColor))
                }
            }
        }

        "CARDS" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.width(176.dp).height(88.dp).clip(RoundedCornerShape(18.dp)).background(skeletonColor))
                Box(Modifier.width(88.dp).height(88.dp).clip(RoundedCornerShape(18.dp)).background(skeletonColor))
            }
        }

        "CAROUSEL" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(skeletonColor))
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(42.dp).height(7.dp).clip(CircleShape).background(skeletonColor))
                    }
                }
            }
        }

        "ARTISTS" -> {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(skeletonColor))
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.width(38.dp).height(7.dp).clip(CircleShape).background(skeletonColor))
                    }
                }
            }
        }

        "GRID" -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) {
                            Row(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(skeletonColor)
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(strongSkeleton))
                                Spacer(Modifier.width(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.width(56.dp).height(7.dp).clip(CircleShape).background(strongSkeleton))
                                    Box(Modifier.width(36.dp).height(6.dp).clip(CircleShape).background(skeletonColor))
                                }
                            }
                        }
                    }
                }
            }
        }

        "COMPACT", "LIST_2" -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(skeletonColor))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.width(116.dp).height(8.dp).clip(CircleShape).background(skeletonColor))
                            Box(Modifier.width(74.dp).height(6.dp).clip(CircleShape).background(skeletonColor))
                        }
                    }
                }
            }
        }

        "BANNER" -> {
            Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(18.dp)).background(skeletonColor))
        }

        else -> {
            Column(
                modifier = Modifier.width(200.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                repeat(4) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(skeletonColor))
                        Spacer(Modifier.width(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.width(96.dp).height(7.dp).clip(CircleShape).background(skeletonColor))
                            Box(Modifier.width(58.dp).height(6.dp).clip(CircleShape).background(skeletonColor))
                        }
                    }
                }
            }
        }
    }
}
