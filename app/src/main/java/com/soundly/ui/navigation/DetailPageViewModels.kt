package com.soundly.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/** Dueño de los ViewModels de la página de detalle actual; `null` fuera de una pila de páginas. */
internal val LocalDetailPageOwner = staticCompositionLocalOf<ViewModelStoreOwner?> { null }

/**
 * ViewModel de una pantalla de detalle. En una pila de páginas cada una tiene el suyo: la de debajo
 * sigue viva, y con uno compartido mostraría los datos de la que se abrió encima.
 */
@Composable
internal inline fun <reified VM : ViewModel> detailViewModel(): VM {
    val pageOwner = LocalDetailPageOwner.current
    return if (pageOwner == null) hiltViewModel() else hiltViewModel(pageOwner)
}

/** Guarda los ViewModels de cada página mientras siga en la pila, también al girar la pantalla. */
internal class DetailPageStores : ViewModel() {
    private val stores = HashMap<String, ViewModelStore>()
    private val mounted = HashMap<String, Int>()

    fun storeOf(page: String): ViewModelStore = stores.getOrPut(page, ::ViewModelStore)

    fun mount(page: String) {
        mounted[page] = (mounted[page] ?: 0) + 1
    }

    /** Libera las páginas que ya no están ni en la pila ni en pantalla. */
    fun unmount(page: String, backStack: Collection<String>) {
        val remaining = (mounted[page] ?: 1) - 1
        if (remaining > 0) mounted[page] = remaining else mounted.remove(page)
        val discarded = stores.keys.filter { it !in backStack && it !in mounted }
        discarded.forEach { stores.remove(it)?.clear() }
    }

    override fun onCleared() {
        stores.values.forEach(ViewModelStore::clear)
        stores.clear()
    }
}

/** [host] distingue la pila: la misma página puede estar abierta a la vez en dos pestañas. */
@Composable
internal fun DetailPageViewModels(
    host: String,
    page: String,
    backStack: () -> Collection<String>,
    content: @Composable () -> Unit,
) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current)
    val stores = viewModel<DetailPageStores>(parent, key = "DetailPageStores:$host")
    val owner = remember(parent, stores, page) { DetailPageOwner(stores.storeOf(page), parent) }
    DisposableEffect(stores, page) {
        stores.mount(page)
        onDispose { stores.unmount(page, backStack()) }
    }
    CompositionLocalProvider(LocalDetailPageOwner provides owner, content = content)
}

private class DetailPageOwner(
    override val viewModelStore: ViewModelStore,
    parent: ViewModelStoreOwner,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    private val defaults = parent as? HasDefaultViewModelProviderFactory

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory =
        defaults?.defaultViewModelProviderFactory ?: ViewModelProvider.NewInstanceFactory()

    override val defaultViewModelCreationExtras: CreationExtras =
        defaults?.defaultViewModelCreationExtras ?: CreationExtras.Empty
}
