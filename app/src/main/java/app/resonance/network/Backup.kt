package app.resonance

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.*
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

object Archive {
    private val http=OkHttpClient.Builder().followRedirects(false).build()
    private const val LIMIT=16*1024*1024
    private val magic="RES1".toByteArray()
    private val keys=listOf(themeKey,sourceKey,fontKey,lyricAlignKey)
    fun crypt(data:ByteArray,pass:String,encrypt:Boolean):ByteArray {
        require(pass.length>=12) {"口令至少 12 个字符"}
        require(data.size<=LIMIT) {"备份超过 16 MB"}
        if(!encrypt) require(data.size>=48 && data.copyOfRange(0,4).contentEquals(magic)) {"备份格式不符"}
        val prefix=if(encrypt) magic+ByteArray(28).apply { SecureRandom().nextBytes(this) } else data.copyOfRange(0,32)
        val spec=PBEKeySpec(pass.toCharArray(),prefix.copyOfRange(4,20),250000,256)
        val key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(if(encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,prefix,20,12))
        cipher.updateAAD(prefix)
        return if(encrypt) (prefix+cipher.doFinal(data)).also {require(it.size<=LIMIT)}
            else cipher.doFinal(data,32,data.size-32)
    }
    private fun Song.key()="$bytes:$duration"
    private suspend fun walk(c:Context,action:suspend (Song)->Unit) {
        var n=0
        while(true) {
            val page=c.dao.chunk(200,n)
            if(page.isEmpty()) break
            page.forEach { action(it) }
            n+=page.size
        }
    }
    private suspend fun hash(c:Context,s:Song):String {
        val old=c.dao.hash(s.uri)
        if(old!=null && s.modified!=0L && old.modified==s.modified && old.bytes==s.bytes) return old.sha
        val sha=java.security.MessageDigest.getInstance("SHA-256")
        requireNotNull(c.contentResolver.openInputStream(Uri.parse(s.uri))){"音乐文件不可读"}.use { stream->
            val buffer=ByteArray(128*1024)
            while(true) {
                currentCoroutineContext().ensureActive()
                val n=stream.read(buffer)
                if(n<0) break
                sha.update(buffer,0,n)
            }
        }
        val result=sha.digest().joinToString(""){"%02x".format(it)}
        c.dao.rememberHash(FileHash(s.uri,s.bytes,s.modified,result))
        return result
    }
    private suspend fun build(c:Context):ByteArray {
        val p=c.options.data.first()
        val data=JSONObject().put("version",1).put("eq",p[eqKey]).put("hue",p[hueKey]?.toDouble())
            .put("saturation",p[saturationKey]?.toDouble()).put("brightness",p[brightnessKey]?.toDouble())
            .put("presets",JSONArray(p[presetKey].orEmpty().toList()))
        keys.forEach {data.put(it.name,p[it])}
        val memberships=c.dao.entries().groupBy {it.uri}
        data.put("lists",JSONArray(c.dao.lists().first().map { it.name }))
        val tracks=JSONArray()
        walk(c){s->
            val u=c.dao.existing(s.uri)
            if(u!=null || s.custom || s.uri in memberships) {
                val track=JSONObject().put("key",s.key()).put("hash",hash(c,s)).put("name",s.title).put("artist",s.artist)
                    .put("lists",JSONArray(memberships[s.uri].orEmpty().map {it.name}))
                if(u!=null) track.put("heart",u.favorite).put("plays",u.plays).put("last",u.last)
                    .put("night",u.night).put("lyrics",u.lyrics).put("offset",u.offset)
                if(s.custom) track.put("edited",true).put("album",s.album).put("genre",s.genre)
                tracks.put(track)
            }
        }
        return data.put("tracks",tracks).toString().toByteArray()
    }
    private fun JSONArray.strings()=List(length()){getString(it)}
    private suspend fun apply(c:Context,raw:ByteArray):String {
        val data=JSONObject(String(raw,Charsets.UTF_8))
        require(data.getInt("version")==1)
        val tracks=data.getJSONArray("tracks")
        val keysNeeded=(0 until tracks.length()).map {tracks.getJSONObject(it).getString("key")}.toHashSet()
        val local=HashMap<String,MutableList<String>>()
        walk(c){s->
            if(s.key() in keysNeeded) local.getOrPut(hash(c,s)){mutableListOf()}.add(s.uri)
        }
        var matched=0
        LibraryDb.get(c).withTransaction {
            data.getJSONArray("lists").strings().forEach {c.dao.create(Playlist(it))}
            for(i in 0 until tracks.length()) {
                val j=tracks.getJSONObject(i)
                val id=local[j.getString("hash")]?.singleOrNull()?:continue
                val s=c.dao.find(id)?:continue
                matched++
                val old=c.dao.existing(id)?:Stats(id)
                val lyrics=if(j.isNull("lyrics")) null else j.getString("lyrics").takeIf {it.toByteArray().size<900000}
                c.dao.putStats(old.copy(favorite=old.favorite || j.optBoolean("heart"),plays=maxOf(old.plays,j.optInt("plays")),
                    last=maxOf(old.last,j.optLong("last")),night=maxOf(old.night,j.optInt("night")),
                    lyrics=old.lyrics?:lyrics,offset=if(old.lyrics!=null) old.offset else j.optLong("offset")))
                if(!s.custom && j.optBoolean("edited"))
                    c.dao.put(s.copy(title=j.getString("name"),artist=j.getString("artist"),album=j.optString("album"),genre=j.optString("genre"),custom=true))
                j.getJSONArray("lists").strings().forEach {c.dao.link(Entry(it,id))}
            }
        }
        c.options.edit { p->
            keys.forEach {if(data.has(it.name)) p[it]=data.getInt(it.name)}
            if(data.has("eq")) p[eqKey]=Eq.decode(data.getString("eq")).encode()
            if(data.has("saturation"))p[saturationKey]=data.getDouble("saturation").toFloat().coerceIn(0f,1f)
            if(data.has("brightness"))p[brightnessKey]=data.getDouble("brightness").toFloat().coerceIn(0f,1f)
            if(data.has("hue")) p[hueKey]=data.getDouble("hue").toFloat().coerceIn(0f,359f)
            p[presetKey]=p[presetKey].orEmpty()+data.getJSONArray("presets").strings()
        }
        return "已合并 $matched / ${tracks.length()} 条记录"
    }
    private fun read(stream:InputStream):ByteArray=stream.use {
        val buffer=ByteArrayOutputStream()
        val buf=ByteArray(8192)
        while(true) {
            val n=it.read(buf)
            if(n==-1) break
            require(buffer.size()+n<=LIMIT)
            buffer.write(buf,0,n)
        }
        buffer.toByteArray()
    }
    suspend fun local(c:Context,uri:Uri,pass:String,write:Boolean):String=withContext(Dispatchers.IO) {
        if(write) {
            val bytes=crypt(build(c),pass,true)
            requireNotNull(c.contentResolver.openOutputStream(uri,"wt")).use {it.write(bytes)}
            "已导出加密备份"
        } else apply(c,crypt(read(requireNotNull(c.contentResolver.openInputStream(uri))),pass,false))
    }
    suspend fun sync(c:Context,url:String,token:String,pass:String,push:Boolean):String=withContext(Dispatchers.IO) {
        val endpoint=secureUrl(url).toString().trimEnd('/')+"/api/v1/sync"
        val revision=intPreferencesKey("rev_"+cacheKey(endpoint))
        val request=Request.Builder().url(endpoint).header("Authorization","Bearer $token")
        if(push) request.header("X-Revision",(c.options.data.first()[revision]?:0).toString())
            .put(crypt(build(c),pass,true).toRequestBody())
        http.newCall(request.build()).execute().use { r->
            check(r.isSuccessful) { if(r.code==409) "远端已有新副本，请先下载合并" else "同步失败 · HTTP ${r.code}" }
            if(push) {
                val n=JSONObject(String(read(r.body!!.byteStream()))).getInt("revision")
                c.options.edit { it[revision]=n }
                "已上传加密副本 · $n"
            } else {
                val n=r.header("X-Revision")!!.toInt()
                val result=apply(c,crypt(read(r.body!!.byteStream()),pass,false))
                c.options.edit { it[revision]=n }
                result
            }
        }
    }
}
