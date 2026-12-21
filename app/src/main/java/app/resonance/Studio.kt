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
val lyricAlignKey=intPreferencesKey("lyrics_alignment")
val minimumKey=intPreferencesKey("minimum")
val excludeKey=stringPreferencesKey("exclude")
val albumKey=booleanPreferencesKey("album")
val lyricsKey=booleanPreferencesKey("lyrics_album")
enum class Sheet { MANAGE,MENU,LIST,NEW_LIST,EDIT_LIST,ADD_SONGS,FOLDER,EDIT,QUALITY,OUTPUT,QUEUE,WORDS,PLAYBACK,EQUALIZER,LOOK,DELETE,UPDATES,BACKUP }

class Studio(val ctx:Application):AndroidViewModel(ctx),Player.Listener {
    val dao=ctx.dao
    val prefs=ctx.options.data.stateIn(viewModelScope,SharingStarted.Eagerly,emptyPreferences())
    fun <T> set(key:Preferences.Key<T>,value:T) = viewModelScope.launch { ctx.options.edit {it[key]=value} }
    var tab by mutableIntStateOf(1)
    var screen by mutableIntStateOf(0)
    var sheet by mutableStateOf<Sheet?>(null)
    var folderTarget by mutableStateOf<FolderTarget?>(null)
    var selected by mutableStateOf<Song?>(null)
    var browse by mutableStateOf(Browse())
    var zoom by mutableStateOf(false)
    var lyricRevision by mutableIntStateOf(0)
    var busy by mutableStateOf("")
    var player by mutableStateOf<MediaController?>(null)
    val focus=MutableStateFlow("")
    var playing by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var mode by mutableIntStateOf(2)
    var index by mutableIntStateOf(0)
    var queue by mutableStateOf<List<MediaItem>>(emptyList())
    var position by mutableLongStateOf(0)
    val audio=ctx.getSystemService(AudioManager::class.java)
    var volume by mutableIntStateOf(audio.getStreamVolume(3))
    val maximum=audio.getStreamMaxVolume(3).coerceAtLeast(1)
    var route by mutableStateOf("")
    private val link=MediaController.Builder(ctx,SessionToken(ctx,ComponentName(ctx,PlaybackService::class.java))).buildAsync()
    private var rescan:Job?=null
    private var lyricsScan:Job?=null
    private fun scheduleLyricsScan() {
        lyricsScan?.cancel()
        lyricsScan=viewModelScope.launch(Dispatchers.IO) {
            delay(550)
            var start=0
            while(isActive) {
                val page=dao.chunk(120,start)
                for(song in page) {
                    ensureActive()
                    ctx.embeddedLyrics(song)
                }
                if(page.size<120)break
                start+=page.size
            }
        }
    }
    val permission=if(Build.VERSION.SDK_INT>=33) "android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"
    fun allowed()=ctx.checkSelfPermission(permission)==android.content.pm.PackageManager.PERMISSION_GRANTED
    private val observer=object:ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange:Boolean) {
            if(!allowed()) return
            rescan?.cancel()
            rescan=viewModelScope.launch { delay(1800);scan(Scanner.MEDIA,true).join()
                dao.roots().first().forEach { scan(it.path,true).join() } }
        }
    }
    init {
        link.addListener({
            runCatching { link.get() }.onSuccess { player=it;it.addListener(this);sync(it,true) }
                .onFailure { message("播放服务连接失败") }
        },ctx.mainExecutor)
        viewModelScope.launch { AudioState.errors.collect { message(it) } }
        ctx.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,observer)
        viewModelScope.launch {
            if(allowed())scan(Scanner.MEDIA,true).join()
            dao.roots().first().forEach {scan(it.path,true).join()}
        }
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
    fun rescanAll()=run {
        val roots=dao.roots().first()
        if(!allowed() && roots.isEmpty())return@run message("请先允许读取音乐或添加文件夹")
        ctx.options.edit { it.remove(hiddenKey);it.remove(restoredKey) }
        var failed=0
        val sources=(if(allowed())listOf(Scanner.MEDIA) else emptyList())+roots.map{it.path}
        sources.forEach {
            try { readSource(it) }catch(e:CancellationException){throw e}catch(_:Exception){failed++}
        }
        message(if(failed==0)"已重新扫描并恢复可读取的文件夹" else "有 ${failed} 个来源无法读取，请检查授权")
    }
    private suspend fun readSource(root:String):String {
        val p=ctx.options.data.first()
        try {
            busy="正在读取音乐库"
            val result=Scanner.scan(ctx,root,p[minimumKey]?:0,p[excludeKey].orEmpty()) { next->
                viewModelScope.launch {busy=next}
            }
            lyricRevision++
            scheduleLyricsScan()
            return result
        } finally {busy=""}
    }
    fun scan(root:String,silent:Boolean=false) = run {
        if(!silent && root!=Scanner.MEDIA) {
            val name=dao.roots().first().firstOrNull{it.path==root}?.label.orEmpty()
            val key=folderKey(root,name+"/")
            ctx.options.edit { it.restorePath(key) }
            if(allowed()) readSource(Scanner.MEDIA)
        }
        val result=readSource(root)
        if(!silent)message(result)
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
    fun navigate(i:Int) { tab=i.coerceIn(1,3);browse=Browse();screen=0;sheet=null }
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
            Action.MODE->{
                val next=PlayMode.from(p.shuffleModeEnabled,p.repeatMode).next()
                p.repeatMode=next.repeat
                p.shuffleModeEnabled=next.random
                message(when(next){PlayMode.RANDOM->"随机播放";PlayMode.SINGLE->"单曲循环";PlayMode.LOOP->"列表循环"})
            }
            Action.FAVORITE->favorite(s)
            Action.LYRICS->screen=2
            Action.MORE->more(s)
            Action.ZOOM->zoom=true
            Action.INFO->{selected=s;sheet=Sheet.QUALITY}
            Action.OUTPUT->{refreshOutput();sheet=Sheet.OUTPUT}
            Action.QUEUE->sheet=Sheet.QUEUE
            Action.EQ->sheet=Sheet.EQUALIZER
        }
    }
    private fun seekCurrent(target:Long) {
        val p=player?:return
        val item=p.currentMediaItemIndex
        if(item !in 0 until p.mediaItemCount)return
        // A restored, unprepared timeline may not yet allow seek-in-current-item.
        // An indexed seek also updates its starting position before the first play.
        if(p.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM))p.seekTo(item,target)
        else if(p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))p.seekTo(target)
        else return
        position=target
    }
    fun transport(s:Song,stats:Stats?)=Transport(s,playing,shuffle,mode,stats?.favorite==true,index+1,
        queue.size,route,volume*100/maximum,{position},::seekCurrent,{press(it,s)})
}
