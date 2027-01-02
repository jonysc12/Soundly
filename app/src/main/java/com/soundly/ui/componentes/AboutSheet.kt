package com.soundly.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Html
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.soundly.BuildConfig
import com.soundly.R
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiSheetState
import androidx.compose.material.icons.rounded.Close
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private data class DeveloperProfile(
    val displayName: String,
    val avatarUrl: String,
    val isLoading: Boolean
)

internal object AboutProfileCache {
    private const val PREFS_NAME = "about_profiles_cache"
    private val CACHE_TTL_MS = TimeUnit.HOURS.toMillis(6)

    const val DEV1_URL = "https://t.me/mrch_8_dev"
    const val DEV1_FALLBACK_NAME = "ᒍᑎYᔕ"
    const val DEV1_FALLBACK_AVATAR = "https://t.me/i/userpic/320/mrch_8_dev.jpg"

    const val DEV2_URL = "https://t.me/korvex_git"
    const val DEV2_FALLBACK_NAME = "Korvex"
    const val DEV2_FALLBACK_AVATAR = "https://t.me/i/userpic/320/korvex_git.jpg"

    data class CachedEntry(
        val displayName: String,
        val avatarUrl: String,
        val updatedAtMs: Long,
    )

    private val memoryCache = ConcurrentHashMap<String, CachedEntry>()

    fun getCached(context: Context, profileUrl: String): CachedEntry? {
        memoryCache[profileUrl]?.let { return it }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString("name_$profileUrl", null)?.takeIf { it.isNotBlank() } ?: return null
        val avatar = prefs.getString("avatar_$profileUrl", null)?.takeIf { it.isNotBlank() } ?: return null
        val updatedAt = prefs.getLong("ts_$profileUrl", 0L)
        return CachedEntry(name, avatar, updatedAt).also { memoryCache[profileUrl] = it }
    }

    fun isFresh(entry: CachedEntry?): Boolean {
        if (entry == null || entry.updatedAtMs <= 0L) return false
        val age = System.currentTimeMillis() - entry.updatedAtMs
        return age in 0 until CACHE_TTL_MS
    }

    private fun saveCached(context: Context, profileUrl: String, name: String, avatarUrl: String): CachedEntry {
        val now = System.currentTimeMillis()
        val entry = CachedEntry(name, avatarUrl, now)
        memoryCache[profileUrl] = entry
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("name_$profileUrl", name)
            .putString("avatar_$profileUrl", avatarUrl)
            .putLong("ts_$profileUrl", now)
            .apply()
        preloadAvatar(context, avatarUrl)
        return entry
    }

    fun preloadAvatar(context: Context, avatarUrl: String) {
        if (avatarUrl.isBlank()) return
        runCatching {
            val appContext = context.applicationContext
            appContext.imageLoader.enqueue(
                ImageRequest.Builder(appContext)
                    .data(avatarUrl)
                    .memoryCacheKey(avatarUrl)
                    .diskCacheKey(avatarUrl)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
            )
        }
    }

    suspend fun getOrFetch(
        context: Context,
        profileUrl: String,
        fallbackName: String,
        fallbackAvatarUrl: String,
        forceRefresh: Boolean = false,
    ): CachedEntry = withContext(Dispatchers.IO) {
        val existing = getCached(context, profileUrl)
        if (!forceRefresh && isFresh(existing) && existing != null) {
            preloadAvatar(context, existing.avatarUrl)
            return@withContext existing
        }
        val fetched = fetchTelegramProfileFromNetwork(profileUrl, fallbackName, fallbackAvatarUrl)
        if (fetched != null) {
            saveCached(context, profileUrl, fetched.first, fetched.second)
        } else if (existing != null) {
            preloadAvatar(context, existing.avatarUrl)
            existing
        } else {
            saveCached(context, profileUrl, fallbackName, fallbackAvatarUrl)
        }
    }

    suspend fun warmUp(context: Context) = coroutineScope {
        val d1 = async { getOrFetch(context, DEV1_URL, DEV1_FALLBACK_NAME, DEV1_FALLBACK_AVATAR) }
        val d2 = async { getOrFetch(context, DEV2_URL, DEV2_FALLBACK_NAME, DEV2_FALLBACK_AVATAR) }
        d1.await()
        d2.await()
    }
}

