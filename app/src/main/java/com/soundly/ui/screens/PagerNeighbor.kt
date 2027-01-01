package com.soundly.home.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/** Lo que tarda la barra en asentar su píldora después de que se detenga la página. */
private const val NeighborMountDelayMs = 200L

/** Distancia, en páginas, a la que una página ya asoma. Deja margen al rebote con que se asienta el pager. */
private const val PeekDistance = 0.95f

/**
 * Monta [content], la página [page] de un pager, sin estorbar a un deslizamiento hacia otra página.
 *
 * Al llegar a una pestaña, el pager monta también la siguiente aunque no se vea, y lo hacía en plena animación. Si entra
 * así, espera a que el pager se detenga; si se va hacia ella o ya asoma, se monta en el acto.
 */
@Composable
internal fun PagerNeighbor(pagerState: PagerState, page: Int, content: @Composable () -> Unit) {
    var mounted by remember(pagerState, page) {
        mutableStateOf(Snapshot.withoutReadObservation { !pagerState.isScrollInProgress || pagerState.isShowing(page) })
    }
    if (mounted) {
        content()
    } else {
        LaunchedEffect(pagerState, page) {
            snapshotFlow { pagerState.isShowing(page) to pagerState.isScrollInProgress }
                .collectLatest { (isShowing, isScrolling) ->
                    if (!isShowing) {
                        if (isScrolling) awaitCancellation()
                        delay(NeighborMountDelayMs)
                    }
                    mounted = true
                }
        }
    }
}

/**
 * No dibuja la página [page] mientras está montada pero fuera de la pantalla.
 *
 * El paginador la recorta, pero aun así entra en cada captura del vidrio y se recorre en cada fotograma. Se dibuja una
 * vez al montarla para que sus capas estén listas cuando asome.
 */
@Composable
internal fun Modifier.drawWhileOnScreen(pagerState: PagerState, page: Int): Modifier {
    val primed = remember(pagerState, page) { booleanArrayOf(false) }
    // Derivado: leer la posición tal cual regrabaría la página entera en cada fotograma del deslizamiento.
    val isOnScreen by remember(pagerState, page) {
        derivedStateOf { abs(page - pagerState.currentPage - pagerState.currentPageOffsetFraction) < 1f }
    }
    return drawWithContent {
        if (isOnScreen || !primed[0]) {
            primed[0] = true
            drawContent()
        }
    }
}

private fun PagerState.isShowing(page: Int): Boolean =
    targetPage == page || abs(page - currentPage - currentPageOffsetFraction) < PeekDistance
