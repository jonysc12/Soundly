package com.soundly.cloud

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongRadioParserTest {
    private fun renderer(id: String, title: String, isVideo: Boolean = false) = """
        {"videoId":"$id","title":{"runs":[{"text":"$title"}]},"longBylineText":{"runs":[{"text":"Artista"}]},
         "lengthText":{"runs":[{"text":"3:20"}]},
         "navigationEndpoint":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":
         {"musicVideoType":"${if (isVideo) "MUSIC_VIDEO_TYPE_OMV" else "MUSIC_VIDEO_TYPE_ATV"}"}}}}}"""

    private fun queue(vararg items: String) = JSONObject(
        """{"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[
           {"tabRenderer":{"content":{"musicQueueRenderer":{"content":{"playlistPanelRenderer":{"contents":[${items.joinToString(",")}]}}}}}}]}}}}}""",
    )

    private fun single(id: String, title: String) = """{"playlistPanelVideoRenderer":${renderer(id, title)}}"""

    private fun pair(song: String, video: String) = """{"playlistPanelVideoWrapperRenderer":{
        "primaryRenderer":{"playlistPanelVideoRenderer":${renderer(song, "Canción")}},
        "counterpart":[{"counterpartRenderer":{"playlistPanelVideoRenderer":${renderer(video, "Vídeo", isVideo = true)}}}]}}"""

    @Test
    fun `the seed is described but left out of the radio`() {
        val json = queue(single("aaaaaaaaaaa", "Semilla"), single("bbbbbbbbbbb", "Otra"))
        assertEquals("Semilla", SongRadioParser.seed(json, "aaaaaaaaaaa")?.title)
        assertEquals(listOf("bbbbbbbbbbb"), SongRadioParser.parse(json, "aaaaaaaaaaa").map { it.id })
    }

    @Test
    fun `a link to the video gives the video and not its studio version`() {
        val json = queue(pair(song = "aaaaaaaaaaa", video = "ccccccccccc"))
        assertEquals("ccccccccccc", SongRadioParser.seed(json, "ccccccccccc")?.id)
        assertEquals(listOf("aaaaaaaaaaa"), SongRadioParser.parse(json, "zzzzzzzzzzz").map { it.id })
    }

    @Test
    fun `a video without radio has no seed`() {
        assertNull(SongRadioParser.seed(queue(single("bbbbbbbbbbb", "Otra")), "aaaaaaaaaaa"))
        assertNull(SongRadioParser.seed(JSONObject("{}"), "aaaaaaaaaaa"))
    }
}
