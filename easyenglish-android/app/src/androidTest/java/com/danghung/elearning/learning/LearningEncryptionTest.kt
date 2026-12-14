package com.danghung.elearning.learning

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LearningEncryptionTest {
    @Test fun cacheIsEncryptedAndReopensUsingKeystoreKey() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="learning-encryption-test.db"
        context.deleteDatabase(name)
        var database=LearningCache.createDatabase(context,name)
        try {
            database.cache().put(LearningCacheEntry("alice","HIGHLIGHTS","1","private meaning"))
            database.openHelper.writableDatabase.query("PRAGMA cipher_version").use { cursor ->
                assertTrue(cursor.moveToFirst()); assertTrue(cursor.getString(0).isNotBlank())
            }
            assertNull(database.cache().get("bob","HIGHLIGHTS","1"))
            database.close()
            val header=context.getDatabasePath(name).inputStream().use { stream -> ByteArray(16).also { stream.read(it) } }
            assertNotEquals("SQLite format 3\u0000",String(header,Charsets.US_ASCII))
            database=LearningCache.createDatabase(context,name)
            assertEquals("private meaning",database.cache().get("alice","HIGHLIGHTS","1")?.payload)
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
