package app.resonance

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import androidx.sqlite.db.*
import kotlinx.coroutines.flow.Flow

val Context.options by preferencesDataStore("options")

@Entity data class Stats(@PrimaryKey val uri:String,val favorite:Boolean=false,val plays:Int=0,
    val last:Long=0,val night:Int=0,val lyrics:String?=null,val offset:Long=0)
@Entity data class Playlist(@PrimaryKey val name:String,val cover:String?=null)
@Entity(primaryKeys=["name","uri"],indices=[Index("uri")])
data class Entry(val name:String,val uri:String,val addedAt:Long=System.currentTimeMillis())
@Entity data class SavedQueue(@PrimaryKey val slot:Int,val uri:String)
@Entity data class FileHash(@PrimaryKey val uri:String,val bytes:Long,val modified:Long,val sha:String)
@Entity data class Root(@PrimaryKey val path:String,val label:String)
data class Group(val name:String,val total:Int,val art:String?,val origin:String)
data class Stamp(val uri:String,val modified:Long,val bytes:Long,val custom:Boolean)
@Dao abstract class LibraryDao {
    @RawQuery(observedEntities=[Song::class,Stats::class,Entry::class])
    abstract fun page(q:SupportSQLiteQuery):Flow<List<Song>>
    @RawQuery(observedEntities=[Song::class,Entry::class,Playlist::class])
    abstract fun groups(q:SupportSQLiteQuery):Flow<List<Group>>
    @RawQuery abstract suspend fun orderedUris(q:SupportSQLiteQuery):List<String>
    @Query("SELECT * FROM FileHash WHERE uri=:uri") abstract suspend fun hash(uri:String):FileHash?
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun rememberHash(hash:FileHash)
    @Query("SELECT * FROM Song LIMIT :size OFFSET :start") abstract suspend fun chunk(size:Int,start:Int):List<Song>
    @Query("SELECT * FROM Entry") abstract suspend fun entries():List<Entry>
    @Query("SELECT * FROM Stats WHERE uri=:id") abstract suspend fun existing(id:String):Stats?
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun putStats(next:Stats)
    @Query("SELECT count(*) FROM Song") abstract fun total():Flow<Int>
    @Query("SELECT * FROM Song WHERE uri=:uri") abstract fun song(uri:String):Flow<Song?>
    @Query("SELECT * FROM Song WHERE uri=:uri") abstract suspend fun find(uri:String):Song?
    @Query("SELECT * FROM Stats WHERE uri=:uri") abstract fun stats(uri:String):Flow<Stats?>
    @Query("SELECT * FROM Playlist ORDER BY name") abstract fun lists():Flow<List<Playlist>>
    @Query("DELETE FROM Song WHERE uri IN (:ids)") abstract suspend fun unindex(ids:List<String>)
    @Query("SELECT * FROM Playlist WHERE name=:name") abstract suspend fun playlist(name:String):Playlist?
    @Query("UPDATE Playlist SET name=:next,cover=:art WHERE name=:name") abstract suspend fun changeList(name:String,next:String,art:String?)
    @Query("UPDATE Entry SET name=:next WHERE name=:name") abstract suspend fun changeEntries(name:String,next:String)
    @Transaction open suspend fun editList(old:String?,next:String,cover:String?,song:String?=null) {
        require(next.isNotBlank()){"请输入歌单名称"}
        if(old!=next) require(playlist(next)==null){"已经有同名歌单"}
        if(old==null) create(Playlist(next,cover))
        else {
            require(playlist(old)!=null){"歌单已不存在"}
            changeList(old,next,cover)
            if(old!=next) changeEntries(old,next)
        }
        if(song!=null)link(Entry(next,song))
    }
    @Transaction open suspend fun addToPlaylist(name:String,ids:List<String>) {
        require(playlist(name)!=null){"歌单已不存在"}
        val at=System.currentTimeMillis()
        ids.forEach {link(Entry(name,it,at))}
    }
    @Query("SELECT * FROM Root") abstract fun roots():Flow<List<Root>>
    @Query("SELECT uri,modified,bytes,custom FROM Song WHERE source=:source") abstract suspend fun stamps(source:String):List<Stamp>
    @Query("UPDATE Song SET seen=:now WHERE uri IN (:ids)") abstract suspend fun touch(ids:List<String>,now:Long)
    @Query("DELETE FROM Song WHERE source=:root AND seen!=:now") abstract suspend fun prune(root:String,now:Long)
    @Query("DELETE FROM Root WHERE path=:path") abstract suspend fun forget(path:String)
    @Query("DELETE FROM Entry WHERE name=:name AND uri=:uri") abstract suspend fun remove(name:String,uri:String)
    @Query("DELETE FROM Entry WHERE name=:name") abstract suspend fun clearEntries(name:String)
    @Query("DELETE FROM Playlist WHERE name=:name") abstract suspend fun drop(name:String)
    @Transaction open suspend fun erase(name:String) { clearEntries(name);drop(name) }
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun put(song:Song)
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun add(songs:List<Song>)
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun create(p:Playlist)
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun link(e:Entry)
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun watch(root:Root)
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun ensure(stats:Stats)
    @Query("UPDATE Stats SET lyrics=:text WHERE uri=:uri AND lyrics IS NULL") abstract suspend fun fillLyrics(uri:String,text:String)
    @Query("UPDATE Song SET replay=:gain WHERE uri=:uri") abstract suspend fun replay(uri:String,gain:Float)
    @Query("UPDATE Stats SET favorite=NOT favorite WHERE uri=:uri") abstract suspend fun flip(uri:String)
    @Query("UPDATE Stats SET plays=plays+1,night=night+:late,last=:at WHERE uri=:uri")
    abstract suspend fun increment(uri:String,at:Long,late:Int)
    @Query("SELECT Song.* FROM Song JOIN SavedQueue q ON Song.uri=q.uri ORDER BY q.slot")
    abstract suspend fun restore():List<Song>
    @Query("DELETE FROM SavedQueue") abstract suspend fun clearQueue()
    @Insert abstract suspend fun save(slots:List<SavedQueue>)
    @Transaction open suspend fun replaceQueue(ids:List<String>) {clearQueue();save(ids.mapIndexed { i,id->SavedQueue(i,id) })}
}
@Database(entities=[Song::class,Stats::class,Playlist::class,Entry::class,SavedQueue::class,Root::class,FileHash::class],version=3)
abstract class LibraryDb:RoomDatabase() {
    abstract fun library():LibraryDao
    companion object {
        val migrate1To2=object:androidx.room.migration.Migration(1,2) {
            override fun migrate(db:SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS FileHash (uri TEXT NOT NULL PRIMARY KEY, bytes INTEGER NOT NULL, modified INTEGER NOT NULL, sha TEXT NOT NULL)")
            }
        }
        val migrate2To3=object:androidx.room.migration.Migration(2,3) {
            override fun migrate(db:SupportSQLiteDatabase) { db.execSQL("ALTER TABLE Playlist ADD COLUMN cover TEXT") }
        }
        @Volatile private var db:LibraryDb?=null
        fun get(c:Context)=db?:synchronized(this) {
            db?:Room.databaseBuilder(c.applicationContext,LibraryDb::class.java,"library.db").addMigrations(migrate1To2,migrate2To3).build().also { db=it }
        }
    }
}
val Context.dao get()=LibraryDb.get(this).library()

