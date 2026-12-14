@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.resonance

import androidx.media3.common.Tracks
import androidx.media3.extractor.metadata.flac.VorbisComment
import androidx.media3.extractor.metadata.id3.*
import androidx.datastore.preferences.core.booleanPreferencesKey

val replayKey=booleanPreferencesKey("replay_gain")
data class Embedded(val lyrics:String?,val gain:Float?)
fun readEmbedded(tracks:Tracks):Embedded {
    var lyrics:String?=null
    var gain:Float?=null
    fun pair(key:String,value:String) {
        when(key.uppercase()) {
            "LYRICS","UNSYNCEDLYRICS","SYNCEDLYRICS"->lyrics=value
            "REPLAYGAIN_TRACK_GAIN"->gain=value.substringBefore(" dB").trim().toFloatOrNull()?.takeIf { it in -30f..18f }
        }
    }
    for(group in tracks.groups) for(i in 0 until group.length) {
        val meta=group.getTrackFormat(i).metadata?:continue
        for(k in 0 until meta.length()) when(val e=meta[k]) {
            is VorbisComment->pair(e.key,e.value)
            is TextInformationFrame->pair(e.description.orEmpty(),e.values.firstOrNull().orEmpty())
            is BinaryFrame->if(e.id=="USLT" && e.data.size>5) {
                val cs=when(e.data[0].toInt()){0->Charsets.ISO_8859_1;1->Charsets.UTF_16;2->Charsets.UTF_16BE;else->Charsets.UTF_8}
                lyrics=String(e.data,4,e.data.size-4,cs).substringAfter('\u0000').trim('\u0000','\uFEFF')
            }
        }
    }
    return Embedded(lyrics?.takeIf { it.isNotBlank() && it.toByteArray().size<800000 },gain)
}
