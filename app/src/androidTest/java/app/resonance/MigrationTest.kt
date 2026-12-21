package app.resonance

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import android.net.Uri
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.util.UUID

class MigrationTest {
    @Test fun playlistArtOrderAndFolderIdentity()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,LibraryDb::class.java).build()
        try {
            val dao=db.library()
            val first=Song("content://media/external_primary/audio/media/11","Lion","Singer",35000,art="lion.jpg",folder="Music/Lion/",source=Scanner.MEDIA)
            val second=first.copy(uri="content://media/external_primary/audio/media/12",title="Sun",art="sun.jpg")
            dao.add(listOf(second,first))
            dao.editList(null,"Morning",null,first.uri)
            dao.link(Entry("Morning",second.uri))
            suspend fun art()=dao.groups(groupsFor(4)).first().single().art
            assertEquals("lion.jpg",art())
            dao.editList("Morning","Evening","sky.jpg")
            assertEquals("sky.jpg",art())
            assertEquals(listOf(first.uri,second.uri),dao.orderedUris(Browse(4,"Evening").sql(true)))
            dao.editList("Evening","Evening",null)
            assertEquals("lion.jpg",art())
            dao.remove("Evening",first.uri)
            assertEquals("sun.jpg",art())
            val group=dao.groups(groupsFor(5)).first().single()
            assertEquals("volume:external_primary",group.origin)
            val target=FolderTarget(group.origin,group.name)
            val base="content://com.android.externalstorage.documents/tree/primary%3AMusic"
            assertEquals(target.key,folderKey(base,"Music/Lion/"))
            assertTrue(target.matches(Uri.parse(base+"%2FLion")))
            assertFalse(target.matches(Uri.parse(base)))
            assertFalse(target.matches(Uri.parse(base+"%2FLions")))
            assertFalse(target.matches(Uri.parse(base+"%2FLion%2FSub")))
        }finally { db.close() }
    }
    @Test fun oldCollectionSurvives()=runBlocking {
        val runner=InstrumentationRegistry.getInstrumentation()
        val c=runner.targetContext
        val name="qa-"+UUID.randomUUID()+".db"
        val schema=runner.context.assets.open("app.resonance.LibraryDb/1.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("database")
        }
        try {
            c.openOrCreateDatabase(name,0,null).use { db->
                val entities=schema.getJSONArray("entities")
                for(i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i)
                    fun runSql(obj:JSONObject) {
                        db.execSQL(obj.getString("createSql").replace("${'$'}{TABLE_NAME}",entity.getString("tableName")))
                    }
                    runSql(entity)
                    val indices=entity.optJSONArray("indices")?:continue
                    for(k in 0 until indices.length()) runSql(indices.getJSONObject(k))
                }
                db.execSQL("INSERT INTO Stats VALUES ('song',1,19,12345,4,'lyrics',-50)")
                db.version=1
            }
            val db=Room.databaseBuilder(c,LibraryDb::class.java,name).addMigrations(LibraryDb.migrate1To2,LibraryDb.migrate2To3).build()
            try {
                val dao=db.library()
                assertEquals(Stats("song",true,19,12345,4,"lyrics",-50),dao.existing("song"))
                val record=FileHash("song",123,456,"digest")
                dao.rememberHash(record)
                assertEquals(record,dao.hash("song"))
            } finally {db.close()}
        } finally {c.deleteDatabase(name)}
    }
}
