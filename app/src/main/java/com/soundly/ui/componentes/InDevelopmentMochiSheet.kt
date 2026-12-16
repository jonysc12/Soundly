package com.soundly.ui.componentes

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.soundly.R
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.Text as MochiText
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.theme.MochiTheme

@Immutable
data class FeatureInDevelopmentRequest(
    val featureName: String? = null,
    val description: String? = null,
    val icon: ImageVector = Icons.Rounded.Construction,
)

internal val EmptyFeatureInDevelopmentPresenter: (FeatureInDevelopmentRequest) -> Unit = {}

/**
 * Presentador global disponible en toda la app (provisto desde [com.soundly.ui.theme.SoundlyTheme])
 * para abrir el [MochiSheet] de «Función en desarrollo» desde cualquier pantalla.
 */
val LocalFeatureInDevelopmentSheet = staticCompositionLocalOf<(FeatureInDevelopmentRequest) -> Unit> {
    EmptyFeatureInDevelopmentPresenter
}

@Composable
fun GlobalFeatureInDevelopmentHost(
    content: @Composable () -> Unit,
) {
    if (LocalFeatureInDevelopmentSheet.current !== EmptyFeatureInDevelopmentPresenter) {
        content()
        return
    }

    val sheetState = rememberMochiSheetState(
        detents = listOf(MochiSheetDetent.Medium),
        initial = MochiSheetDetent.Medium,
    )
    var activeRequest by remember { mutableStateOf<FeatureInDevelopmentRequest?>(null) }
    val showSheet: (FeatureInDevelopmentRequest) -> Unit = remember(sheetState) {
        { request ->
            activeRequest = request
            sheetState.show()
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalFeatureInDevelopmentSheet provides showSheet,
    ) {
        content()
        FeatureInDevelopmentMochiSheet(
            state = sheetState,
            request = activeRequest,
            onDismiss = { activeRequest = null },
        )
    }
}

@Composable
fun FeatureInDevelopmentMochiSheet(
    state: MochiSheetState,
    request: FeatureInDevelopmentRequest?,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
) {
    val active = request ?: FeatureInDevelopmentRequest()
    val headerTitle = active.featureName?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.feature_in_development_title)
    val bodyMessage = active.description?.takeIf(String::isNotBlank)
        ?: active.featureName?.takeIf(String::isNotBlank)?.let {
            stringResource(R.string.feature_in_development_named_message, it)
        }
        ?: stringResource(R.string.feature_in_development_message)

    MochiSheet(
        state = state,
        modifier = modifier,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            MochiSheetHeader(
                title = headerTitle,
                actions = {
                    MochiBarIconButton(onClick = { state.hide() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.button_close),
                            tint = MochiContentColor.current,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(MochiTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = active.icon,
                        contentDescription = null,
                        tint = MochiTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }

                Surface(
                    shape = MochiCapsule,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Construction,
                            contentDescription = null,
                            tint = MochiTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        MochiText(
                            text = stringResource(R.string.feature_in_development_badge),
                            style = MochiTheme.textStyles.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                MochiText(
                    text = stringResource(R.string.feature_in_development_title),
                    style = MochiTheme.textStyles.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                    color = MochiTheme.colorScheme.onSurface,
                )

                MochiText(
                    text = bodyMessage,
                    style = MochiTheme.textStyles.bodyMedium.copy(textAlign = TextAlign.Center),
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            MochiButton(
                onClick = { state.hide() },
                style = MochiButtonStyle.Filled,
                minHeight = 52.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 20.dp),
            ) {
                MochiText(
                    text = stringResource(R.string.feature_in_development_ack),
                    style = MochiTheme.textStyles.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}
