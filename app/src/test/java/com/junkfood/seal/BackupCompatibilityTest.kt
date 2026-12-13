package com.junkfood.seal

import com.junkfood.seal.database.backup.BackupUtil
import com.junkfood.seal.database.backup.BackupUtil.decodeToBackup
import com.junkfood.seal.database.objects.CommandTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCompatibilityTest {
    @Test
    fun templatesRoundTrip() {
        val templates = listOf(CommandTemplate(7, "音频", "--extract-audio\n--audio-format opus"))
        val json = BackupUtil.exportTemplatesToJson(templates, emptyList())
        val backup = json.decodeToBackup().getOrThrow()
        assertEquals(templates, backup.templates)
        assertTrue(backup.shortcuts!!.isEmpty())
    }

    @Test
    fun readsPartialBackupAndIgnoresAdditionalFields() {
        val json = """{"templates":[{"id":2,"name":"mp4","template":"-f mp4"}],"extra":true}"""
        assertEquals("-f mp4", json.decodeToBackup().getOrThrow().templates!!.single().template)
        assertTrue("{".decodeToBackup().isFailure)
    }
}
