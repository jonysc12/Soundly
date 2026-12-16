package com.soundly.feature.biblioteca

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.importer.ImportProvider
import com.soundly.data.importer.ImportedPlaylistPayload
import com.soundly.data.importer.MultiProviderLinkImporter
import com.soundly.data.importer.ProviderAccountSession
import com.soundly.data.importer.ProviderAccountState
import com.soundly.data.importer.RemotePlaylistSummary
import com.soundly.data.spotify.SpotifyImportDestination
import com.soundly.data.spotify.SpotifyImportPrivacy
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiWavyProgressBar
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.theme.MochiTheme

private enum class ImportSheetStep {
    SELECT_PROVIDER,
    FROM_LINK,
    ACCOUNT_FLOW,
}

/**
 * Hoja modal de importación multi-proveedor diseñada con el lenguaje visual de Soundly
 * y componentes nativos de **mochi-compose** (`MochiSheet`, `MochiSheetScaffold`,
 * `MochiSheetHeader`, `MochiButton`, `MochiTextField`, `MochiSegmentedControl`, `MochiCheckbox`).
 *
 * Inspirada en el flujo multi-proveedor de Mochy-Music 8.4.6:
 * 1. **Seleccionar proveedor**: Spotify, Apple Music, YouTube Music, Tidal + **Importar desde enlace**.
 * 2. **Enlace público** (Spotify, Apple Music, YouTube, Deezer o SoundCloud, sin iniciar sesión).
 * 3. **Inicio de sesión integrado** -> **Selección de playlists y favoritas** -> importación en segundo plano.
 */
