package com.soundly.feature.library.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val SearchMorphSpring = spring<Float>(
    dampingRatio = 0.72f,
    stiffness = Spring.StiffnessMediumLow
)
private val ActionPillShape = RoundedCornerShape(50)
private val PlayPillEnter = fadeIn(tween(200)) + scaleIn(initialScale = 0.9f, animationSpec = tween(280))
private val PlayPillExit = fadeOut(tween(300)) + scaleOut(targetScale = 0.88f, animationSpec = tween(320))
private val SearchPillEnter = fadeIn(tween(280, delayMillis = 60)) + scaleIn(initialScale = 0.93f, animationSpec = tween(320, delayMillis = 60))
private val SearchPillExit = fadeOut(tween(160)) + scaleOut(targetScale = 0.93f, animationSpec = tween(200))

/**
 * Barra de acciones de un detalle (álbum, playlist o carpeta).
 *
 * Lee el progreso animado únicamente en fases de layout y draw (0 recomposiciones por frame).
 */
@Composable
fun DetailActionsRow(
    actionColor: Color,
    isSearchActive: Boolean,
    searchQuery: String,
    searchPlaceholder: String,
    onSearchQueryChange: (String) -> Unit,
    onExitSearch: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isSearchActive) {
        if (!isSearchActive) keyboardController?.hide()
    }

    val rawMorphState: State<Float> = animateFloatAsState(
        targetValue = if (isSearchActive) 1f else 0f,
        animationSpec = SearchMorphSpring,
        label = "searchMorph"
    )

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        content = {
            // 0: Control izquierdo
            SideSlot(rawMorphState = rawMorphState, content = leading)

            // 1: Botón central (Play ⇄ Búsqueda)
            Box(
                modifier = Modifier.graphicsLayer {
                    val raw = rawMorphState.value
                    val overshoot = (raw - 1f).coerceAtLeast(0f) + (-raw).coerceAtLeast(0f)
                    val s = 1f + overshoot * 0.45f
                    scaleX = s
                    scaleY = s
                },
                contentAlignment = Alignment.Center
            ) {
                PillLayers(
                    isSearchActive = isSearchActive,
                    searchQuery = searchQuery,
                    searchPlaceholder = searchPlaceholder,
                    onSearchQueryChange = onSearchQueryChange,
                    onExitSearch = onExitSearch,
                    onPlay = onPlay
                )
            }

            // 2: Control derecho
            SideSlot(rawMorphState = rawMorphState) {
                RoundActionButton(
                    icon = Icons.Default.Shuffle,
                    onClick = onShuffle,
                    color = actionColor
                )
            }
        }
    ) { measurables, constraints ->
        val raw = rawMorphState.value
        val morph = raw.coerceIn(0f, 1f)
        val sideProgress = (1f - morph).coerceIn(0f, 1f)

        val rowWidth = constraints.maxWidth
        val heightPx = 48.dp.roundToPx()
        val idleWidthPx = 128.dp.toPx()
        val expandedWidthPx = (rowWidth - 32.dp.toPx()).coerceAtLeast(140.dp.toPx())
        val pillWidthPx = (idleWidthPx + (expandedWidthPx - idleWidthPx) * morph)
            .roundToInt()
            .coerceIn(0, rowWidth)
        val sideWidthPx = (48.dp.toPx() * sideProgress).roundToInt().coerceAtLeast(0)
        val gapPx = (24.dp.toPx() * sideProgress).roundToInt().coerceAtLeast(0)

        val leftPlaceable = measurables[0].measure(Constraints.fixed(sideWidthPx, heightPx))
        val centerPlaceable = measurables[1].measure(Constraints.fixed(pillWidthPx, heightPx))
        val rightPlaceable = measurables[2].measure(Constraints.fixed(sideWidthPx, heightPx))

        val totalWidth = sideWidthPx + gapPx + pillWidthPx + gapPx + sideWidthPx
        val startX = ((rowWidth - totalWidth) / 2).coerceAtLeast(0)

        layout(rowWidth, heightPx) {
            var x = startX
            leftPlaceable.placeRelative(x, 0)
            x += sideWidthPx + gapPx
            centerPlaceable.placeRelative(x, 0)
            x += pillWidthPx + gapPx
            rightPlaceable.placeRelative(x, 0)
        }
    }
}

@Composable
private fun PillLayers(
    isSearchActive: Boolean,
    searchQuery: String,
    searchPlaceholder: String,
    onSearchQueryChange: (String) -> Unit,
    onExitSearch: () -> Unit,
    onPlay: () -> Unit
) {
    AnimatedVisibility(
        visible = !isSearchActive,
        enter = PlayPillEnter,
        exit = PlayPillExit
    ) {
        PlayPill(onClick = onPlay)
    }

    AnimatedVisibility(
        visible = isSearchActive,
        enter = SearchPillEnter,
        exit = SearchPillExit
    ) {
        DetailSearchPill(
            query = searchQuery,
            placeholder = searchPlaceholder,
            onQueryChange = onSearchQueryChange,
            onExit = onExitSearch
        )
    }
}

@Composable
private fun SideSlot(
    rawMorphState: State<Float>,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .requiredSize(48.dp)
                .graphicsLayer {
                    val progress = (1f - rawMorphState.value.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                    alpha = (progress * 1.7f).coerceIn(0f, 1f)
                    val s = 0.55f + 0.45f * progress
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun RoundActionButton(
    icon: ImageVector,
    onClick: () -> Unit,
    color: Color
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun PlayPill(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = ActionPillShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Play", fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DetailSearchPill(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onExit: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Surface(
        shape = ActionPillShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )

            Spacer(Modifier.width(10.dp))

            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }

            Spacer(Modifier.width(6.dp))

            IconButton(
                onClick = {
                    if (query.isNotEmpty()) {
                        onQueryChange("")
                    } else {
                        keyboardController?.hide()
                        onExit()
                    }
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
