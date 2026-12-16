package com.soundly.inicio.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.preferences.LanguagePreferences
import com.soundly.ui.utils.LocaleManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LanguageSelectionViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    val selectedLanguageCode: StateFlow<String?> = LanguagePreferences.getLanguageCode(context)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    fun selectLanguage(code: String) {
        viewModelScope.launch {
            LanguagePreferences.setLanguageCode(context, code)
            LocaleManager.applyLanguage(code)
        }
    }
}
