package com.soundly.ai.chat

import com.soundly.ai.ModelTool
import com.soundly.ai.ModelTool.Input
import com.soundly.ai.PlaylistRequest
import com.soundly.ai.SessionRefinement
import com.soundly.ai.ToolCall

/**
 * Lo que Soundly puede hacer, contado para que el modelo elija. Lo que el modelo pide se convierte en el mismo
 * [ChatCommand] que daría una frase bien entendida, y pasa por las mismas comprobaciones: el catálogo decide
 * si una canción existe, y borrar siempre se confirma.
 */
internal object ChatTools {
    private val where = Input("where", "", options = listOf("now", "next", "queue", "show"))
    private val count = Input("count", "how many songs, only if they said a number", isNumber = true)
    private val avoid = Input("avoid", "what they do not want in it")
    private val ideas = Input("artists", "6 real artists that fit it and this listener")

    val all: List<ModelTool> = listOf(
        ModelTool(
            "play_mix",
            "Music you choose for a mood, moment, genre, era, or just something they would like.",
            listOf(Input("idea", "what it is about, in their words", isRequired = true), ideas, Input("title", "2 to 4 words"), avoid, where, count),
        ),
        ModelTool(
            "play_artist",
            "Songs by artists they named.",
            listOf(Input("names", "the artists", isRequired = true), Input("wish", "extra detail such as sad or live"), where, count),
        ),
        ModelTool("play_song", "One specific song.", listOf(Input("title", "", isRequired = true), Input("artist", ""), where)),
        ModelTool("play_album", "A whole album.", listOf(Input("title", "empty for the newest one"), Input("artist", ""), where)),
        ModelTool("find_by_lyrics", "A song they only remember some words of.", listOf(Input("words", "", isRequired = true), where)),
        ModelTool("more_like_this", "Add songs like the one playing.", listOf(Input("same_artist", "", options = listOf("yes", "no")), count)),
        ModelTool(
            "make_playlist",
            "Create and save a playlist.",
            listOf(Input("idea", "what it is about", isRequired = true), Input("name", ""), Input("only_by", "artists they named, if any"), ideas, avoid, count),
        ),
        ModelTool(
            "my_playlists",
            "Playlists they already have.",
            listOf(Input("action", "", options = listOf("play", "queue", "list", "add_current_song", "add_shown_music", "delete"), isRequired = true), Input("name", "")),
        ),
        ModelTool(
            "adjust",
            "Change the music you last suggested or what comes next.",
            listOf(Input("change", "", options = listOf("calmer", "more_energy", "more_new", "more_familiar", "other"), isRequired = true), Input("wish", "what they asked to change")),
        ),
        ModelTool(
            "player",
            "Control the player or the current song.",
            listOf(
                Input(
                    "action", "",
                    options = listOf("play", "pause", "next", "previous", "like", "dislike", "shuffle", "repeat_song", "louder", "quieter", "lyrics", "video", "download", "share", "clear_queue", "save_queue"),
                    isRequired = true,
                ),
            ),
        ),
        ModelTool("remove_artist", "Take an artist out of what comes next.", listOf(Input("name", "", isRequired = true))),
        ModelTool("sleep_timer", "Stop the music later.", listOf(Input("minutes", "0 to cancel it", isNumber = true, isRequired = true))),
        ModelTool(
            "direct",
            "You take over as their DJ and keep choosing music by themes.",
            listOf(Input("action", "", options = listOf("start", "change_theme", "stop"), isRequired = true), Input("wish", "what they want it to be about, if they said")),
        ),
        ModelTool(
            "remember",
            "Keep a taste they told you.",
            listOf(Input("name", "artist or genre", isRequired = true), Input("feeling", "", options = listOf("love", "never_play", "forget"), isRequired = true)),
        ),
        ModelTool(
            "history",
            "Show what they listened to.",
            listOf(Input("period", "", options = listOf("last", "today", "yesterday", "week", "month"), isRequired = true), Input("most_played", "", options = listOf("yes", "no"))),
        ),
        ModelTool("get_help", "They may hurt themselves or are in danger. Use it instead of music."),
    )

