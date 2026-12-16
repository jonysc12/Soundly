package com.soundly.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun ScrollFadeContainer(
    listState: LazyListState? = null,
    gridState: LazyGridState? = null,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    showTopFade: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {

    val showTopShadow by remember(listState, gridState) {
        derivedStateOf {
            listState?.let {
                it.firstVisibleItemIndex > 0 ||
                        it.firstVisibleItemScrollOffset > 0
            } ?: gridState?.let {
                it.firstVisibleItemIndex > 0 ||
                        it.firstVisibleItemScrollOffset > 0
            } ?: false
        }
    }

    val showBottomShadow by remember(listState, gridState) {
        derivedStateOf {
            listState?.let {
                val total = it.layoutInfo.totalItemsCount
                if (total == 0) return@derivedStateOf false
                it.layoutInfo.visibleItemsInfo.lastOrNull()?.index != total - 1
            } ?: gridState?.let {
                val total = it.layoutInfo.totalItemsCount
                if (total == 0) return@derivedStateOf false
                it.layoutInfo.visibleItemsInfo.lastOrNull()?.index != total - 1
            } ?: false
        }
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val topShadowBrush = remember(backgroundColor) {
        Brush.verticalGradient(
            listOf(
                backgroundColor.copy(alpha = 0.95f),
                Color.Transparent
            )
        )
    }
    val bottomShadowBrush = remember(backgroundColor) {
        Brush.verticalGradient(
            listOf(
                Color.Transparent,
                backgroundColor.copy(alpha = 0.7f)
            )
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {

        content()

        if (showTopFade && showTopShadow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .align(Alignment.TopCenter)
                    .background(topShadowBrush)
            )
        }

        if (showBottomShadow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .align(Alignment.BottomCenter)
                    .background(bottomShadowBrush)
            )
        }
    }
}