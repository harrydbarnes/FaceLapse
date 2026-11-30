package com.facelapse.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.facelapse.app.di.DatabaseModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectRecoveryTest {
    @Test fun bothHistoricalVersionFourLayoutsKeepProjectsAndPhotos() = runBlocking {
        // The instrumentation package has its own database directory.
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val context = object : android.content.ContextWrapper(target) {
            override fun getApplicationContext(): Context = this
            override fun getDatabasePath(name: String) = target.getDatabasePath("migration-test-$name")
            override fun deleteDatabase(name: String) = SQLiteDatabase.deleteDatabase(getDatabasePath(name))
        }
        for (hasEmbedding in listOf(false, true)) {
            context.deleteDatabase("facelapse.db")
            SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("facelapse.db").also { it.parentFile!!.mkdirs() }, null).use { old ->
                val optional = if (hasEmbedding) ", targetEmbedding BLOB" else ""
                old.execSQL("CREATE TABLE projects (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, createdAt INTEGER NOT NULL, isDateOverlayEnabled INTEGER NOT NULL, fps REAL NOT NULL, exportAsGif INTEGER NOT NULL, faceScale REAL NOT NULL, aspectRatio TEXT NOT NULL$optional)")
                old.execSQL("CREATE TABLE photos (id TEXT NOT NULL PRIMARY KEY, projectId TEXT NOT NULL, originalUri TEXT NOT NULL, timestamp INTEGER NOT NULL, sortOrder INTEGER NOT NULL, isProcessed INTEGER NOT NULL, faceX REAL, faceY REAL, faceWidth REAL, faceHeight REAL, rotation INTEGER NOT NULL, FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE)")
                old.execSQL("CREATE INDEX index_photos_projectId ON photos(projectId)")
                old.execSQL("INSERT INTO projects(id,name,createdAt,isDateOverlayEnabled,fps,exportAsGif,faceScale,aspectRatio) VALUES('p','Baby photos',1,1,2.5,0,0.4,'9:16')")
                old.execSQL("INSERT INTO photos VALUES('f','p','content://previous/photo',2,7,1,10,12,22,24,90)")
                old.version = 4
            }
            val db = DatabaseModule.provideDatabase(context)
            try {
                val project = db.projectDao().getProjectById("p")!!
                assertEquals("Baby photos", project.name)
                assertEquals(2.5f, project.fps, 0f)
                val photo = db.photoDao().getPhotosForProjectList("p").single()
                assertEquals("content://previous/photo", photo.originalUri)
                assertEquals(7, photo.sortOrder)
                assertEquals(90, photo.rotation)
                assertEquals(22f, photo.faceWidth!!, 0f)
            } finally { db.close(); context.deleteDatabase("facelapse.db") }
        }
    }
}
