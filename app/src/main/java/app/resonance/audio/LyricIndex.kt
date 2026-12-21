@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.resonance

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.MetadataRetriever
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// A new version, size or modification time forces a fresh read. No network requests.
private val tagLocks=Array(16){Mutex()}
internal suspend fun Context.embeddedLyrics(song:Song):String=withContext(Dispatchers.IO){
    if(!song.uri.startsWith("content://"))return@withContext ""
    val key=cacheKey(song.uri)
    val stamp="v1 ${song.modified} ${song.bytes}\n"
    val dir=File(cacheDir,"lyric-tags")
    val file=File(dir,key)
    tagLocks[key.first().digitToInt(16)].withLock {
        if(song.modified>0 && file.isFile){
            val cached=runCatching{file.readText()}.getOrNull()
            if(cached!=null && cached.startsWith(stamp))return@withLock cached.substring(stamp.length)
        }
        ensureActive()
        try {
            val future=MetadataRetriever.retrieveMetadata(applicationContext,MediaItem.fromUri(song.uri))
            val groups=try {runInterruptible { future.get(8,TimeUnit.SECONDS) }}
                finally {if(!future.isDone)future.cancel(true)}
            val tags=readTags(sequence {
                for(i in 0 until groups.length){
                    val group=groups[i]
                    for(j in 0 until group.length)yield(group.getFormat(j))
                }
            })
            val text=preferredLyrics(tags.lyrics)
            if(song.modified>0)runCatching {
                dir.mkdirs()
                val temp=File(dir,key+".part")
                temp.writeText(stamp+text)
                if(!temp.renameTo(file))temp.delete()
            }
            text
        }catch(e:CancellationException){throw e}
        catch(_:Exception){""} // Unavailable and unsupported tracks do not stop the scan.
    }
}