@Composable
fun PlaylistImportMochiSheet(
    visible: Boolean,
    isYouTubeSignedIn: Boolean,
    createAccountSession: (ImportProvider) -> ProviderAccountSession,
    onDismiss: () -> Unit,
    onStartLinkImport: (link: String, destination: SpotifyImportDestination, privacy: SpotifyImportPrivacy) -> Boolean,
    onStartAccountImports: (payloads: List<ImportedPlaylistPayload>, destination: SpotifyImportDestination, privacy: SpotifyImportPrivacy) -> Unit,
) {
    if (!visible) return

    val sheetState = rememberMochiSheetState(
        detents = listOf(MochiSheetDetent.Large),
        initial = MochiSheetDetent.Large,
    )
    LaunchedEffect(visible) {
        if (visible) sheetState.show()
    }

    var step by remember { mutableStateOf(ImportSheetStep.SELECT_PROVIDER) }
    var activeSession by remember { mutableStateOf<ProviderAccountSession?>(null) }

    var destination by remember(isYouTubeSignedIn) {
        mutableStateOf(
            if (isYouTubeSignedIn) SpotifyImportDestination.YOUTUBE_MUSIC
            else SpotifyImportDestination.SOUNDLY_ONLY,
        )
    }
    var privacy by remember { mutableStateOf(SpotifyImportPrivacy.PRIVATE) }

    DisposableEffect(Unit) {
        onDispose {
            activeSession?.close()
            activeSession = null
        }
    }

    fun closeSessionAndGoHome() {
        activeSession?.close()
        activeSession = null
        step = ImportSheetStep.SELECT_PROVIDER
    }

    BackHandler(enabled = step != ImportSheetStep.SELECT_PROVIDER) {
        closeSessionAndGoHome()
    }

    MochiSheet(
        state = sheetState,
        onDismiss = {
            activeSession?.close()
            activeSession = null
            onDismiss()
        },
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                if (forward) {
                    (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 5 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 5 } + fadeOut())
                }
            },
            label = "mochi_import_step",
            modifier = Modifier.fillMaxSize(),
        ) { currentStep ->
            when (currentStep) {
                ImportSheetStep.SELECT_PROVIDER -> {
                    SelectProviderStep(
                        onSelectAccountProvider = { provider ->
                            activeSession?.close()
                            val session = createAccountSession(provider)
                            activeSession = session
                            session.start()
                            step = ImportSheetStep.ACCOUNT_FLOW
                        },
                        onSelectLinkImport = { step = ImportSheetStep.FROM_LINK },
                        onCancel = { sheetState.hide() },
                    )
                }

                ImportSheetStep.FROM_LINK -> {
                    ImportFromLinkStep(
                        isYouTubeSignedIn = isYouTubeSignedIn,
                        destination = destination,
                        privacy = privacy,
                        onDestinationChange = { destination = it },
                        onPrivacyChange = { privacy = it },
                        onBack = { step = ImportSheetStep.SELECT_PROVIDER },
                        onClose = { sheetState.hide() },
                        onSubmit = { link ->
                            val started = onStartLinkImport(link, destination, privacy)
                            if (started) sheetState.hide()
                            started
                        },
                    )
                }

                ImportSheetStep.ACCOUNT_FLOW -> {
                    val session = activeSession
                    if (session != null) {
                        AccountImportFlowStep(
                            session = session,
                            isYouTubeSignedIn = isYouTubeSignedIn,
                            destination = destination,
                            privacy = privacy,
                            onDestinationChange = { destination = it },
                            onPrivacyChange = { privacy = it },
                            onBack = ::closeSessionAndGoHome,
                            onClose = { sheetState.hide() },
                            onSwitchToLink = {
                                activeSession?.close()
                                activeSession = null
                                step = ImportSheetStep.FROM_LINK
                            },
                            onPayloadsReady = { payloads ->
                                onStartAccountImports(payloads, destination, privacy)
                                sheetState.hide()
                            },
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// Paso 1: Seleccionar proveedor (fiel a captura de Mochy + estética Mochi/Soundly)
// ============================================================================

@Composable
private fun SelectProviderStep(
    onSelectAccountProvider: (ImportProvider) -> Unit,
    onSelectLinkImport: () -> Unit,
    onCancel: () -> Unit,
) {
    val mochiColors = MochiTheme.colorScheme
    val cardBg = if (mochiColors.isDark) {
        mochiColors.surfaceContainerHigh
    } else {
        mochiColors.surfaceContainerLowest
    }

    MochiSheetScaffold(
        header = {
            MochiSheetHeader(
                title = "",
                actions = {
                    MochiBarIconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(android.R.string.cancel),
                            tint = mochiColors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Icono circular superior + título grande "Seleccionar proveedor"
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(mochiColors.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = mochiColors.primary,
                modifier = Modifier.size(22.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.import_select_provider_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                ),
                color = mochiColors.onSurface,
            )
            Text(
                text = stringResource(R.string.import_select_provider_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = mochiColors.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(4.dp))

        // Los 4 proveedores con inicio de sesión de cuenta
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ProviderRowCard(
                provider = ImportProvider.SPOTIFY,
                subtitle = stringResource(R.string.import_provider_spotify_desc),
                cardBg = cardBg,
                onClick = { onSelectAccountProvider(ImportProvider.SPOTIFY) },
            )
            ProviderRowCard(
                provider = ImportProvider.APPLE_MUSIC,
                subtitle = stringResource(R.string.import_provider_apple_desc),
                cardBg = cardBg,
                onClick = { onSelectAccountProvider(ImportProvider.APPLE_MUSIC) },
            )
            ProviderRowCard(
                provider = ImportProvider.YOUTUBE_MUSIC,
                subtitle = stringResource(R.string.import_provider_ytm_desc),
                cardBg = cardBg,
                onClick = { onSelectAccountProvider(ImportProvider.YOUTUBE_MUSIC) },
            )
            ProviderRowCard(
                provider = ImportProvider.TIDAL,
                subtitle = stringResource(R.string.import_provider_tidal_desc),
                cardBg = cardBg,
                onClick = { onSelectAccountProvider(ImportProvider.TIDAL) },
            )
        }

        // Divisor "o"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = mochiColors.outlineVariant.copy(alpha = 0.45f),
            )
            Text(
                text = stringResource(R.string.import_divider_or),
                style = MaterialTheme.typography.labelLarge,
                color = mochiColors.onSurfaceVariant,
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = mochiColors.outlineVariant.copy(alpha = 0.45f),
            )
        }

        // Tarjeta "Importar desde un enlace"
        val linkCardShape = MochiRoundedRectangle(20.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(linkCardShape)
                .background(cardBg)
                .border(
                    width = 0.8.dp,
                    color = mochiColors.outlineVariant.copy(alpha = 0.28f),
                    shape = linkCardShape,
                )
                .clickable(onClick = onSelectLinkImport)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(mochiColors.onSurface.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddLink,
                    contentDescription = null,
                    tint = mochiColors.onSurface,
                    modifier = Modifier.size(23.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.import_from_link_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = mochiColors.onSurface,
                )
                Text(
                    text = stringResource(R.string.import_from_link_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = mochiColors.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImportProvider.linkProviders.forEach { p ->
                        ProviderBrandIcon(provider = p, size = 20.dp, cornerRadius = 6.dp)
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = mochiColors.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        MochiButton(
            onClick = onCancel,
            style = MochiButtonStyle.Tonal,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.import_cancel_go_back),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
private fun ProviderRowCard(
    provider: ImportProvider,
    subtitle: String,
    cardBg: Color,
    onClick: () -> Unit,
) {
    val mochiColors = MochiTheme.colorScheme
    val shape = MochiRoundedRectangle(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .border(
                width = 0.8.dp,
                color = mochiColors.outlineVariant.copy(alpha = 0.26f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderBrandIcon(provider = provider, size = 46.dp, cornerRadius = 13.dp)
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = provider.displayName,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = mochiColors.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = mochiColors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = mochiColors.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

// ============================================================================
// Paso 2A: Importar desde enlace público (Spotify, Apple, YT, Deezer, SoundCloud)
// ============================================================================

@Composable
private fun ImportFromLinkStep(
    isYouTubeSignedIn: Boolean,
    destination: SpotifyImportDestination,
    privacy: SpotifyImportPrivacy,
    onDestinationChange: (SpotifyImportDestination) -> Unit,
    onPrivacyChange: (SpotifyImportPrivacy) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onSubmit: (String) -> Boolean,
) {
    val mochiColors = MochiTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var linkText by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }

    val detectedProvider = remember(linkText) {
        MultiProviderLinkImporter.extractLinkUrl(linkText)
            ?.let(MultiProviderLinkImporter::detectLinkProvider)
            ?.takeIf { it.supportsLinkImport }
    }
    val unsupportedMsg = stringResource(R.string.import_link_unsupported)

    MochiSheetScaffold(
        header = {
            MochiSheetHeader(
                title = stringResource(R.string.import_link_step_title),
                navigationIcon = {
                    MochiBarIconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = mochiColors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                actions = {
                    MochiBarIconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(android.R.string.cancel),
                            tint = mochiColors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )
        },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Fila compacta de los 5 proveedores aceptados por enlace
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ImportProvider.linkProviders.forEach { p ->
                val active = detectedProvider == null || detectedProvider == p
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (detectedProvider == p) p.brandColor.copy(alpha = 0.22f) else Color.Transparent)
                        .padding(3.dp),
                ) {
                    ProviderBrandIcon(
                        provider = p,
                        size = 34.dp,
                        cornerRadius = 10.dp,
                        modifier = Modifier.then(if (active) Modifier else Modifier),
                    )
                }
            }
        }

        // Campo de texto Mochi con botón Pegar
        MochiTextField(
            value = linkText,
            onValueChange = {
                linkText = it
                linkError = null
            },
            placeholder = stringResource(R.string.import_link_placeholder),
            singleLine = true,
            error = linkError,
            trailing = {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            val pasted = clipboard.getText()?.text?.trim().orEmpty()
                            if (pasted.isNotEmpty()) {
                                linkText = pasted
                                linkError = null
                            }
                        }
                        .padding(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = stringResource(R.string.import_link_paste),
                        tint = mochiColors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        // Insignia animada del proveedor detectado
        AnimatedVisibility(visible = detectedProvider != null) {
            detectedProvider?.let { provider ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(provider.brandColor.copy(alpha = 0.16f))
                        .border(1.dp, provider.brandColor.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderBrandIcon(provider = provider, size = 20.dp, cornerRadius = 6.dp)
                    Text(
                        text = stringResource(R.string.import_link_detected, provider.displayName),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = mochiColors.onSurface,
                    )
                }
            }
        }

        // Selector de destino y privacidad con MochiSegmentedControl
        ImportDestinationAndPrivacyControls(
            isYouTubeSignedIn = isYouTubeSignedIn,
            destination = destination,
            privacy = privacy,
            onDestinationChange = onDestinationChange,
            onPrivacyChange = onPrivacyChange,
        )

        Spacer(Modifier.height(4.dp))

        MochiButton(
            onClick = {
                val ok = onSubmit(linkText)
                if (!ok) linkError = unsupportedMsg
            },
            enabled = linkText.isNotBlank(),
            style = MochiButtonStyle.Filled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.import_link_start_cta),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

// ============================================================================
// Paso 2B/2C: Inicio de sesión de cuenta + selección de playlists con MochiCheckbox
// ============================================================================

@Composable
private fun AccountImportFlowStep(
    session: ProviderAccountSession,
    isYouTubeSignedIn: Boolean,
    destination: SpotifyImportDestination,
    privacy: SpotifyImportPrivacy,
    onDestinationChange: (SpotifyImportDestination) -> Unit,
    onPrivacyChange: (SpotifyImportPrivacy) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onSwitchToLink: () -> Unit,
    onPayloadsReady: (List<ImportedPlaylistPayload>) -> Unit,
) {
    val mochiColors = MochiTheme.colorScheme
    val state by session.state.collectAsStateWithLifecycle()
    var webLoading by remember { mutableStateOf(true) }

    LaunchedEffect(state) {
        val ready = state as? ProviderAccountState.Ready ?: return@LaunchedEffect
        onPayloadsReady(ready.payloads)
    }

    when (val current = state) {
        ProviderAccountState.SigningIn -> {
            // Isolate WebView subtree from backdrop sampling per Mochi v0.4.1 guidelines
            MochiMaterialsScope(MochiMaterials()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    MochiSheetHeader(
                        title = stringResource(R.string.import_account_signin_title, session.provider.displayName),
                        navigationIcon = {
                            MochiBarIconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    tint = mochiColors.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        actions = {
                            MochiBarIconButton(
                                onClick = {
                                    clearProviderWebSession(session.provider.webOrigins)
                                    session.signInAgain()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.import_account_switch),
                                    tint = mochiColors.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                    Text(
                        text = stringResource(R.string.import_account_signin_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = mochiColors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                    Box(modifier = Modifier.fillMaxWidth().height(6.dp)) {
                        if (webLoading) {
                            MochiWavyProgressBar(
                                progress = null,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    ProviderCaptureWebView(
                        provider = session.provider,
                        onHeader = session::onHeader,
                        onAppleProbe = session::onAppleProbe,
                        onAppleCookies = session::onAppleCookies,
                        onExit = onBack,
                        onLoadingChange = { webLoading = it },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
        }

        ProviderAccountState.NeedsYouTubeSignIn -> {
            MochiSheetScaffold(
                header = {
                    MochiSheetHeader(
                        title = session.provider.displayName,
                        navigationIcon = {
                            MochiBarIconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(18.dp))
                            }
                        },
                        actions = {
                            MochiBarIconButton(onClick = onClose) {
                                Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                            }
                        },
                    )
                },
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ProviderBrandIcon(provider = session.provider, size = 56.dp, cornerRadius = 16.dp)
                Text(
                    text = stringResource(R.string.import_account_ytm_needs_signin),
                    style = MaterialTheme.typography.bodyLarge,
                    color = mochiColors.onSurface,
                )
                MochiButton(
                    onClick = onSwitchToLink,
                    style = MochiButtonStyle.Filled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.import_from_link_title))
                }
            }
        }

        is ProviderAccountState.LoadingLibrary -> {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                MochiSheetHeader(
                    title = session.provider.displayName,
                    navigationIcon = {
                        MochiBarIconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(18.dp))
                        }
                    },
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    ProviderBrandIcon(provider = session.provider, size = 56.dp, cornerRadius = 16.dp)
                    Spacer(Modifier.height(18.dp))
                    MochiActivityIndicator(size = 32.dp, color = mochiColors.primary)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.import_account_loading_library, session.provider.displayName),
                        style = MaterialTheme.typography.bodyLarge,
                        color = mochiColors.onSurfaceVariant,
                    )
                }
            }
        }

        is ProviderAccountState.ReadingSelected -> {
            Column(modifier = Modifier.fillMaxSize()) {
                MochiSheetHeader(
                    title = session.provider.displayName,
                    actions = {
                        MochiBarIconButton(onClick = onClose) {
                            Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                        }
                    },
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    ProviderBrandIcon(provider = session.provider, size = 56.dp, cornerRadius = 16.dp)
                    Spacer(Modifier.height(18.dp))
                    MochiProgressBar(
                        progress = ((current.done + 1).toFloat() / current.total.coerceAtLeast(1)).coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(
                            R.string.import_account_reading,
                            current.currentName,
                            current.done + 1,
                            current.total,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = mochiColors.onSurfaceVariant,
                    )
                }
            }
        }

        is ProviderAccountState.Failed -> {
            MochiSheetScaffold(
                header = {
                    MochiSheetHeader(
                        title = session.provider.displayName,
                        navigationIcon = {
                            MochiBarIconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(18.dp))
                            }
                        },
                        actions = {
                            MochiBarIconButton(onClick = onClose) {
                                Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                            }
                        },
                    )
                },
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = current.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = mochiColors.error,
                )
                MochiButton(
                    onClick = {
                        if (current.signedOut) {
                            clearProviderWebSession(session.provider.webOrigins)
                            session.signInAgain()
                        } else {
                            session.retry()
                        }
                    },
                    style = MochiButtonStyle.Filled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.import_account_retry))
                }
            }
        }

        is ProviderAccountState.Choosing -> {
            val cardBg = if (mochiColors.isDark) mochiColors.surfaceContainerHigh else mochiColors.surfaceContainerLowest
            Column(modifier = Modifier.fillMaxSize()) {
                MochiSheetHeader(
                    title = stringResource(R.string.import_account_choose_title),
                    navigationIcon = {
                        MochiBarIconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(18.dp))
                        }
                    },
                    actions = {
                        if (session.provider.webOrigins.isNotEmpty()) {
                            MochiBarIconButton(
                                onClick = {
                                    clearProviderWebSession(session.provider.webOrigins)
                                    session.signInAgain()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.import_account_switch),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ProviderBrandIcon(provider = session.provider, size = 30.dp, cornerRadius = 8.dp)
                            Text(
                                text = current.accountName ?: session.provider.displayName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = mochiColors.onSurface,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.import_account_select_all),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = mochiColors.primary,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { session.selectAll() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Text(
                                text = stringResource(R.string.import_account_select_none),
                                style = MaterialTheme.typography.labelLarge,
                                color = mochiColors.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { session.selectNone() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (current.playlists.isEmpty()) {
                        Text(
                            text = stringResource(R.string.import_account_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = mochiColors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 20.dp),
                        )
                    } else {
                        current.playlists.forEach { playlist ->
                            val checked = playlist.id in current.selectedIds
                            RemotePlaylistCheckRow(
                                playlist = playlist,
                                checked = checked,
                                cardBg = cardBg,
                                onToggle = { session.toggle(playlist.id) },
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    ImportDestinationAndPrivacyControls(
                        isYouTubeSignedIn = isYouTubeSignedIn,
                        destination = destination,
                        privacy = privacy,
                        onDestinationChange = onDestinationChange,
                        onPrivacyChange = onPrivacyChange,
                    )

                    Spacer(Modifier.height(8.dp))
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    MochiButton(
                        onClick = { session.readSelectedPlaylists() },
                        enabled = current.selectedIds.isNotEmpty(),
                        style = MochiButtonStyle.Filled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.import_account_import_selected, current.selectedIds.size),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }

        is ProviderAccountState.Ready -> Unit
    }
}

@Composable
private fun RemotePlaylistCheckRow(
    playlist: RemotePlaylistSummary,
    checked: Boolean,
    cardBg: Color,
    onToggle: () -> Unit,
) {
    val mochiColors = MochiTheme.colorScheme
    val shape = MochiRoundedRectangle(16.dp)
    val displayTitle = when {
        playlist.isLiked && playlist.name == "Liked Songs" -> stringResource(R.string.import_account_liked_songs)
        playlist.isLiked && playlist.name == "My Tracks" -> stringResource(R.string.import_account_my_tracks)
        playlist.isLibrary -> stringResource(R.string.import_account_library_songs)
        else -> playlist.name
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (checked) mochiColors.primary.copy(alpha = 0.12f) else cardBg)
            .border(
                width = 0.8.dp,
                color = if (checked) mochiColors.primary.copy(alpha = 0.45f) else mochiColors.outlineVariant.copy(alpha = 0.22f),
                shape = shape,
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (playlist.isLiked) Color(0xFFFF3B6B).copy(alpha = 0.22f)
                    else mochiColors.surfaceVariant,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !playlist.coverUrl.isNullOrBlank() -> {
                    AsyncImage(
                        model = playlist.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                playlist.isLiked -> {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = Color(0xFFFF3B6B),
                        modifier = Modifier.size(22.dp),
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = null,
                        tint = mochiColors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = mochiColors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                playlist.trackCount?.let { add(stringResource(R.string.songs_count, it)) }
                playlist.subtitle?.takeIf { it.isNotBlank() }?.let(::add)
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = mochiColors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        MochiCheckbox(
            checked = checked,
            onCheckedChange = { onToggle() },
        )
    }
}

@Composable
private fun ImportDestinationAndPrivacyControls(
    isYouTubeSignedIn: Boolean,
    destination: SpotifyImportDestination,
    privacy: SpotifyImportPrivacy,
    onDestinationChange: (SpotifyImportDestination) -> Unit,
    onPrivacyChange: (SpotifyImportPrivacy) -> Unit,
) {
    val mochiColors = MochiTheme.colorScheme
    if (isYouTubeSignedIn) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.import_destination_label),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = mochiColors.onSurfaceVariant,
            )
            val ytLabel = stringResource(SpotifyImportDestination.YOUTUBE_MUSIC.labelRes)
            val localLabel = stringResource(SpotifyImportDestination.SOUNDLY_ONLY.labelRes)
            MochiSegmentedControl(
                selectedIndex = if (destination == SpotifyImportDestination.YOUTUBE_MUSIC) 0 else 1,
                onSelect = { idx ->
                    onDestinationChange(
                        if (idx == 0) SpotifyImportDestination.YOUTUBE_MUSIC else SpotifyImportDestination.SOUNDLY_ONLY,
                    )
                },
                items = persistentListOf(ytLabel, localLabel),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        AnimatedVisibility(visible = destination == SpotifyImportDestination.YOUTUBE_MUSIC) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.import_privacy_label),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = mochiColors.onSurfaceVariant,
                )
                val privPrivate = stringResource(SpotifyImportPrivacy.PRIVATE.labelRes)
                val privUnlisted = stringResource(SpotifyImportPrivacy.UNLISTED.labelRes)
                val privPublic = stringResource(SpotifyImportPrivacy.PUBLIC.labelRes)
                MochiSegmentedControl(
                    selectedIndex = when (privacy) {
                        SpotifyImportPrivacy.PRIVATE -> 0
                        SpotifyImportPrivacy.UNLISTED -> 1
                        SpotifyImportPrivacy.PUBLIC -> 2
                    },
                    onSelect = { idx ->
                        onPrivacyChange(
                            when (idx) {
                                0 -> SpotifyImportPrivacy.PRIVATE
                                1 -> SpotifyImportPrivacy.UNLISTED
                                else -> SpotifyImportPrivacy.PUBLIC
                            },
                        )
                    },
                    items = persistentListOf(privPrivate, privUnlisted, privPublic),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
