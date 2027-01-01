package com.soundly.data.repository

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.soundly.cloud.CloudRepository
import com.soundly.data.network.runSuspendCatching
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.subscriptionsDataStore by preferencesDataStore(name = "artist_subscriptions")

internal const val GUEST_SUBSCRIPTIONS_KEY_NAME = "subscriptions_json_guest"
internal const val LEGACY_SUBSCRIPTIONS_KEY_NAME = "subscriptions_json"

/**
 * Devuelve la clave de almacenamiento aislada por perfil:
 *  - `null` (Guest / Invitado) -> `"subscriptions_json_guest"`
 *  - cuenta de YouTube Music -> `"subscriptions_json_acct_<accountId>"`
 */
internal fun subscriptionScopeKeyName(activeAccountId: String?): String =
    if (activeAccountId.isNullOrBlank()) GUEST_SUBSCRIPTIONS_KEY_NAME
    else "subscriptions_json_acct_$activeAccountId"

/** Un artista guardado en la biblioteca del perfil activo (suscripción YT o biblioteca local en Guest). */
@Immutable
data class ArtistSubscription(
    val id: String,
    val name: String,
    val thumbnailUrl: String = "",
    val subscribedAt: Long = 0L
)

/**
 * Gestiona los artistas guardados/suscritos **aislados por perfil** (cada cuenta de YouTube Music
 * tiene su propio espacio independiente del perfil Invitado/Guest).
 */
