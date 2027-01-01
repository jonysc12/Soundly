package com.soundly.ai.chat

import com.soundly.R
import kotlin.random.Random

/**
 * Las distintas formas de decir lo mismo. Contestar siempre igual es lo que más suena a robot, así que
 * cada respuesta se elige al enviarla y no se repite la última que se usó.
 */
internal class ChatVoice(private val random: Random = Random.Default) {

    private val lastUsed = HashMap<Int, Int>()

    fun vary(text: ChatText): ChatText {
        val options = variants[text.res]
        val chosen = if (options == null) text.res else pick(text.res, options)
        return text.copy(res = chosen, args = text.args.map { if (it is ChatText) vary(it) else it })
    }

    private fun pick(original: Int, others: IntArray): Int {
        val fresh = (others.toList() + original).filter { it != lastUsed[original] }
        return fresh[random.nextInt(fresh.size)].also { lastUsed[original] = it }
    }

    companion object {
        /** Cada una lleva los mismos datos que la original. */
        val variants: Map<Int, IntArray> = mapOf(
            R.string.soundly_chat_paused to intArrayOf(R.string.soundly_chat_paused_2, R.string.soundly_chat_paused_3),
            R.string.soundly_chat_resumed to intArrayOf(R.string.soundly_chat_resumed_2, R.string.soundly_chat_resumed_3),
            R.string.soundly_chat_now_plays to intArrayOf(R.string.soundly_chat_now_plays_2, R.string.soundly_chat_now_plays_3),
            R.string.soundly_chat_next_done to intArrayOf(R.string.soundly_chat_next_done_2, R.string.soundly_chat_next_done_3),
            R.string.soundly_chat_playing to intArrayOf(R.string.soundly_chat_playing_2, R.string.soundly_chat_playing_3),
            R.string.soundly_chat_up_next to intArrayOf(R.string.soundly_chat_up_next_2, R.string.soundly_chat_up_next_3),
            R.string.soundly_chat_liked to intArrayOf(R.string.soundly_chat_liked_2, R.string.soundly_chat_liked_3),
            R.string.soundly_chat_disliked to intArrayOf(R.string.soundly_chat_disliked_2, R.string.soundly_chat_disliked_3),
            R.string.soundly_chat_timer_set to intArrayOf(R.string.soundly_chat_timer_set_2, R.string.soundly_chat_timer_set_3),
            R.string.soundly_chat_undone to intArrayOf(R.string.soundly_chat_undone_2, R.string.soundly_chat_undone_3),
            R.string.soundly_chat_welcome to intArrayOf(R.string.soundly_chat_welcome_2, R.string.soundly_chat_welcome_3),
            R.string.soundly_chat_playlist_ready to intArrayOf(R.string.soundly_chat_playlist_ready_2, R.string.soundly_chat_playlist_ready_3),
            R.string.soundly_chat_found_taste to intArrayOf(R.string.soundly_chat_found_taste_2, R.string.soundly_chat_found_taste_3),
            R.string.soundly_chat_nothing_found to intArrayOf(R.string.soundly_chat_nothing_found_2, R.string.soundly_chat_nothing_found_3),
            R.string.soundly_chat_feel_sad to intArrayOf(R.string.soundly_chat_feel_sad_2, R.string.soundly_chat_feel_sad_3),
            R.string.soundly_chat_feel_happy to intArrayOf(R.string.soundly_chat_feel_happy_2, R.string.soundly_chat_feel_happy_3),
            R.string.soundly_chat_feel_busy to intArrayOf(R.string.soundly_chat_feel_busy_2, R.string.soundly_chat_feel_busy_3),
            R.string.soundly_chat_feel_tired to intArrayOf(R.string.soundly_chat_feel_tired_2, R.string.soundly_chat_feel_tired_3),
            R.string.soundly_chat_talk_praise to intArrayOf(R.string.soundly_chat_talk_praise_2, R.string.soundly_chat_talk_praise_3),
            R.string.soundly_chat_talk_complaint to intArrayOf(R.string.soundly_chat_talk_complaint_2, R.string.soundly_chat_talk_complaint_3),
            R.string.soundly_chat_talk_bye to intArrayOf(R.string.soundly_chat_talk_bye_2, R.string.soundly_chat_talk_bye_3),
            R.string.soundly_chat_talk_joke to intArrayOf(R.string.soundly_chat_talk_joke_2, R.string.soundly_chat_talk_joke_3),
            R.string.soundly_chat_declined to intArrayOf(R.string.soundly_chat_declined_2, R.string.soundly_chat_declined_3),
            R.plurals.soundly_chat_found to intArrayOf(R.plurals.soundly_chat_found_2, R.plurals.soundly_chat_found_3),
            R.plurals.soundly_chat_queued to intArrayOf(R.plurals.soundly_chat_queued_2),
        )
    }
}
