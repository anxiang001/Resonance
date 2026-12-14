package app.resonance

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.util.UUID

class MigrationTest {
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
            val db=Room.databaseBuilder(c,LibraryDb::class.java,name).addMigrations(LibraryDb.migrate1To2).build()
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
