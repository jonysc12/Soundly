package com.soundly.data.repository

const val PROFILE_SCOPE_OFFLINE = "offline"
const val PROFILE_SCOPE_GUEST = "guest"

/** Resuelve el identificador estable de aislamiento para datos de escucha por perfil. */
object ProfileScopeResolver {

    fun resolveActiveScope(
        appMode: AppMode,
        activeAccountId: String?,
    ): String = when (appMode) {
        AppMode.OFFLINE -> PROFILE_SCOPE_OFFLINE
        AppMode.ONLINE, AppMode.UNDEFINED ->
            activeAccountId?.takeIf { it.isNotBlank() } ?: PROFILE_SCOPE_GUEST
    }

    fun isRemoteAccountScope(
        appMode: AppMode,
        activeAccountId: String?,
    ): Boolean = appMode == AppMode.ONLINE && !activeAccountId.isNullOrBlank()
}
