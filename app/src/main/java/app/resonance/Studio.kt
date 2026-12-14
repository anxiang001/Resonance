package app.resonance

import android.app.Application
import android.content.*
import android.database.ContentObserver
import android.media.AudioManager
import android.os.*
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.*
import androidx.media3.common.*
import androidx.media3.session.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

val themeKey=intPreferencesKey("mode")
val sourceKey=intPreferencesKey("palette")
val hueKey=floatPreferencesKey("hue")
val fontKey=intPreferencesKey("lyrics_size")
val minimumKey=intPreferencesKey("minimum")
val excludeKey=stringPreferencesKey("exclude")
val albumKey=booleanPreferencesKey("album")
val lyricsKey=booleanPreferencesKey("lyrics_album")
enum class Sheet { MANAGE,MENU,LIST,NEW_LIST,EDIT,QUALITY,OUTPUT,QUEUE,WORDS,PLAYBACK,EQUALIZER,LOOK,DELETE,UPDATES,BACKUP }

class Studio(val ctx:Application):AndroidViewModel(ctx),Player.Listener {
    val dao=ctx.dao
    val prefs=ctx.options.data.stateIn(viewModelScope,SharingStarted.Eagerly,emptyPreferences())
    fun <T> set(key:Preferences.Key<T>,value:T) = viewModelScope.launch { ctx.options.edit {it[key]=value} }
    var tab by mutableIntStateOf(1)
    var screen by mutableIntStateOf(0)
    var sheet by mutableStateOf<Sheet?>(null)
    var selected by mutableStateOf<Song?>(null)
    var browse by mutableStateOf(Browse())
    var zoom by mutableStateOf(false)
    var busy by mutableStateOf("")
    var player by mutableStateOf<MediaController?>(null)
    val focus=MutableStateFlow("")
    var playing by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var mode by mutableIntStateOf(0)
    var index by mutableIntStateOf(0)
    var queue by mutableStateOf<List<MediaItem>>(emptyList())
    var position by mutableLongStateOf(0)
    val audio=ctx.getSystemService(AudioManager::class.java)
    var volume by mutableIntStateOf(audio.getStreamVolume(3))
    val maximum=audio.getStreamMaxVolume(3).coerceAtLeast(1)
    var route by mutableStateOf("")
    private val link=MediaController.Builder(ctx,SessionToken(ctx,ComponentName(ctx,PlaybackService::class.java))).buildAsync()
    private var rescan:Job?=null
    val permission=if(Build.VERSION.SDK_INT>=33) "android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"
    fun allowed()=ctx.checkSelfPermission(permission)==0
    private val observer=object:ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange:Boolean) {
            if(!allowed()) return
            rescan?.cancel()
            rescan=viewModelScope.launch { delay(1800);scan(Scanner.MEDIA,true) }
        }
    }
    init {
        link.addListener({
            runCatching { link.get() }.onSuccess { player=it;it.addListener(this);sync(it,true) }
                .onFailure { message("播放服务连接失败") }
        },ctx.mainExecutor)
        viewModelScope.launch { AudioState.errors.collect { message(it) } }
        ctx.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,observer)
        if(allowed()) scan(Scanner.MEDIA,true)
        viewModelScope.launch { dao.roots().first().forEach { scan(it.path,true) } }
        refreshOutput()
        viewModelScope.launch {
            val settings=ctx.options.data.first()
            if(settings[onLaunchKey]==true) Updates.schedule(ctx,settings,true)
        }
    }
    fun message(msg:String)=Toast.makeText(ctx,msg,Toast.LENGTH_SHORT).show()
    fun run(block:suspend ()->Unit)=viewModelScope.launch {
        try {block()} catch(e:CancellationException){ throw e } catch(e:Exception){message(e.message?:"操作失败")}
    }
    fun refreshOutput() {
        volume=audio.getStreamVolume(3)
        route=runCatching {
            if(Build.VERSION.SDK_INT>=30) android.media.MediaRouter2.getInstance(ctx).systemController.selectedRoutes.firstOrNull()?.name?.toString()
            else ctx.getSystemService(android.media.MediaRouter::class.java).getSelectedRoute(1).name.toString()
        }.getOrNull()?:"系统输出"
    }
    fun scan(root:String,silent:Boolean=false) = run {
        val p=ctx.options.data.first()
        try {
            busy="正在读取音乐库"
            val result=Scanner.scan(ctx,root,p[minimumKey]?:0,p[excludeKey].orEmpty()) { next->
                viewModelScope.launch {busy=next}
            }
            if(!silent) message(result)
        } finally {busy=""}
    }
    fun sync(p:Player,timeline:Boolean) {
        focus.value=p.currentMediaItem?.mediaId.orEmpty()
        playing=p.isPlaying
        position=p.currentPosition.coerceAtLeast(0)
        mode=p.repeatMode
        shuffle=p.shuffleModeEnabled
        index=p.currentMediaItemIndex
        if(timeline) queue=List(p.mediaItemCount) { p.getMediaItemAt(it) }
    }
    override fun onEvents(player:Player,events:Player.Events)=sync(player,events.contains(Player.EVENT_TIMELINE_CHANGED))
    override fun onCleared() {
        ctx.contentResolver.unregisterContentObserver(observer)
        player?.removeListener(this)
        MediaController.releaseFuture(link)
    }
    fun navigate(i:Int) { tab=i;browse=Browse();screen=0;sheet=null }
    fun back() {
        when {
            zoom->zoom=false
            sheet!=null->sheet=null
            screen>0->screen--
            browse.group!=null->browse=Browse(browse.filter)
            tab!=1 || browse!=Browse()->navigate(1)
        }
    }
    fun play(picks:List<Song>,s:Song) {
        val p=player?:return message("正在连接播放器")
        val at=picks.indexOfFirst {it.uri==s.uri}.coerceAtLeast(0)
        val start=(at-100).coerceAtLeast(0)
        val batch=picks.drop(start).take(500)
        p.setMediaItems(batch.map {it.item()},at-start,0)
        p.prepare();p.play();screen=1;sheet=null
    }
    fun favorite(s:Song)=run { dao.ensure(Stats(s.uri));dao.flip(s.uri) }
    fun more(s:Song) {selected=s;sheet=Sheet.MENU}
    fun press(a:Action,s:Song) {
        val p=player?:return
        when(a) {
            Action.BACK->back()
            Action.PLAY->if(p.isPlaying) p.pause() else {
                if(p.playbackState==Player.STATE_ENDED) p.seekTo(0)
                if(p.playbackState==Player.STATE_IDLE) p.prepare()
                p.play()
            }
            Action.NEXT->if(p.hasNextMediaItem()) p.seekToNextMediaItem() else p.seekTo(0,0)
            Action.PREV->if(p.hasPreviousMediaItem()) p.seekToPreviousMediaItem() else p.seekTo(0)
            Action.REWIND->p.seekBack()
            Action.FORWARD->p.seekForward()
            Action.SHUFFLE->p.shuffleModeEnabled=!p.shuffleModeEnabled
            Action.REPEAT->p.repeatMode=when(p.repeatMode){0->2;2->1;else->0}
            Action.FAVORITE->favorite(s)
            Action.LYRICS->screen=2
            Action.MORE->more(s)
            Action.ZOOM->zoom=true
            Action.INFO->{selected=s;sheet=Sheet.QUALITY}
            Action.OUTPUT->{refreshOutput();sheet=Sheet.OUTPUT}
            Action.QUEUE->sheet=Sheet.QUEUE
            Action.LYRIC_OPTIONS->{selected=s;sheet=Sheet.WORDS}
            Action.EQ->sheet=Sheet.EQUALIZER
        }
    }
    fun transport(s:Song,stats:Stats?)=Transport(s,playing,shuffle,mode,stats?.favorite==true,index+1,
        queue.size,route,volume*100/maximum,{position},{position=it;player?.seekTo(it)},{press(it,s)})
}
