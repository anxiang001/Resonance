@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.resonance

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.media3.common.*
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.session.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.Calendar

fun Song.item():MediaItem {
    val meta=MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
    if(art.isNotEmpty()) meta.setArtworkUri(Uri.fromFile(File(art)))
    return MediaItem.Builder().setMediaId(uri).setUri(uri).setMediaMetadata(meta.build()).build()
}

object AudioState {
    val embeddedText=MutableStateFlow<Pair<String,String>?>(null)
    val output=MutableStateFlow("未知")
    val decoder=MutableStateFlow("未知")
    val sleepAt=MutableStateFlow(0L)
    val errors=MutableSharedFlow<String>(extraBufferCapacity=4)
}
val speedKey=floatPreferencesKey("speed")
val fadeKey=intPreferencesKey("fade")
private val currentKey=stringPreferencesKey("current")
private val positionKey=longPreferencesKey("position")
private val repeatKey=intPreferencesKey("repeat")
private val shuffleKey=booleanPreferencesKey("shuffle")

class PlaybackService:MediaSessionService(),Player.Listener {
    private lateinit var player:ExoPlayer
    private lateinit var session:MediaSession
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var recorded=false
    private var fade=0
    private var applyGain=false
    private var gain:Float?=null
    private var eq=Eq()
    private fun applyAudio() {
        val adjust=if(applyGain) gain?:0f else 0f
        val value=if(eq.enabled) eq else Eq(bands=listOf(Band(1000f)))
        Dsp.config=if(eq.enabled || adjust!=0f) value.copy(pre=(value.pre+adjust).coerceIn(-24f,18f)).floats() else FloatArray(0)
    }
    override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int) {
        AudioState.embeddedText.value=null
        gain=null
        applyAudio()
    }
    override fun onTracksChanged(tracks:Tracks) {
        val id=player.currentMediaItem?.mediaId?:return
        val embedded=readEmbedded(tracks)
        gain=embedded.gain
        applyAudio()
        scope.launch {
            embedded.gain?.let { dao.replay(id,it) }
            val text=withContext(Dispatchers.Default){preferredLyrics(embedded.lyrics)}
            if(text.isNotBlank()) {
                if(player.currentMediaItem?.mediaId==id)AudioState.embeddedText.value=id to text
                if(!withContext(Dispatchers.IO){File(filesDir,cacheKey(id)+".lrc").exists()}) {
                    dao.ensure(Stats(id));dao.fillLyrics(id,text)
                }
            }
        }
    }
    private var ramp:Job?=null
    private var checkpoint:Job?=null
    private var failures=0
    override fun onCreate() {
        super.onCreate()
        player=ExoPlayer.Builder(this,AudioPipeline(this))
            .setAudioAttributes(AudioAttributes.DEFAULT,true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build()
        player.repeatMode=Player.REPEAT_MODE_ALL
        player.addListener(this)
        player.addAnalyticsListener(object:AnalyticsListener {
            override fun onAudioTrackInitialized(eventTime:AnalyticsListener.EventTime,audioTrackConfig:AudioSink.AudioTrackConfig) {
                val kind=when(audioTrackConfig.encoding) {
                    C.ENCODING_PCM_16BIT->"16-bit PCM"
                    C.ENCODING_PCM_FLOAT->"Float PCM"
                    else->"编码 ${audioTrackConfig.encoding}"
                }
                AudioState.output.value="$kind · ${audioTrackConfig.sampleRate} Hz"
            }
            override fun onAudioTrackReleased(eventTime:AnalyticsListener.EventTime,audioTrackConfig:AudioSink.AudioTrackConfig) {
                AudioState.output.value="未知"
            }
            override fun onAudioDecoderInitialized(eventTime:AnalyticsListener.EventTime,decoderName:String,
                initializedTimestampMs:Long,initializationDurationMs:Long) { AudioState.decoder.value=decoderName }
        })
        val intent=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        session=MediaSession.Builder(this,player).setSessionActivity(intent).build()
        scope.launch {
            val saved=options.data.first()
            val songs=dao.restore()
            if(player.mediaItemCount==0 && songs.isNotEmpty()) {
                val idx=songs.indexOfFirst {it.uri==saved[currentKey]}.coerceAtLeast(0)
                player.setMediaItems(songs.map { it.item() },idx,(saved[positionKey]?:0L).coerceIn(0,songs[idx].duration))
                player.repeatMode=if(saved[repeatKey]==Player.REPEAT_MODE_ONE && saved[shuffleKey]!=true) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
                player.shuffleModeEnabled=saved[shuffleKey]?:false
            }
        }
        scope.launch {
            options.data.collect {
                val speed=it[speedKey]?:1f
                if(player.playbackParameters.speed!=speed) player.setPlaybackSpeed(speed)
                fade=it[fadeKey]?:0
            }
        }
        scope.launch {
            options.data.map { it[eqKey] to it[replayKey] }.distinctUntilChanged().collect {
                eq=Eq.decode(it.first);applyGain=it.second==true;applyAudio()
            }
        }
        scope.launch {
            AudioState.sleepAt.collectLatest { end->
                if(end>0) {
                    delay((end-System.currentTimeMillis()).coerceAtLeast(0))
                    player.pause();AudioState.sleepAt.value=0
                }
            }
        }

    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaSession? =
        if(controllerInfo.packageName==packageName || controllerInfo.isTrusted) session else null

    private fun persist() {
        val id=player.currentMediaItem?.mediaId?:return
        val pos=player.currentPosition
        val repeat=player.repeatMode
        val shuffle=player.shuffleModeEnabled
        scope.launch { options.edit {
            it[currentKey]=id;it[positionKey]=pos;it[repeatKey]=repeat;it[shuffleKey]=shuffle
        } }
    }
    override fun onEvents(player:Player,events:Player.Events) {
        if(events.contains(Player.EVENT_TIMELINE_CHANGED)) {
            val ids=List(player.mediaItemCount){player.getMediaItemAt(it).mediaId}
            scope.launch { dao.replaceQueue(ids) }
        }
        if(events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_IS_PLAYING_CHANGED)) {
            val id=player.currentMediaItem?.mediaId
            val playing=player.isPlaying
            scope.launch(Dispatchers.IO) {
                if(MusicWidget.installed(this@PlaybackService))
                    MusicWidget.draw(this@PlaybackService,id?.let {dao.find(it)},playing)
            }
        }
        if(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) recorded=false
        if(player.isPlaying && !recorded) {
            failures=0
            recorded=true
            val id=player.currentMediaItem!!.mediaId
            val late=Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { if(it>=22 || it<6) 1 else 0 }
            scope.launch { dao.ensure(Stats(id));dao.increment(id,System.currentTimeMillis(),late) }
        }
        if(events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) persist()
    }
    override fun onIsPlayingChanged(isPlaying:Boolean) {
        checkpoint?.cancel()
        if(isPlaying) checkpoint=scope.launch {while(isActive){delay(15000);persist()}}
        ramp?.cancel()
        if(!isPlaying || fade==0) { player.volume=1f;return }
        ramp=scope.launch {
            for(i in 0..30) {player.volume=i/30f;delay(fade.toLong()/30)}
        }
    }
    override fun onPlayerError(error:PlaybackException) {
        AudioState.errors.tryEmit("播放失败 · "+error.errorCodeName)
        if(++failures<player.mediaItemCount && player.hasNextMediaItem()) {
            scope.launch { delay(450);player.seekToNextMediaItem();player.prepare();player.play() }
        }
    }
    override fun onDestroy() {
        scope.cancel()
        player.removeListener(this);session.release();player.release()
        AudioState.sleepAt.value=0;AudioState.decoder.value="未知";AudioState.output.value="未知"
        super.onDestroy()
    }
}