    /** Un modelo pequeño escribe a veces "playSong" o "play_songs": se acepta si no hay duda de cuál es. */
    private fun toolNamed(name: String): String? {
        val key = name.simple()
        if (key.length < 4) return null
        return all.firstOrNull { it.name.simple() == key }?.name
            ?: all.filter { tool -> tool.name.simple().let { key.startsWith(it) || it.startsWith(key) } }.singleOrNull()?.name
    }

    private fun String.simple() = lowercase().filter(Char::isLetterOrDigit)

    /** La orden que corresponde a [call]; nula si la herramienta no existe o le falta lo principal. */
    fun toCommand(call: ToolCall, defaultTarget: MusicTarget): ChatCommand? {
        fun input(name: String): String? = call.inputs[name]?.trim(' ', '"', '«', '»', '.')?.takeIf { it.isNotEmpty() && it.length <= MAX_INPUT }
        fun option(name: String): String = input(name).orEmpty().simple()
        fun isYes(name: String) = option(name) in setOf("yes", "true", "si", "sí")
        fun names(name: String): List<String> =
            input(name)?.split(',', ';')?.map { it.trim(' ', '[', ']', '"', '\'') }?.filter { it.length in 2..40 }?.distinctBy { it.lowercase() }?.take(MAX_NAMES).orEmpty()

        val target = when (option("where")) {
            "now" -> MusicTarget.PLAY
            "next" -> MusicTarget.UP_NEXT
            "queue" -> MusicTarget.QUEUE
            "show" -> MusicTarget.SHOW
            else -> defaultTarget
        }
        val count = input("count")?.toDoubleOrNull()?.toInt()?.takeIf { it in 1..MAX_SONGS }
        // "Sin …" es como ya se dice en una petición: lo que se quita sale de ahí y no de las ideas del modelo.
        fun about(idea: String) = input("avoid")?.let { "$idea, sin $it" } ?: idea

        return when (toolNamed(call.name)) {
            "play_mix" -> {
                val artists = names("artists")
                val idea = input("idea") ?: input("title") ?: return null
                ChatCommand.Music(about(idea), target = target, count = count, ideas = MusicIdeas(artists, input("title")))
            }
            "play_artist" -> {
                val artists = names("names").ifEmpty { names("artists") }.ifEmpty { return null }
                byArtists(artists, input("wish"), target, count, playlist = null)
            }
            "play_song" -> ChatCommand.SingleSong(input("title") ?: return null, target, input("artist"))
            "play_album" -> {
                val title = input("title")
                val artist = input("artist")
                when {
                    title != null -> ChatCommand.Album(listOfNotNull(title, artist).joinToString(" de "), target = target)
                    artist != null -> ChatCommand.Album(artist, mayBeArtist = true, latest = true, target = target)
                    else -> null
                }
            }
            "find_by_lyrics" -> ChatCommand.SongByLyrics(input("words") ?: return null, target)
            "more_like_this" -> ChatCommand.MoreLikeCurrent(isYes("same_artist"), count)
            "make_playlist" -> {
                val playlist = PlaylistRequest(input("name"))
                val artists = names("only_by")
                val idea = input("idea") ?: input("name")
                when {
                    artists.isNotEmpty() -> byArtists(artists, null, MusicTarget.SHOW, count, playlist)
                    idea != null ->
                        ChatCommand.Music(about(idea), target = MusicTarget.SHOW, playlist = playlist, count = count, ideas = MusicIdeas(names("artists"), playlist.name))
                    else -> null
                }
            }
            "my_playlists" -> {
                val name = input("name")
                when (option("action")) {
                    "play" -> ChatCommand.OwnPlaylist(name, MusicTarget.PLAY, fallback = null)
                    "queue" -> ChatCommand.OwnPlaylist(name, MusicTarget.QUEUE, fallback = null)
                    "list" -> ChatCommand.MyPlaylists
                    "addcurrentsong" -> ChatCommand.AddCurrentToPlaylist(name ?: return null)
                    "addshownmusic" -> ChatCommand.AddToPlaylist(wanted = null, playlist = name ?: return null)
                    "delete" -> ChatCommand.DeletePlaylist(name ?: return null)
                    else -> null
                }
            }
            "adjust" -> {
                val kind = when (option("change")) {
                    "calmer" -> SessionRefinement.CALMER
                    "moreenergy" -> SessionRefinement.MORE_ENERGY
                    "morenew" -> SessionRefinement.MORE_NEW
                    "morefamiliar" -> SessionRefinement.MORE_FAMILIAR
                    else -> null
                }
                val wish = input("wish") ?: input("change")?.takeIf { kind == null && option("change") != "other" }
                if (wish == null && kind == null) null else ChatCommand.Refine(wish.orEmpty(), kind)
            }
            "player" -> player(option("action"))
            "remove_artist" -> ChatCommand.Remove(input("name") ?: return null, fromQueue = true)
            "sleep_timer" -> input("minutes")?.toDoubleOrNull()?.toInt()?.let { minutes ->
                when (minutes) {
                    0 -> ChatCommand.CancelSleepTimer
                    in 1..MAX_MINUTES -> ChatCommand.SleepTimer(minutes)
                    else -> null
                }
            }
            "direct" -> when (option("action")) {
                "stop" -> ChatCommand.StopDirecting
                "changetheme" -> input("wish")?.let(ChatCommand::DirectAbout) ?: ChatCommand.ChangeTheme
                else -> input("wish")?.let(ChatCommand::DirectAbout) ?: ChatCommand.Direct
            }
            "remember" -> {
                val name = input("name") ?: return null
                when (option("feeling")) {
                    "love" -> ChatCommand.Remember(name, liked = true)
                    "neverplay" -> ChatCommand.Remember(name, liked = false)
                    "forget" -> ChatCommand.Forget(name)
                    else -> null
                }
            }
            "history" -> {
                val period = Period.entries.firstOrNull { it.name.lowercase() == option("period") } ?: return null
                ChatCommand.History(period, isYes("most_played"), MusicTarget.SHOW)
            }
            "get_help" -> ChatCommand.Talk(TalkKind.IN_DANGER)
            else -> null
        }
    }