private suspend fun fetchTelegramProfileFromNetwork(
    profileUrl: String,
    fallbackName: String,
    fallbackAvatarUrl: String
): Pair<String, String>? = withContext(Dispatchers.IO) {
    runCatching {
        val connection = (URL(profileUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4500
            readTimeout = 4500
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
            )
        }
        try {
            if (connection.responseCode in 200..299) {
                val html = connection.inputStream.bufferedReader().use { reader ->
                    val sb = StringBuilder()
                    val buf = CharArray(4096)
                    var total = 0
                    while (total < 32_768) {
                        val read = reader.read(buf)
                        if (read <= 0) break
                        sb.append(buf, 0, read)
                        total += read
                        if (sb.contains("</head>", ignoreCase = true)) break
                    }
                    sb.toString()
                }
                val titleRegex = Regex(
                    """<meta\s+property=["']og:title["']\s+content=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                )
                val imageRegex = Regex(
                    """<meta\s+property=["']og:image["']\s+content=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                )
                val rawTitle = titleRegex.find(html)?.groupValues?.getOrNull(1)
                val rawImage = imageRegex.find(html)?.groupValues?.getOrNull(1)

                val decodedTitle = rawTitle?.let {
                    Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim()
                }
                val validName = decodedTitle?.takeIf {
                    it.isNotBlank() &&
                        !it.startsWith("Telegram: Contact", ignoreCase = true) &&
                        !it.equals("Telegram", ignoreCase = true)
                } ?: fallbackName

                val validAvatar = rawImage?.takeIf {
                    it.startsWith("http", ignoreCase = true) &&
                        !it.contains("telegram_logo", ignoreCase = true)
                } ?: fallbackAvatarUrl

                Pair(validName, validAvatar)
            } else {
                null
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}

/**
 * Sobrecarga de compatibilidad que crea y abre un [MochiSheetState] automáticamente.
 */
@Composable
fun AboutSheet(
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberMochiSheetState(
        detents = listOf(MochiSheetDetent.Large)
    )
    LaunchedEffect(Unit) {
        sheetState.show()
    }
    AboutMochiSheet(
        state = sheetState,
        onDismiss = onDismissRequest
    )
}

/**
 * Hoja "Acerca de Soundly" construida con el mismo [MochiSheet] que se usa en la pantalla de Tema.
 */
@Composable
fun AboutMochiSheet(
    state: MochiSheetState,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {}
) {
    val context = LocalContext.current
    val closeDesc = stringResource(R.string.button_close)

    val dev1Url = AboutProfileCache.DEV1_URL
    val dev1FallbackName = AboutProfileCache.DEV1_FALLBACK_NAME
    val dev1FallbackAvatar = AboutProfileCache.DEV1_FALLBACK_AVATAR

    val dev2Url = AboutProfileCache.DEV2_URL
    val dev2FallbackName = AboutProfileCache.DEV2_FALLBACK_NAME
    val dev2FallbackAvatar = AboutProfileCache.DEV2_FALLBACK_AVATAR

    var dev1Profile by remember(context) {
        val cached = AboutProfileCache.getCached(context, dev1Url)
        mutableStateOf(
            DeveloperProfile(
                displayName = cached?.displayName ?: dev1FallbackName,
                avatarUrl = cached?.avatarUrl ?: dev1FallbackAvatar,
                isLoading = false
            )
        )
    }
    var dev2Profile by remember(context) {
        val cached = AboutProfileCache.getCached(context, dev2Url)
        mutableStateOf(
            DeveloperProfile(
                displayName = cached?.displayName ?: dev2FallbackName,
                avatarUrl = cached?.avatarUrl ?: dev2FallbackAvatar,
                isLoading = false
            )
        )
    }

    LaunchedEffect(context, state.isVisible) {
        if (!state.isVisible) return@LaunchedEffect
        val cached1 = AboutProfileCache.getCached(context, dev1Url)
        val cached2 = AboutProfileCache.getCached(context, dev2Url)
        if (cached1 != null) {
            dev1Profile = DeveloperProfile(cached1.displayName, cached1.avatarUrl, isLoading = false)
            AboutProfileCache.preloadAvatar(context, cached1.avatarUrl)
        }
        if (cached2 != null) {
            dev2Profile = DeveloperProfile(cached2.displayName, cached2.avatarUrl, isLoading = false)
            AboutProfileCache.preloadAvatar(context, cached2.avatarUrl)
        }
        if (AboutProfileCache.isFresh(cached1) && AboutProfileCache.isFresh(cached2)) {
            return@LaunchedEffect
        }
        val deferred1 = async { AboutProfileCache.getOrFetch(context, dev1Url, dev1FallbackName, dev1FallbackAvatar) }
        val deferred2 = async { AboutProfileCache.getOrFetch(context, dev2Url, dev2FallbackName, dev2FallbackAvatar) }

        val entry1 = deferred1.await()
        val entry2 = deferred2.await()

        dev1Profile = DeveloperProfile(displayName = entry1.displayName, avatarUrl = entry1.avatarUrl, isLoading = false)
        dev2Profile = DeveloperProfile(displayName = entry2.displayName, avatarUrl = entry2.avatarUrl, isLoading = false)
    }

    MochiSheet(
        state = state,
        modifier = modifier,
        onDismiss = onDismiss
    ) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = stringResource(R.string.settings_about_title),
                    actions = {
                        MochiBarIconButton(
                            onClick = { state.hide() },
                            modifier = Modifier.semantics { contentDescription = closeDesc }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = MochiTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
            }
        ) {
            // ── Hero Card de la App ──
            AboutHeroBanner()

            // ── Sección de Desarrolladores ──
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutSectionHeader(title = stringResource(R.string.about_section_development))

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MochiDefaults.groupedContainer(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        DeveloperProfileRow(
                            profile = dev1Profile,
                            handle = "@mrch_8_dev",
                            role = stringResource(R.string.about_dev_role_lead),
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dev1Url))) }
                            }
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                        )

                        DeveloperProfileRow(
                            profile = dev2Profile,
                            handle = "@korvex_git",
                            role = stringResource(R.string.about_dev_role_ui),
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dev2Url))) }
                            }
                        )
                    }
                }
            }

            // ── Sección de Comunidad y Enlaces ──
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutSectionHeader(title = stringResource(R.string.about_section_community))

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MochiDefaults.groupedContainer(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        CommunityLinkRow(
                            icon = Icons.Rounded.Send,
                            title = stringResource(R.string.about_community_telegram_title),
                            subtitle = stringResource(R.string.about_community_telegram_sub),
                            badgeText = stringResource(R.string.about_community_join),
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/Repo_Soundly"))
                                    )
                                }
                            }
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                        )

                        CommunityLinkRow(
                            icon = Icons.Rounded.Code,
                            title = stringResource(R.string.about_community_github_title),
                            subtitle = stringResource(R.string.about_community_github_sub),
                            badgeText = "GitHub",
                            iconTint = MaterialTheme.colorScheme.secondary,
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/jonysc12/Soundly")
                                        )
                                    )
                                }
                            }
                        )
                    }
                }
            }

            // ── Footer ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        modifier = Modifier.size(13.dp)
                    )
                    val year = remember { Calendar.getInstance().get(Calendar.YEAR).toString() }
                    Text(
                        text = stringResource(R.string.about_footer_copyright, year),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutHeroBanner() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.logo_soundly),
            contentDescription = stringResource(R.string.cd_soundly_logo),
            modifier = Modifier.size(84.dp),
            contentScale = ContentScale.Fit
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = MochiCapsule,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.about_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun AboutSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 14.dp)
    )
}

