package com.soundly.ui.theme;

import androidx.annotation.NonNull;
import androidx.compose.ui.Modifier;

import kotlin.jvm.functions.Function0;
import ui.feice.mochi.effect.glass.MochiBackdrop;
import ui.feice.mochi.effect.glass.MochiBackdropKt;

/**
 * Capturas de Mochi que graban solo una franja del contenido, como hace MochiTabScaffold con su barra.
 *
 * <p>Mochi 0.4.1 declara estas funciones {@code internal} en Kotlin, y MochiTabScaffold no admite la búsqueda
 * ni el mini reproductor de la app. Desde Java son accesibles; al actualizar Mochi, comprobar si ya son públicas.
 */
final class MochiStripBackdrop {
    private MochiStripBackdrop() {
    }

    @NonNull
    static Modifier bottom(@NonNull MochiBackdrop backdrop, @NonNull Function0<Integer> maxHeightPx) {
        return MochiBackdropKt.mochiBottomBackdropSource(Modifier.Companion, backdrop, maxHeightPx);
    }

    @NonNull
    static Modifier top(@NonNull MochiBackdrop backdrop, @NonNull Function0<Integer> maxHeightPx) {
        return MochiBackdropKt.mochiWindowBackdropSource(Modifier.Companion, backdrop, true, maxHeightPx);
    }
}
