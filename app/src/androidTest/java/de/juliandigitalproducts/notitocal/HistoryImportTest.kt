// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products
package de.juliandigitalproducts.notitocal

import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.juliandigitalproducts.notitocal.data.HistoryRecord
import de.juliandigitalproducts.notitocal.data.LogRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryImportTest {
  @Test fun restoringTheSameBackupDoesNotDuplicateEntriesOrScreenshots() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val file = File.createTempFile("history-test-", ".db", context.cacheDir)
    val isolated = object : ContextWrapper(context) {
      override fun getDatabasePath(name: String): File = file
    }
    val first = HistoryRecord(1000L, "MANUAL", text = "Meeting", status = "PENDING", hash = "a", screenshot = "a.png")
    val rows = listOf(first, first.copy(created = 2000L, hash = "b", screenshot = null), first)
    try {
      LogRepository(isolated).use { log ->
        assertEquals(file.canonicalPath, File(log.writableDatabase.path!!).canonicalPath)
        val result = log.importHistory(rows)
        assertEquals(2, result.added)
        assertEquals(setOf("a.png"), result.screenshotIds.keys)
        assertEquals("Meeting", log.get(result.screenshotIds.getValue("a.png"))?.text)
      }
      LogRepository(isolated).use { log ->
        assertEquals(LogRepository.HistoryImport(0, emptyMap()), log.importHistory(rows))
        assertEquals(2, log.count())
      }
    } finally {
      SQLiteDatabase.deleteDatabase(file)
    }
  }
}
