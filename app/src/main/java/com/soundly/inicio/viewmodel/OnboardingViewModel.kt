package com.soundly.inicio.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.inicio.data.OnboardingPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class OnboardingViewModel(
    application: Application
) : AndroidViewModel(application) {

    private var saving: Job? = null

    /** Starts saving as soon as the exit begins, so that the next screen does not have to wait for the disk. */
    fun prepareCompletion() {
        if (saving != null) return
        saving = viewModelScope.launch {
            OnboardingPreferences.setSeen(getApplication())
        }
    }

    fun completeOnboarding(onCompleted: () -> Unit) {
        prepareCompletion()
        viewModelScope.launch {
            saving?.join()
            onCompleted()
        }
    }
}