// Column names come only from this allowlist. All user text is bound separately.
private val columns=mapOf(2 to "album",3 to "artist",5 to "folder",6 to "genre")
private const val ORIGIN="CASE WHEN s.source='MediaStore' THEN 'volume:'||substr(s.uri,17,instr(s.uri,'/audio/media/')-17) ELSE s.source END"
fun groupsFor(filter:Int)=SimpleSQLiteQuery(when(filter){
    4 -> """SELECT p.name,COUNT(s.uri) AS total, '' AS origin,
        coalesce(p.cover,(SELECT a.art FROM Entry x JOIN Song a ON a.uri=x.uri WHERE x.name=p.name
        ORDER BY x.addedAt,x.rowid LIMIT 1)) AS art FROM Playlist p
        LEFT JOIN Entry e ON p.name=e.name LEFT JOIN Song s ON s.uri=e.uri GROUP BY p.name ORDER BY p.name COLLATE NOCASE"""
    5 -> "SELECT s.folder AS name,COUNT(*) AS total,MAX(s.art) AS art,$ORIGIN AS origin FROM Song s WHERE s.folder!='' GROUP BY s.folder,$ORIGIN ORDER BY s.folder COLLATE NOCASE"
    else -> columns.getValue(filter).let { "SELECT $it AS name,COUNT(*) AS total,MAX(art) AS art,'' AS origin FROM Song WHERE $it!='' GROUP BY $it ORDER BY $it COLLATE NOCASE" }
})
data class Browse(val filter:Int=0,val group:String?=null,val kind:CollectionKind?=null,val text:String="",val limit:Int=100,val origin:String="") {
    fun sql(onlyIds:Boolean=false):SupportSQLiteQuery {
        val args=mutableListOf<Any>()
        var order="s.added DESC,s.uri DESC"
        val matches=when {
            text.isNotBlank()->{
                args+=text
                "instr(lower(s.title||' '||s.artist||' '||s.album||' '||s.genre),lower(?))>0"
            }
            group!=null -> {
                args+=group
                if(filter==4) {
                    order="(SELECT addedAt FROM Entry WHERE name=? AND uri=s.uri),(SELECT rowid FROM Entry WHERE name=? AND uri=s.uri)"
                    args+=group
                    args+=group
                    "s.uri IN (SELECT uri FROM Entry WHERE name=?)"
                } else if(filter==5 && origin.isNotEmpty()){
                    args+=origin
                    "s.folder=? AND ($ORIGIN)=?"
                }
                else "s.${columns.getValue(filter)}=?"
            }
            else->when(kind) {
                CollectionKind.OFTEN->{order="u.plays DESC,u.last DESC";"u.plays>0"}
                CollectionKind.NIGHT->{order="u.night DESC";"u.night>0"}
                CollectionKind.HEART->"u.favorite=1"
                CollectionKind.HISTORY->{order="u.last DESC";"u.last>0"}
                CollectionKind.LOSSLESS->"s.codec IN ('audio/flac','audio/x-flac','audio/raw','audio/alac')"
                CollectionKind.HIGH->"s.bits>16 AND s.hz>48000 AND s.codec IN ('audio/flac','audio/x-flac','audio/raw','audio/alac')"
                CollectionKind.NEW->"COALESCE(u.plays,0)=0"
                CollectionKind.REPEAT->"EXISTS(SELECT 1 FROM Song d WHERE d.title=s.title AND d.artist=s.artist AND d.uri!=s.uri AND abs(d.duration-s.duration)<1200)"
                null->"1"
            }
        }
        args+=limit
        val selected=if(onlyIds)"s.uri" else "s.*"
        return SimpleSQLiteQuery("SELECT $selected FROM Song s LEFT JOIN Stats u ON u.uri=s.uri WHERE $matches ORDER BY $order LIMIT ?",args.toTypedArray())
    }
}
