package app.resonance

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object CatalogWeb {
    private val lock=Mutex()
    private var last=0L
    private val http=OkHttpClient.Builder().callTimeout(16,TimeUnit.SECONDS).followSslRedirects(false).build()
    suspend fun get(ctx:Context,url:HttpUrl,limit:Int=1500000):ByteArray=withContext(Dispatchers.IO) {
        val dir=File(ctx.cacheDir,"lookups").apply {mkdirs()}
        val cache=File(dir,cacheKey(url.toString()))
        if(cache.exists() && System.currentTimeMillis()-cache.lastModified()<86400000) return@withContext cache.readBytes()
        lock.withLock {
            repeat(3) { n->
                delay((last+1200-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0))
                last=android.os.SystemClock.elapsedRealtime()
                val request=Request.Builder().url(url).header("User-Agent","ResonanceAndroid/"+BuildConfig.VERSION_NAME+" (local music library)").build()
                http.newCall(request).execute().use { r->
                    if((r.code==429 || r.code>=500) && n<2) {
                        delay((r.header("Retry-After")?.toLongOrNull()?.coerceIn(2,30)?: (2L shl n))*1000)
                        return@use
                    }
                    check(r.isSuccessful) {if(r.code==404) "没有找到匹配内容" else "服务返回 HTTP ${r.code}"}
                    val buffer=ByteArrayOutputStream()
                    val temp=ByteArray(16384)
                    val source=r.body!!.byteStream()
                    while(true) {
                        val size=source.read(temp)
                        if(size<0) break
                        require(buffer.size()+size<=limit) {"返回内容过大"}
                        buffer.write(temp,0,size)
                    }
                    val data=buffer.toByteArray()
                    cache.writeBytes(data)
                    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(40)?.forEach { it.delete() }
                    return@withContext data
                }
            }
        }
        error("请求失败")
    }
}

data class Match(val title:String,val artist:String,val album:String,val release:String,val length:Long)
object MusicBrainz {
    suspend fun search(ctx:Context,s:Song):List<Match> {
        fun term(text:String)=text.replace(Regex("""[^\p{L}\p{N} ]""")," ").trim()
        val query="recording:\"${term(s.title)}\""+term(s.artist).let { if(it.isBlank()) "" else " AND artist:\"$it\"" }
        val url="https://musicbrainz.org/ws/2/recording".toHttpUrl().newBuilder()
            .addQueryParameter("query",query).addQueryParameter("limit","8").addQueryParameter("fmt","json").build()
        val hits=JSONObject(String(CatalogWeb.get(ctx,url))).getJSONArray("recordings")
        return List(hits.length()) { i->
            val hit=hits.getJSONObject(i)
            val record=hit.optJSONArray("releases")?.optJSONObject(0)
            Match(hit.optString("title"),hit.optJSONArray("artist-credit")?.optJSONObject(0)?.optString("name").orEmpty(),
                record?.optString("title").orEmpty(),record?.optString("id").orEmpty(),hit.optLong("length"))
        }.sortedBy { kotlin.math.abs(it.length-s.duration) }
    }
}
object CoverArchive {
    suspend fun fetch(ctx:Context,id:String):String=withContext(Dispatchers.IO) {
        require(id.matches(Regex("[0-9a-f-]{36}")))
        val uri="https://coverartarchive.org/release/$id/front-500".toHttpUrl()
        ctx.cacheCover(id,CatalogWeb.get(ctx,uri,6000000)).also { require(it.isNotBlank()) {"封面不可用"} }
    }
}
object LrcLib {
    suspend fun find(ctx:Context,s:Song):String {
        val url="https://lrclib.net/api/get".toHttpUrl().newBuilder().addQueryParameter("track_name",s.title)
            .addQueryParameter("artist_name",s.artist).addQueryParameter("album_name",s.album)
            .addQueryParameter("duration",(s.duration/1000).toString()).build()
        val hit=JSONObject(String(CatalogWeb.get(ctx,url)))
        return listOf("syncedLyrics","plainLyrics").firstNotNullOfOrNull {
            if(hit.isNull(it)) null else hit.optString(it).takeIf(String::isNotBlank)
        }?:error("没有可用歌词")
    }
}
