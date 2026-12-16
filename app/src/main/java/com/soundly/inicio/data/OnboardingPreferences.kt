package com.soundly.inicio.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "inicio_prefs")

@Immutable
data class OnboardingFlags(
    val onboardingSeen: Boolean,
    val languageStepSeen: Boolean,
    val newFeaturesSeen: Boolean,
    val fontStepSeen: Boolean,
    val permissionsStepSeen: Boolean,
)

object OnboardingPreferences {

    private val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
    private val LANGUAGE_STEP_SEEN = booleanPreferencesKey("language_step_seen")
    private val NEW_FEATURES_SEEN = booleanPreferencesKey("new_features_seen")
    private val FONT_STEP_SEEN = booleanPreferencesKey("font_step_seen")
    private val PERMISSIONS_STEP_SEEN = booleanPreferencesKey("permissions_step_seen")

    suspend fun readSnapshot(context: Context): OnboardingFlags {
        val prefs = context.dataStore.data.first()
        return OnboardingFlags(
            onboardingSeen = prefs[ONBOARDING_SEEN] ?: false,
            languageStepSeen = prefs[LANGUAGE_STEP_SEEN] ?: false,
            newFeaturesSeen = prefs[NEW_FEATURES_SEEN] ?: false,
            fontStepSeen = prefs[FONT_STEP_SEEN] ?: false,
            permissionsStepSeen = prefs[PERMISSIONS_STEP_SEEN] ?: false,
        )
    }

    suspend fun setSeen(context: Context) {
        context.dataStore.edit { prefs ->
            prefs[ONBOARDING_SEEN] = true
        }
    }

    suspend fun isSeen(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[ONBOARDING_SEEN] ?: false
    }

    suspend fun setLanguageStepSeen(context: Context) {
        context.dataStore.edit { prefs ->
            prefs[LANGUAGE_STEP_SEEN] = true
        }
    }

    suspend fun isLanguageStepSeen(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[LANGUAGE_STEP_SEEN] ?: false
    }

    suspend fun setNewFeaturesSeen(context: Context) {
        context.dataStore.edit { prefs ->
            prefs[NEW_FEATURES_SEEN] = true
        }
    }

    suspend fun isNewFeaturesSeen(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[NEW_FEATURES_SEEN] ?: false
    }

    suspend fun setFontStepSeen(context: Context) {
        context.dataStore.edit { prefs ->
            prefs[FONT_STEP_SEEN] = true
        }
    }

    suspend fun isFontStepSeen(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[FONT_STEP_SEEN] ?: false
    }

    suspend fun setPermissionsStepSeen(context: Context) {
        context.dataStore.edit { prefs ->
            prefs[PERMISSIONS_STEP_SEEN] = true
        }
    }

    suspend fun isPermissionsStepSeen(context: Context): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[PERMISSIONS_STEP_SEEN] ?: false
    }
}