    private fun byArtists(names: List<String>, wish: String?, target: MusicTarget, count: Int?, playlist: PlaylistRequest?): ChatCommand.Music {
        val subject = names.joinToString(" y ")
        return ChatCommand.Music(listOfNotNull(wish, subject).joinToString(" de "), names, subject, rest = wish.orEmpty(), target, playlist, count)
    }

    private fun player(action: String): ChatCommand? = when (action) {
        "play" -> ChatCommand.Resume()
        "pause" -> ChatCommand.Pause
        "next" -> ChatCommand.Next
        "previous" -> ChatCommand.Previous
        "like" -> ChatCommand.Like(true)
        "dislike" -> ChatCommand.DislikeCurrent
        "shuffle" -> ChatCommand.Shuffle(true)
        "repeatsong" -> ChatCommand.Repeat(RepeatKind.ONE)
        "louder" -> ChatCommand.Volume(up = true)
        "quieter" -> ChatCommand.Volume(up = false)
        "lyrics" -> ChatCommand.ShowLyrics
        "video" -> ChatCommand.Video(true)
        "download" -> ChatCommand.Download(onlyCurrent = true)
        "share" -> ChatCommand.Share
        "clearqueue" -> ChatCommand.ClearQueue
        "savequeue" -> ChatCommand.SaveQueue(null)
        else -> null
    }

    private const val MAX_INPUT = 160
    private const val MAX_NAMES = 6
    private const val MAX_SONGS = 100
    private const val MAX_MINUTES = 720
}
