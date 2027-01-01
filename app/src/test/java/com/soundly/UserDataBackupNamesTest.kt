package com.soundly

import com.soundly.data.repository.modernizeBackupNames
import org.junit.Assert.assertEquals
import org.junit.Test

class UserDataBackupNamesTest {

    @Test
    fun oldBackup_keepsAssistantSettingsDownloadsAndAlbums() {
        assertEquals(
            """{"soundly_ai_user_name":{"t":"s","v":"Ana"},"pinned":"playlist:soundly_downloads","album":"Soundly Cloud"}""",
            modernizeBackupNames(
                """{"orem_ai_user_name":{"t":"s","v":"Ana"},"pinned":"playlist:orem_downloads","album":"Orem Cloud"}""",
            ),
        )
        assertEquals("""{"v":"{\"album\":\"Soundly Cloud\"}"}""", modernizeBackupNames("""{"v":"{\"album\":\"Orem Cloud\"}"}"""))
    }

    @Test
    fun userNames_areNeverRewritten() {
        val playlist = """{"name":"Noche Orem","title":"Orem Cloud Sessions","artist":"Orem"}"""
        assertEquals(playlist, modernizeBackupNames(playlist))
    }
}
