package com.soundly.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import ui.feice.mochi.effect.glass.MochiBackdrop

/**
 * Captura para el vidrio de [backdrop] solo una franja del contenido, inferior o superior, mientras [enabled].
 *
 * Varias fuentes pueden compartir un [backdrop] si solo hay una activa cada vez: el relevo conserva el desenfoque ya
 * montado. Quitar una fuente de Mochi y poner otra lo borra entero, y el vidrio parpadeaba al cambiar de pestaña.
 * [enabled] y [heightPx] se leen al dibujar, así que cambiarlos no recompone nada.
 */
internal fun Modifier.glassStripSource(
    backdrop: MochiBackdrop?,
    heightPx: () -> Int,
    enabled: () -> Boolean,
    fromBottom: Boolean = true,
): Modifier =
    if (backdrop == null) this
    else graphicsLayer().then(GlassStripSourceElement(backdrop, heightPx, enabled, fromBottom))

private data class GlassStripSourceElement(
    val backdrop: MochiBackdrop,
    val heightPx: () -> Int,
    val enabled: () -> Boolean,
    val fromBottom: Boolean,
) : ModifierNodeElement<GlassStripSourceNode>() {
    override fun create() = GlassStripSourceNode(this)

    override fun update(node: GlassStripSourceNode) = node.update(this)

    override fun InspectorInfo.inspectableProperties() {
        name = "glassStripSource"
        properties["fromBottom"] = fromBottom
    }

    /** El nodo con el que Mochi graba y publica la franja: el último de los modificadores que devuelve. */
    fun createMochiNode(): Modifier.Node {
        val source = if (fromBottom) MochiStripBackdrop.bottom(backdrop, heightPx) else MochiStripBackdrop.top(backdrop, heightPx)
        val element = source.foldIn<ModifierNodeElement<*>?>(null) { last, next -> next as? ModifierNodeElement<*> ?: last }
        return checkNotNull(element).create()
    }
}

/**
 * Envuelve el nodo de Mochi y solo le pasa el dibujo y la posición mientras [GlassStripSourceElement.enabled]. En pausa
 * no se entera de nada: una pestaña que se desliza sin ser la fuente movería el vidrio con ella.
 */
private class GlassStripSourceNode(private var element: GlassStripSourceElement) :
    DelegatingNode(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var source = delegate(element.createMochiNode())
    private var coordinates: LayoutCoordinates? = null
    private var publishing = false

    fun update(new: GlassStripSourceElement) {
        val sameSource = new.backdrop === element.backdrop && new.heightPx === element.heightPx && new.fromBottom == element.fromBottom
        element = new
        if (!sameSource) {
            undelegate(source)
            source = delegate(new.createMochiNode())
            publishing = false
        }
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        if (publishing) (source as GlobalPositionAwareModifierNode).onGloballyPositioned(coordinates)
    }

    override fun ContentDrawScope.draw() {
        val enabled = element.enabled()
        if (enabled && !publishing) {
            coordinates?.let { (source as GlobalPositionAwareModifierNode).onGloballyPositioned(it) }
        }
        publishing = enabled
        if (enabled) with(source as DrawModifierNode) { this@draw.draw() } else drawContent()
    }

    override fun onDetach() {
        coordinates = null
        publishing = false
    }
}
