package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.PLAYER_SKIP_HEIGHT_SCALE
import com.soundly.ui.componentes.adaptDominantInstant
import com.soundly.ui.componentes.blendOnSurface
import dagger.hilt.android.EntryPointAccessors
import kotlin.math.roundToInt

/** El mini reproductor y la barra inferior de la app, sueltos sobre la pantalla de inicio. */
@UnstableApi
class QuickBarWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val session = WidgetSessionLoader.load(context)
        provideContent {
            val prefs = currentState<Preferences>()
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            val uiState = mergePlayerStateWithPrefs(live, prefs)
            QuickBarContent(context, uiState, session)
        }
    }

    @Composable
    internal fun QuickBarContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val colors = QuickBarColors.from(uiState, session)
        val edge = 4.dp
        val gap = 8.dp
        val width = size.width - edge * 2
        val showsTabs = size.height >= 124.dp
        val capsule = if (showsTabs) min((size.height - edge * 2 - gap) / 2, 72.dp) else min(size.height - edge * 2, 64.dp)

        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = edge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showsTabs) {
                MiniCapsule(context, uiState, session, colors, width, capsule)
                Spacer(GlanceModifier.height(gap))
                TabRow(context, session, colors, width, capsule, gap)
            } else {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MiniCapsule(context, uiState, session, colors, width - capsule - gap, capsule)
                    Spacer(GlanceModifier.width(gap))
                    SearchCircle(context, colors, capsule)
                }
            }
        }
    }

    /** La cápsula de lo que suena, encima de la barra de la app. */
    @Composable
    private fun MiniCapsule(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
        colors: QuickBarColors,
        width: Dp,
        height: Dp,
    ) {
        val density = resolveWidgetDensity(context)
        val cover = height * 0.68f
        val inset = (height - cover) / 2
        val button = 42.dp
        val showsNext = width >= 260.dp
        val buttons = if (showsNext) button * 2 else button
        val textWidth = width - inset - cover - 12.dp - buttons - 8.dp
        val artist = uiState.widgetArtist(context)
        val subtitle = if (!uiState.isPlaying && uiState.positionMs > 0L && uiState.artist.isNotBlank()) {
            "${formatWidgetDuration(uiState.positionMs)} · $artist"
        } else {
            artist
        }
        Glass(
            context = context,
            colors = colors,
            width = width,
            height = height,
            onClick = WidgetLaunchRequests.action(context, WidgetDestination.Player),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxSize().padding(start = inset, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(
                        WidgetArtRenderer.renderShapedArtwork(
                            artwork = uiState.artworkBitmap,
                            sizePx = (cover.value * density).roundToInt(),
                            shape = ArtworkShape.CIRCLE,
                            context = context,
                        ),
                    ),
                    contentDescription = context.getString(R.string.cd_artwork),
                    modifier = GlanceModifier.size(cover),
                )
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    val title = uiState.widgetTitle(context)
                    val titleSize = context.playerTitleSize(title, session.fonts, WidgetFontWeight.SemiBold, 14.5f, textWidth)
                    HomeText(context, title, session.fonts, colors.content, titleSize, textWidth, WidgetFontWeight.SemiBold)
                    HomeText(context, subtitle, session.fonts, colors.secondary, 12.5f, textWidth)
                }
                PlayerIconButton(
                    icon = if (uiState.isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
                    description = context.getString(if (uiState.isPlaying) R.string.cd_pause else R.string.cd_play),
                    tint = colors.content,
                    onClick = actionRunCallback<PlayPauseAction>(),
                    width = button,
                    height = height,
                    iconSize = 26.dp,
                )
                if (showsNext) {
                    PlayerIconButton(
                        icon = R.drawable.ic_player_next,
                        description = context.getString(R.string.cd_next),
                        tint = colors.content,
                        onClick = actionRunCallback<NextAction>(),
                        width = button,
                        height = height,
                        iconSize = 24.dp,
                        iconHeight = 24.dp * PLAYER_SKIP_HEIGHT_SCALE,
                    )
                }
            }
        }
    }

    /** La barra inferior de la app: Inicio marcado, Biblioteca y, aparte, los botones redondos. */
    @Composable
    private fun TabRow(
        context: Context,
        session: WidgetSessionState,
        colors: QuickBarColors,
        width: Dp,
        height: Dp,
        gap: Dp,
    ) {
        val circles = if (width >= 290.dp) 3 else if (width >= 220.dp) 2 else 1
        val tabsWidth = width - (height + gap) * circles
        val inset = 5.dp
        val cell = (tabsWidth - inset * 2) / 2
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Glass(context, colors, tabsWidth, height) {
                Row(
                    modifier = GlanceModifier.fillMaxSize().padding(inset),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Tab(
                        context, session, colors, R.drawable.ic_widget_home, R.string.widget_home,
                        WidgetDestination.Home, cell, height - inset * 2, isSelected = true,
                    )
                    Tab(
                        context, session, colors, R.drawable.ic_widget_library, R.string.widget_library,
                        WidgetDestination.Library, cell, height - inset * 2, isSelected = false,
                    )
                }
            }
            if (circles >= 2) {
                Spacer(GlanceModifier.width(gap))
                Glass(context, colors, height, height, onClick = actionRunCallback<ShuffleFavoritesAction>()) {
                    TintedIcon(R.drawable.ic_shuffle, context.getString(R.string.widget_shuffle_short), colors.content)
                }
            }
            if (circles >= 3) {
                val avatar = height * 0.62f
                Spacer(GlanceModifier.width(gap))
                Glass(
                    context, colors, height, height,
                    onClick = WidgetLaunchRequests.action(context, WidgetDestination.AccountCenter),
                ) {
                    Image(
                        provider = ImageProvider(
                            WidgetArtRenderer.renderProfileAvatar(
                                context = context,
                                avatar = session.avatarBitmap,
                                displayName = session.displayName,
                                sizePx = (avatar.value * resolveWidgetDensity(context)).roundToInt(),
                                isDark = session.isDark,
                            ),
                        ),
                        contentDescription = context.getString(R.string.widget_switch_profile_cd),
                        modifier = GlanceModifier.size(avatar),
                    )
                }
            }
            Spacer(GlanceModifier.width(gap))
            SearchCircle(context, colors, height)
        }
    }

    /** La pestaña marcada lleva su píldora y el nombre debajo; las demás, solo el icono. */
    @Composable
    private fun Tab(
        context: Context,
        session: WidgetSessionState,
        colors: QuickBarColors,
        icon: Int,
        label: Int,
        destination: WidgetDestination,
        width: Dp,
        height: Dp,
        isSelected: Boolean,
    ) {
        val text = context.getString(label)
        Box(
            modifier = GlanceModifier
                .width(width)
                .height(height)
                .cornerRadius(height / 2)
                .then(if (isSelected) GlanceModifier.background(ColorProvider(colors.indicator)) else GlanceModifier)
                .clickable(WidgetLaunchRequests.action(context, destination)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TintedIcon(icon, text, if (isSelected) colors.selected else colors.content)
                val showsLabel = height >= 40.dp &&
                    context.homeTextFits(text, session.fonts, WidgetFontWeight.SemiBold, 11f, width - 12.dp)
                if (isSelected && showsLabel) {
                    HomeText(context, text, session.fonts, colors.selected, 11f, width - 12.dp, WidgetFontWeight.SemiBold)
                }
            }
        }
    }

    @Composable
    private fun SearchCircle(context: Context, colors: QuickBarColors, size: Dp) {
        Glass(context, colors, size, size, onClick = WidgetLaunchRequests.action(context, WidgetDestination.Search)) {
            TintedIcon(R.drawable.ic_widget_search, context.getString(R.string.widget_search), colors.content)
        }
    }

    @Composable
    private fun TintedIcon(icon: Int, description: String, color: Color) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            modifier = GlanceModifier.size(22.dp),
            colorFilter = ColorFilter.tint(ColorProvider(color)),
        )
    }

    /** Una pieza de la barra: el relleno de la app y su borde de luz. */
    @Composable
    private fun Glass(
        context: Context,
        colors: QuickBarColors,
        width: Dp,
        height: Dp,
        onClick: Action? = null,
        content: @Composable () -> Unit,
    ) {
        val density = resolveWidgetDensity(context)
        Box(
            modifier = GlanceModifier
                .width(width)
                .height(height)
                .cornerRadius(height / 2)
                .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(
                    WidgetArtRenderer.renderGlassCapsule(
                        widthPx = (width.value * density).roundToInt(),
                        heightPx = (height.value * density).roundToInt(),
                        strokePx = density,
                        fill = colors.surface,
                        rim = colors.rim,
                    ),
                ),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            content()
        }
    }
}

