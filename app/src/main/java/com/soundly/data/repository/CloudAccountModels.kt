package com.soundly.data.repository

import androidx.compose.runtime.Immutable
import com.soundly.cloud.YouTubeProfile
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

const val GUEST_CLOUD_ACCOUNT_ID = "guest"

/** Cuenta de YouTube Music guardada localmente para alternar entre sesiones sin reingresar cookies. */
@Immutable
data class SavedYouTubeAccount(
    val id: String,
    val name: String,
    val email: String? = null,
    val avatarUrl: String = "",
    val cookies: String,
    val addedAt: Long = 0L,
    val lastUsedAt: Long = 0L,
)

/**
 * Serializa y gestiona la lista local de cuentas de YouTube Music sin depender de APIs Android
 * para que pueda validarse también en pruebas unitarias de JVM.
 */
object SavedYouTubeAccountCodec {
    private const val FIELD_SEPARATOR = "|"
    private const val RECORD_SEPARATOR = "\n"

    fun deriveAccountId(
        email: String?,
        name: String?,
        cookies: String,
    ): String {
        val cleanEmail = email?.trim()?.lowercase().orEmpty()
        if (cleanEmail.isNotEmpty()) return "yt_mail_${sha256Prefix(cleanEmail)}"
        val sapisid = extractCookieToken(cookies, "SAPISID")
            ?: extractCookieToken(cookies, "__Secure-3PAPISID")
            ?: extractCookieToken(cookies, "SID")
        if (!sapisid.isNullOrBlank()) return "yt_sid_${sha256Prefix(sapisid)}"
        val cleanName = name?.trim()?.lowercase().orEmpty()
        if (cleanName.isNotEmpty()) return "yt_name_${sha256Prefix(cleanName)}"
        return "yt_tok_${sha256Prefix(cookies)}"
    }

    fun encode(accounts: List<SavedYouTubeAccount>): String =
        accounts.joinToString(RECORD_SEPARATOR) { acc ->
            listOf(
                enc(acc.id),
                enc(acc.name),
                enc(acc.email.orEmpty()),
                enc(acc.avatarUrl),
                enc(acc.cookies),
                acc.addedAt.toString(),
                acc.lastUsedAt.toString(),
            ).joinToString(FIELD_SEPARATOR)
        }

    fun decode(raw: String?): List<SavedYouTubeAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(RECORD_SEPARATOR).mapNotNull { line ->
            val parts = line.split(FIELD_SEPARATOR)
            if (parts.size < 7) return@mapNotNull null
            val id = dec(parts[0]) ?: return@mapNotNull null
            val cookies = dec(parts[4]) ?: return@mapNotNull null
            if (id.isBlank() || cookies.isBlank()) return@mapNotNull null
            SavedYouTubeAccount(
                id = id,
                name = dec(parts[1]).orEmpty().ifBlank { "YouTube Music" },
                email = dec(parts[2])?.takeIf { it.isNotBlank() },
                avatarUrl = dec(parts[3]).orEmpty(),
                cookies = cookies,
                addedAt = parts[5].toLongOrNull() ?: 0L,
                lastUsedAt = parts[6].toLongOrNull() ?: 0L,
            )
        }
    }

    /** Inserta o actualiza la cuenta correspondiente a [cookies] y devuelve el par `(listaActualizada, cuentaActiva)`. */
    fun upsertAccount(
        existing: List<SavedYouTubeAccount>,
        profile: YouTubeProfile?,
        cookies: String,
        now: Long = System.currentTimeMillis(),
    ): Pair<List<SavedYouTubeAccount>, SavedYouTubeAccount> {
        val candidateId = deriveAccountId(profile?.email, profile?.name, cookies)
        val cleanEmail = profile?.email?.trim()?.takeIf { it.isNotBlank() }
        val match = existing.firstOrNull { acc ->
            acc.id == candidateId ||
                (!cleanEmail.isNullOrBlank() && acc.email.equals(cleanEmail, ignoreCase = true)) ||
                acc.cookies == cookies
        }
        val mergedId = match?.id?.takeIf {
            !it.startsWith("yt_tok_") || candidateId.startsWith("yt_tok_")
        } ?: candidateId

        val updated = SavedYouTubeAccount(
            id = mergedId,
            name = profile?.name?.takeIf { it.isNotBlank() } ?: match?.name ?: "YouTube Music",
            email = cleanEmail ?: match?.email,
            avatarUrl = profile?.avatarUrl?.takeIf { it.isNotBlank() } ?: match?.avatarUrl.orEmpty(),
            cookies = cookies,
            addedAt = match?.addedAt?.takeIf { it > 0L } ?: now,
            lastUsedAt = now,
        )
        val nextList = (listOf(updated) + existing.filterNot {
            it.id == mergedId || (match != null && it.id == match.id)
        }).sortedByDescending { it.lastUsedAt }
        return nextList to updated
    }

    fun updateProfile(
        accounts: List<SavedYouTubeAccount>,
        accountId: String,
        cookies: String,
        profile: YouTubeProfile,
    ): List<SavedYouTubeAccount> = accounts.map { account ->
        if (account.id != accountId || account.cookies != cookies) {
            account
        } else {
            account.copy(
                name = profile.name.takeIf(String::isNotBlank) ?: account.name,
                email = profile.email?.trim()?.takeIf(String::isNotBlank) ?: account.email,
                avatarUrl = profile.avatarUrl.takeIf(String::isNotBlank) ?: account.avatarUrl,
            )
        }
    }

    private fun extractCookieToken(cookies: String, key: String): String? =
        cookies.split(';')
            .asSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun sha256Prefix(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun enc(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun dec(encoded: String): String? = runCatching {
        String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8)
    }.getOrNull()
}
