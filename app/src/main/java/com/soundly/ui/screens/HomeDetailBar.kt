package com.soundly.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import ui.feice.mochi.navigation.MochiNavigator

/**
 * Mantiene la pila de la barra igual que la de las páginas.
 *
 * Mochi solo transforma los botones compartidos cuando la página entra de lado; al expandirse una
 * tarjeta, cada página llevaría su propia barra encima de la anterior. Por eso la barra tiene su propia
 * pila, que siempre entra de lado: sus botones se quedan fijos y se transforman en cualquier apertura.
 */
@Composable
internal fun SyncBarWithPages(pages: MochiNavigator, bar: MochiNavigator) {
    LaunchedEffect(pages, bar) {
        var synced = bar.backStack
        snapshotFlow { pages.backStack to bar.backStack }.collect { (target, shown) ->
            when {
                target == shown -> synced = target
                // El gesto de volver llega a las dos pilas y la barra terminó antes.
                target == synced && isPrefix(shown, target) -> pages.closeDownTo(shown.size)
                else -> bar.follow(target)
            }
        }
    }
}

private fun isPrefix(prefix: List<String>, list: List<String>): Boolean =
    prefix.size < list.size && list.subList(0, prefix.size) == prefix

private fun MochiNavigator.follow(target: List<String>) {
    val shown = backStack
    val common = shown.zip(target).takeWhile { (a, b) -> a == b }.size
    if (common < shown.size) closeDownTo(common)
    for (index in common until target.size) push(target[index])
}

private fun MochiNavigator.closeDownTo(size: Int) {
    if (backStack.size - size == 1) pop() else popTo(size - 1)
}
