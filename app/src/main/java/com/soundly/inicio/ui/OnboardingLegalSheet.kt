package com.soundly.inicio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.ui.componentes.SheetGutter
import com.soundly.ui.componentes.SoundlyMochiSheet

internal enum class OnboardingLegalDoc {
    Terms,
    Privacy,
}

private data class LegalEntry(
    val titleRes: Int,
    val bodyRes: Int,
)

/**
 * Calm, minimalist editorial Mochi sheet for Terms & Conditions and Privacy Policy.
 * Pure typography and generous breathing room — no decorative badges, cards, or clutter.
 */
@Composable
internal fun OnboardingLegalSheet(
    document: OnboardingLegalDoc,
    onDismissRequest: () -> Unit,
) {
    val titleRes = when (document) {
        OnboardingLegalDoc.Terms -> R.string.onboarding_terms_title
        OnboardingLegalDoc.Privacy -> R.string.onboarding_privacy_title
    }
    val introRes = when (document) {
        OnboardingLegalDoc.Terms -> R.string.onboarding_terms_intro
        OnboardingLegalDoc.Privacy -> R.string.onboarding_privacy_intro
    }
    val entries = when (document) {
        OnboardingLegalDoc.Privacy -> listOf(
            LegalEntry(
                titleRes = R.string.onboarding_privacy_point_no_data_title,
                bodyRes = R.string.onboarding_privacy_point_no_data_body,
            ),
            LegalEntry(
                titleRes = R.string.onboarding_privacy_point_local_title,
                bodyRes = R.string.onboarding_privacy_point_local_body,
            ),
            LegalEntry(
                titleRes = R.string.onboarding_privacy_point_network_title,
                bodyRes = R.string.onboarding_privacy_point_network_body,
            ),
            LegalEntry(
                titleRes = R.string.onboarding_privacy_point_accounts_title,
                bodyRes = R.string.onboarding_privacy_point_accounts_body,
            ),
        )
        OnboardingLegalDoc.Terms -> listOf(
            LegalEntry(
                titleRes = R.string.onboarding_terms_point_use_title,
                bodyRes = R.string.onboarding_terms_point_use_body,
            ),
            LegalEntry(
                titleRes = R.string.onboarding_terms_point_content_title,
                bodyRes = R.string.onboarding_terms_point_content_body,
            ),
            LegalEntry(
                titleRes = R.string.onboarding_terms_point_services_title,
                bodyRes = R.string.onboarding_terms_point_services_body,
            ),
            LegalEntry(
                titleRes = R.string.onboarding_terms_point_updates_title,
                bodyRes = R.string.onboarding_terms_point_updates_body,
            ),
        )
    }

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    SoundlyMochiSheet(
        title = stringResource(titleRes),
        onDismissRequest = onDismissRequest,
        expanded = false,
        scrollable = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SheetGutter),
        ) {
            Text(
                text = stringResource(introRes),
                style = typography.bodyMedium.copy(lineHeight = 22.sp),
                color = colors.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(22.dp))

            entries.forEachIndexed { index, entry ->
                Column(modifier = Modifier.inicioStaggeredEnter(index + 1, initialDelayMs = 90L)) {
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = colors.onSurface.copy(alpha = 0.08f),
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                    Text(
                        text = stringResource(entry.titleRes),
                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(entry.bodyRes),
                        style = typography.bodyMedium.copy(lineHeight = 21.sp),
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = stringResource(R.string.onboarding_legal_footer),
                style = typography.bodySmall.copy(lineHeight = 18.sp),
                color = colors.onSurfaceVariant.copy(alpha = 0.65f),
            )
        }
    }
}
