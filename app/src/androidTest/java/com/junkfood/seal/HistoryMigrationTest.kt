package com.junkfood.seal

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.database.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryMigrationTest {
    @Test
    fun versionFivePreservesHistoryWithoutGuessingTheDownloadDate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-${System.nanoTime()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                // Table definitions from the exported version 5 schema.
                db.execSQL("CREATE TABLE IF NOT EXISTS `DownloadedVideoInfo` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `videoTitle` TEXT NOT NULL, `videoAuthor` TEXT NOT NULL, `videoUrl` TEXT NOT NULL, `thumbnailUrl` TEXT NOT NULL, `videoPath` TEXT NOT NULL, `extractor` TEXT NOT NULL DEFAULT 'Unknown')")
                db.execSQL("CREATE TABLE IF NOT EXISTS `CommandTemplate` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `template` TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `CookieProfile` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `content` TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `OptionShortcut` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `option` TEXT NOT NULL)")
                db.execSQL(
                    "INSERT INTO DownloadedVideoInfo VALUES (42, 'Old', 'Test', 'local', '', 'old.mp4', 'Test')"
                )
                db.version = 5
            }
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                val dao = db.videoInfoDao()
                val old = dao.getInfoById(42)
                assertEquals("old.mp4", old.videoPath)
                assertEquals(0L, old.downloadedAtMillis)
                val new = old.copy(id = 43, videoPath = "new.mp4", downloadedAtMillis = 123456789L)
                dao.insert(new)
                assertEquals(new, dao.getInfoById(43))
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
