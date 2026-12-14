package app.resonance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever as Tags
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun cacheKey(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString(""){"%02x".format(it)}
fun Context.cacheCover(id:String,bytes:ByteArray):String {
    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
    opts.inJustDecodeBounds=false
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1600)
        opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
    val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)?:return ""
    val dir=File(filesDir,"covers").apply { mkdirs() }
    val output=File(dir,cacheKey(id)+".jpg")
    output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,94,it) }
    bitmap.recycle()
    return output.absolutePath
}
data class Candidate(val uri:Uri,val name:String,val folder:String,val added:Long,val stamp:Long,val length:Long)
fun Context.inspect(c:Candidate,source:String,now:Long):Song? {
    val id=c.uri.toString()
    val tags=Tags()
    var format:MediaFormat?=null
    try {
        runCatching { tags.setDataSource(this,c.uri) }
        val ex=MediaExtractor()
        try {
            runCatching {
                ex.setDataSource(this,c.uri,null)
                format=(0 until ex.trackCount).map { ex.getTrackFormat(it) }
                    .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true }
            }
        } finally { ex.release() }
        fun tag(k:Int)=runCatching { tags.extractMetadata(k) }.getOrNull().orEmpty().trim()
        fun number(key:String)=runCatching { format?.getInteger(key) }.getOrNull()?:0
        val duration=tag(Tags.METADATA_KEY_DURATION).toLongOrNull()
            ?:runCatching { format?.getLong(MediaFormat.KEY_DURATION)?.div(1000) }.getOrNull()?:0
        if(duration<=0 || (format==null && tag(Tags.METADATA_KEY_HAS_AUDIO)!="yes")) return null
        val cover=runCatching { tags.embeddedPicture?.let { cacheCover(id+c.stamp,it) } }.getOrNull().orEmpty()
        val header=runCatching {
            contentResolver.openInputStream(c.uri)?.use { stream->
                ByteArray(42).also { java.io.DataInputStream(stream).readFully(it) }
            }
        }.getOrNull()
        val flac=header!=null && String(header,0,4,Charsets.US_ASCII)=="fLaC"
        val bits=if(flac && header[4].toInt() and 0x7f==0)
            (((header[20].toInt() and 1) shl 4) or ((header[21].toInt() and 0xff) shr 4))+1
            else if(android.os.Build.VERSION.SDK_INT>=31) tag(Tags.METADATA_KEY_BITS_PER_SAMPLE).toIntOrNull()?:0 else 0
        return Song(id,tag(Tags.METADATA_KEY_TITLE).ifBlank {c.name.substringBeforeLast('.')},
            tag(Tags.METADATA_KEY_ARTIST).ifBlank {"—"},duration,tag(Tags.METADATA_KEY_ALBUM),
            cover,if(flac) "audio/flac" else format?.getString(MediaFormat.KEY_MIME)?:tag(Tags.METADATA_KEY_MIMETYPE),
            number(MediaFormat.KEY_SAMPLE_RATE),bits,number(MediaFormat.KEY_CHANNEL_COUNT),c.folder,
            tag(Tags.METADATA_KEY_GENRE),c.added,c.stamp,source,c.length,
            tag(Tags.METADATA_KEY_BITRATE).toIntOrNull()?:0,now)
    } finally { tags.release() }
}
object Scanner {
    val lock=Mutex()
    const val MEDIA="MediaStore"
    suspend fun scan(context:Context,root:String,minimum:Int,excluded:String,progress:(String)->Unit)=withContext(Dispatchers.IO) {
        lock.withLock {
            val dao=context.dao
            val now=System.currentTimeMillis()
            val old=dao.stamps(root).associateBy { it.uri }
            val fresh=mutableListOf<Song>()
            val same=mutableListOf<String>()
            var count=0;var bad=0;var complete=true
            val excludes=excluded.split(';').map {it.trim()}.filter {it.isNotEmpty()}
            suspend fun flush() {
                if(fresh.isNotEmpty()) {dao.add(fresh);fresh.clear()}
                if(same.isNotEmpty()) {dao.touch(same,now);same.clear()}
            }
            suspend fun visit(c:Candidate) {
                ensureActive()
                if(excludes.any { c.folder.contains(it,true) }) return
                val id=c.uri.toString()
                val before=old[id]
                count++
                if(count%15==1) progress("正在扫描 · $count")
                if(before!=null && c.stamp>0 && before.modified==c.stamp && before.bytes==c.length && minimum==0) same+=id
                else {
                    val song=runCatching {context.inspect(c,root,now)}.getOrNull()
                    if(song==null) {bad++;if(before!=null) same+=id}
                    else if(song.duration>=minimum*1000L) {
                        val saved=if(before?.custom==true) dao.find(id) else null
                        fresh+=if(saved==null) song else song.copy(title=saved.title,artist=saved.artist,
                            album=saved.album,genre=saved.genre,art=saved.art,custom=true)
                    }
                }
                if(fresh.size>=32 || same.size>=400) flush()
            }
            if(root==MEDIA) {
                val cols=arrayOf("_id","_display_name","relative_path","date_added","date_modified","_size","volume_name")
                val resolver=context.contentResolver
                val cursor=resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,cols,"is_music!=0",null,"date_added DESC")
                    ?:error("系统媒体库不可用")
                cursor.use {
                    while(it.moveToNext()) {
                        val uri=Uri.withAppendedPath(MediaStore.Audio.Media.getContentUri(it.getString(6)),it.getLong(0).toString())
                        visit(Candidate(uri,it.getString(1).orEmpty(),it.getString(2).orEmpty(),it.getLong(3),it.getLong(4),it.getLong(5)))
                    }
                }
            } else {
                val tree=DocumentFile.fromTreeUri(context,Uri.parse(root))?:error("授权目录不可用")
                check(tree.canRead()) { "请重新授权文件夹" }
                val seen=hashSetOf<Uri>()
                suspend fun walk(dir:DocumentFile,path:String) {
                    if(!seen.add(dir.uri)) return
                    if(!dir.canRead()) {complete=false;return}
                    val children=dir.listFiles()
                    val sidecars=children.filter { it.name?.substringAfterLast('.')?.lowercase() in setOf("lrc","srt","ttml","txt") }
                        .associateBy {it.name?.substringBeforeLast('.')?.lowercase()}
                    for(file in children) {
                        val name=file.name?:continue
                        if(name.startsWith('.')) continue
                        if(file.isDirectory) { walk(file,"$path$name/");continue }
                        if(file.type?.startsWith("audio/")!=true && name.substringAfterLast('.').lowercase() !in
                            setOf("mp3","aac","mp4","m4a","wav","flac","ape","alac","ogg","opus","mka","wma","aiff","wv","tta","amr","ac3")) continue
                        visit(Candidate(file.uri,name,path,file.lastModified()/1000,file.lastModified(),file.length()))
                        val lyric=sidecars[name.substringBeforeLast('.').lowercase()]?:continue
                        val dst=File(context.filesDir,cacheKey(file.uri.toString())+".lrc")
                        if(!dst.exists() || dst.lastModified()<lyric.lastModified()) runCatching {
                            dst.writeText(context.readTextFile(lyric.uri))
                        }
                    }
                }
                walk(tree,tree.name.orEmpty()+"/")
            }
            flush()
            if(complete && (root==MEDIA || count>0)) dao.prune(root,now)
            "已检查 $count 首，无法识别 $bad 首"
        }
    }
}
fun Context.readTextFile(uri:Uri):String {
    val bytes=contentResolver.openInputStream(uri)?.use { input->
        val output=java.io.ByteArrayOutputStream()
        val buf=ByteArray(8192)
        while(true) {
            val n=input.read(buf)
            if(n<0) break
            require(output.size()+n<=2_000_000) { "文本过大" }
            output.write(buf,0,n)
        }
        output.toByteArray()
    }?:error("无法读取文件")
    val utf=bytes.toString(Charsets.UTF_8)
    return if('\uFFFD' in utf) bytes.toString(charset("GB18030")) else utf
}