@Singleton
class SubscriptionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cloudRepository: CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()

    private val legacyStorageKey = stringPreferencesKey(LEGACY_SUBSCRIPTIONS_KEY_NAME)

    @Volatile
    private var currentActiveAccountId: String? = null

    private val _subscriptions = MutableStateFlow<List<ArtistSubscription>>(emptyList())
    val subscriptions: StateFlow<List<ArtistSubscription>> = _subscriptions.asStateFlow()

    private val _subscribedIds = MutableStateFlow<Set<String>>(emptySet())
    val subscribedIds: StateFlow<Set<String>> = _subscribedIds.asStateFlow()

    init {
        scope.launch {
            userSettingsRepository.activeCloudAccountIdFlow.collectLatest { activeAccountId ->
                loadForScope(activeAccountId)
            }
        }
    }

    fun isSubscribed(channelId: String): Boolean = channelId.isNotBlank() && channelId in _subscribedIds.value

    /** Observa los artistas guardados de un perfil concreto sin alterar el scope activo. */
    fun observeSubscriptionsForScope(accountIdOrNull: String?): Flow<List<ArtistSubscription>> {
        val scopeKey = stringPreferencesKey(subscriptionScopeKeyName(accountIdOrNull))
        return context.subscriptionsDataStore.data.map { prefs ->
            val raw = prefs[scopeKey]
            if (!raw.isNullOrBlank()) parse(raw).sortedByDescending { it.subscribedAt } else emptyList()
        }
    }

    /**
     * Sincroniza las suscripciones con la cuenta activa de YouTube Music y las guarda en su scope.
     * En modo Guest (`activeAccountId == null`) retorna `false` sin tocar los artistas locales del Guest.
     */
    suspend fun refresh(): Boolean {
        val targetAccountId = userSettingsRepository.activeCloudAccountIdFlow.first() ?: return false
        val hasSession = !cloudRepository.getCookies().isNullOrBlank()
        if (!hasSession) return false

        val remote = cloudRepository.getSubscribedArtists()
        if (remote.isEmpty()) return false

        val merged = remote.mapIndexed { index, artist ->
            ArtistSubscription(
                id = artist.id,
                name = artist.name,
                thumbnailUrl = artist.thumbnailUrl,
                subscribedAt = System.currentTimeMillis() - index
            )
        }
        persistForScope(targetAccountId, merged)
        return true
    }

    /**
     * Suscribe o añade un artista a la biblioteca del perfil activo (YouTube Music si hay cuenta,
     * o exclusivamente local si está en modo Invitado/Guest).
     */
    suspend fun subscribe(channelId: String, name: String, thumbnailUrl: String = ""): Boolean {
        if (channelId.isBlank()) return false
        val targetAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
        mutateScopeAndPersist(targetAccountId) { current ->
            current.filterNot { it.id == channelId } + ArtistSubscription(
                id = channelId,
                name = name.ifBlank { channelId },
                thumbnailUrl = thumbnailUrl,
                subscribedAt = System.currentTimeMillis()
            )
        }
        if (targetAccountId == null || cloudRepository.getCookies().isNullOrBlank()) {
            return true
        }
        val ok = cloudRepository.setArtistSubscription(channelId, subscribe = true)
        if (!ok) {
            android.util.Log.w("Subscriptions", "YouTube Music no confirmó la suscripción a $channelId")
        }
        return ok
    }

    /** Quita un artista del perfil activo (deja de seguir en YouTube Music o lo quita del Guest local). */
    suspend fun unsubscribe(channelId: String): Boolean {
        if (channelId.isBlank()) return false
        val targetAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
        mutateScopeAndPersist(targetAccountId) { current ->
            current.filterNot { it.id == channelId }
        }
        if (targetAccountId == null || cloudRepository.getCookies().isNullOrBlank()) {
            return true
        }
        val ok = cloudRepository.setArtistSubscription(channelId, subscribe = false)
        if (!ok) {
            android.util.Log.w("Subscriptions", "YouTube Music no confirmó la baja de $channelId")
        }
        return ok
    }

    /** Alterna el guardado/suscripción de un artista en el perfil activo. */
    suspend fun toggleSubscription(
        channelId: String,
        name: String,
        thumbnailUrl: String = ""
    ): Boolean {
        if (channelId.isBlank()) return false
        val targetAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
        var targetSubscribe = true
        mutateScopeAndPersist(targetAccountId) { current ->
            val exists = current.any { it.id == channelId }
            targetSubscribe = !exists
            if (exists) {
                current.filterNot { it.id == channelId }
            } else {
                current + ArtistSubscription(
                    id = channelId,
                    name = name.ifBlank { channelId },
                    thumbnailUrl = thumbnailUrl,
                    subscribedAt = System.currentTimeMillis()
                )
            }
        }
        if (targetAccountId == null || cloudRepository.getCookies().isNullOrBlank()) {
            return true
        }
        val ok = cloudRepository.setArtistSubscription(channelId, subscribe = targetSubscribe)
        if (!ok) {
            android.util.Log.w(
                "Subscriptions",
                "YouTube Music no confirmó el cambio de suscripción ($targetSubscribe) a $channelId"
            )
        }
        return ok
    }

    /** Borra los artistas locales guardados específicamente en modo Invitado (Guest). */
    suspend fun clearGuestSubscriptions() {
        ioMutex.withLock {
            runSuspendCatching {
                context.subscriptionsDataStore.edit { prefs ->
                    prefs.remove(stringPreferencesKey(GUEST_SUBSCRIPTIONS_KEY_NAME))
                }
            }
            if (currentActiveAccountId == null) {
                updateLocalState(emptyList())
            }
        }
    }

    /** Borra la caché local de suscripciones de una cuenta de YouTube al eliminarla de Soundly. */
    suspend fun clearAccountSubscriptions(accountId: String) {
        if (accountId.isBlank()) return
        ioMutex.withLock {
            runSuspendCatching {
                context.subscriptionsDataStore.edit { prefs ->
                    prefs.remove(stringPreferencesKey(subscriptionScopeKeyName(accountId)))
                }
            }
            if (currentActiveAccountId == accountId) {
                updateLocalState(emptyList())
            }
        }
    }

    private fun updateLocalState(list: List<ArtistSubscription>) {
        val sorted = list.sortedByDescending { it.subscribedAt }
        _subscriptions.value = sorted
        _subscribedIds.value = sorted.map { it.id }.toSet()
    }

    private suspend fun loadForScope(activeAccountId: String?) {
        ioMutex.withLock {
            currentActiveAccountId = activeAccountId
            val scopeKey = stringPreferencesKey(subscriptionScopeKeyName(activeAccountId))
            runSuspendCatching {
                val prefs = context.subscriptionsDataStore.data.first()
                var raw = prefs[scopeKey]

                // Migración única de versiones previas con clave compartida:
                // si existen cuentas guardadas, las suscripciones legadas pertenecen a YouTube y
                // NUNCA deben filtrarse al perfil Invitado (Guest).
                val legacyRaw = prefs[legacyStorageKey]
                if (raw == null && !legacyRaw.isNullOrBlank()) {
                    val savedAccounts = userSettingsRepository.savedYouTubeAccountsFlow.first()
                    val migrationTargetId = activeAccountId ?: savedAccounts.firstOrNull()?.id
                    context.subscriptionsDataStore.edit { mutable ->
                        val targetKey = stringPreferencesKey(subscriptionScopeKeyName(migrationTargetId))
                        if (mutable[targetKey] == null) {
                            mutable[targetKey] = legacyRaw
                        }
                        mutable.remove(legacyStorageKey)
                    }
                    if (migrationTargetId == activeAccountId) {
                        raw = legacyRaw
                    }
                }

                val parsed = if (!raw.isNullOrBlank()) parse(raw) else emptyList()
                if (currentActiveAccountId == activeAccountId) {
                    updateLocalState(parsed)
                }
            }.onFailure {
                android.util.Log.e("Subscriptions", "Error leyendo suscripciones ($activeAccountId): ${it.message}")
                if (currentActiveAccountId == activeAccountId) {
                    updateLocalState(emptyList())
                }
            }
        }
    }

    private suspend fun mutateScopeAndPersist(
        targetAccountId: String?,
        transform: (List<ArtistSubscription>) -> List<ArtistSubscription>
    ) {
        val scopeKey = stringPreferencesKey(subscriptionScopeKeyName(targetAccountId))
        ioMutex.withLock {
            val baseList = if (currentActiveAccountId == targetAccountId) {
                _subscriptions.value
            } else {
                val raw = runSuspendCatching {
                    context.subscriptionsDataStore.data.first()[scopeKey]
                }.getOrNull()
                if (!raw.isNullOrBlank()) parse(raw) else emptyList()
            }
            val updated = transform(baseList)
            if (currentActiveAccountId == targetAccountId) {
                updateLocalState(updated)
            }
            runSuspendCatching {
                context.subscriptionsDataStore.edit { prefs -> prefs[scopeKey] = serialize(updated) }
            }.onFailure {
                android.util.Log.e("Subscriptions", "Error guardando suscripciones ($targetAccountId): ${it.message}")
            }
        }
    }

    private suspend fun persistForScope(targetAccountId: String?, list: List<ArtistSubscription>) {
        val scopeKey = stringPreferencesKey(subscriptionScopeKeyName(targetAccountId))
        ioMutex.withLock {
            if (currentActiveAccountId == targetAccountId) {
                updateLocalState(list)
            }
            runSuspendCatching {
                context.subscriptionsDataStore.edit { prefs -> prefs[scopeKey] = serialize(list) }
            }.onFailure {
                android.util.Log.e("Subscriptions", "Error guardando suscripciones ($targetAccountId): ${it.message}")
            }
        }
    }

    private fun serialize(list: List<ArtistSubscription>): String {
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("thumbnailUrl", item.thumbnailUrl)
                    put("subscribedAt", item.subscribedAt)
                }
            )
        }
        return array.toString()
    }

    private fun parse(raw: String): List<ArtistSubscription> {
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isBlank()) continue
                add(
                    ArtistSubscription(
                        id = id,
                        name = obj.optString("name"),
                        thumbnailUrl = obj.optString("thumbnailUrl"),
                        subscribedAt = obj.optLong("subscribedAt")
                    )
                )
            }
        }
    }
}
