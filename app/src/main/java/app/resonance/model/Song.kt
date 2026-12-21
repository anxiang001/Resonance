package app.resonance

import androidx.room.*

@Entity(indices=[Index("added"),Index("artist"),Index("album"),Index("folder"),Index("source"),Index("title")])
data class Song(
    @PrimaryKey val uri:String, val title:String, val artist:String, val duration:Long, val album:String="",
    val art:String="", val codec:String="", val hz:Int=0, val bits:Int=0, val channels:Int=0,
    val folder:String="", val genre:String="", val added:Long=0, val modified:Long=0,
    val source:String="", val bytes:Long=0, val bitrate:Int=0, val seen:Long=0, val custom:Boolean=false, val replay:Float?=null
) {
    val lossless get()=codec in setOf("audio/flac","audio/alac","audio/raw","audio/x-flac")
    val quality get()= when {
        lossless && hz>48000 && bits>16 -> "Hi-Res"
        lossless -> "LOSSLESS"
        codec.isBlank() -> "音频信息"
        codec=="audio/mpeg" -> "MPEG"
        codec=="audio/mp4a-latm" -> "AAC"
        else -> codec.substringAfter('/').uppercase()
    }
}
private val lyricSizes=10..60
internal val lyricSizeRange=lyricSizes.first.toFloat()..lyricSizes.last.toFloat()
internal fun lyricFontSize(saved:Int?)=(saved?:36).coerceIn(lyricSizes)

enum class LyricAlignment(val zh:String,val en:String,val anchor:Float) {
    LEFT("靠左","Left",0f), CENTER("居中","Center",.5f), RIGHT("靠右","Right",1f);
    companion object {
        fun from(saved:Int?)=entries.getOrNull(saved?:0)?:LEFT
    }
}

data class Word(val time:Long,val start:Int)
data class Line(val time:Long,val text:String,val translation:String="",val words:List<Word> = emptyList(),val end:Long?=null)
data class Transport(
    val song:Song,val playing:Boolean,val shuffle:Boolean,val repeat:Int,val favorite:Boolean,
    val index:Int,val count:Int,val route:String,val volume:Int,
    val position:()->Long,val seek:(Long)->Unit,val action:(Action)->Unit
)
enum class Action { BACK, FAVORITE, MORE, ZOOM, INFO, PREV, REWIND, PLAY, FORWARD, NEXT, MODE, LYRICS, OUTPUT, QUEUE, EQ }
fun clock(ms:Long):String {
    val seconds=ms.coerceAtLeast(0)/1000
    return (seconds/60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
}
fun activeIndex(lines:List<Line>,ms:Long):Int {
    var lo=0;var hi=lines.size
    while(lo<hi) {
        val mid=(lo+hi) ushr 1
        if(lines[mid].time<=ms) lo=mid+1 else hi=mid
    }
    return lo-1
}

enum class PlayMode(val title:String,val english:String,val repeat:Int,val random:Boolean=false) {
    RANDOM("随机","Shuffle",2,true), SINGLE("单曲","One",1), LOOP("循环","Repeat",2);
    fun next()=entries[(ordinal+1)%entries.size]
    companion object {
        fun from(shuffle:Boolean,repeat:Int)=when { shuffle->RANDOM;repeat==1->SINGLE;else->LOOP }
    }
}
val Transport.playMode get()=PlayMode.from(shuffle,repeat)