/** Los colores del mini reproductor y de la barra de la app según el estilo elegido. */
private class QuickBarColors(
    val surface: Color,
    val rim: Color,
    val content: Color,
    val secondary: Color,
    val selected: Color,
    val indicator: Color,
) {
    companion object {
        fun from(uiState: PlayerUiState, session: WidgetSessionState): QuickBarColors {
            val isDark = session.isDark
            val palette = WidgetArtRenderer.showcasePalette(session, null)
            val primary = palette.accent
            val accent = WidgetArtRenderer.resolveAccent(uiState.artworkBitmap, uiState.currentBackgroundColor)
            val dominant = adaptDominantInstant(
                rawColor = if (accent == 0) Color.Transparent else Color(accent).copy(alpha = 1f),
                isDarkTheme = isDark,
                fallback = palette.surface,
                isVivid = session.vividColors,
            )
            val plain = if (isDark) Color(0xFF242424) else Color.White
            val surface = when (session.miniPlayerStyle) {
                MiniPlayerStyle.SOLID -> plain
                MiniPlayerStyle.TINTED ->
                    blendOnSurface(dominant, plain, if (isDark && session.vividColors) 0.65f else if (isDark) 0.25f else 0.15f)
                // Sobre el fondo de pantalla no se puede desenfocar: el vidrio se imita dejándolo ver un poco.
                MiniPlayerStyle.BLUR -> blendOnSurface(primary, plain, if (isDark) 0.14f else 0.10f).copy(alpha = if (isDark) 0.80f else 0.86f)
            }
            val content = if (isDark || surface.luminance() < 0.45f) Color.White else Color(0xFF1B1B1D)
            return QuickBarColors(
                surface = surface,
                rim = Color.White.copy(alpha = if (isDark) 0.30f else 0.85f),
                content = content,
                secondary = content.copy(alpha = 0.68f),
                selected = primary,
                indicator = primary.copy(alpha = if (isDark) 0.28f else 0.18f),
            )
        }
    }
}
