package com.soundly.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class AppUpdateViewModel @Inject constructor(
    private val repository: AppUpdateRepository,
) : ViewModel() {
    private val _check = MutableStateFlow<UpdateCheck>(repository.status.value)
    val check = _check.asStateFlow()
    private var checkJob: Job? = null

    init {
        viewModelScope.launch {
            repository.status.collect { latest ->
                if (checkJob?.isActive != true || latest is UpdateCheck.Available) {
                    _check.value = latest
                }
            }
        }
    }

    fun checkForUpdate(force: Boolean = false) {
        if (checkJob?.isActive == true && !force) return
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            if (force || _check.value !is UpdateCheck.Available) {
                _check.value = UpdateCheck.Checking
            }
            _check.value = repository.check(force)
        }
    }

    fun reminderDelayMillis(release: AppRelease) = repository.reminderDelayMillis(release)

    fun remindLater(release: AppRelease) = repository.remindLater(release)

    suspend fun download(release: AppRelease, onProgress: (Float) -> Unit) =
        repository.download(release, onProgress)

    suspend fun verifyCachedApk(apk: java.io.File, release: AppRelease) =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.verifyApk(apk, release)
        }
}