@Composable
private fun DeveloperProfileRow(
    profile: DeveloperProfile,
    handle: String,
    role: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.97f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Avatar con fondo tonal y carga limpia Material Expressive (sin shimmer ni bordes)
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (profile.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = accentColor
                    )
                } else {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(profile.avatarUrl)
                            .memoryCacheKey(profile.avatarUrl)
                            .diskCacheKey(profile.avatarUrl)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(true)
                            .build(),
                        contentDescription = profile.displayName,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentScale = ContentScale.Crop,
                        loading = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = accentColor
                                )
                            }
                        },
                        error = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(accentColor.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.size(18.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier
                        .padding(1.5.dp)
                        .fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Nombre obtenido del link con indicador limpio de carga (sin shimmer)
                AnimatedContent(
                    targetState = profile.displayName,
                    transitionSpec = {
                        fadeIn(tween(260)) togetherWith fadeOut(tween(180))
                    },
                    label = "DeveloperName"
                ) { name ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (profile.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = accentColor
                            )
                        }
                    }
                }

                Surface(
                    shape = MochiCapsule,
                    color = accentColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = handle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }

            Text(
                text = role,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CommunityLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String,
    iconTint: Color,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.97f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = MochiCapsule,
            color = iconTint.copy(alpha = 0.14f)
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = iconTint,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}
