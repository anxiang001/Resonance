package app.resonance

import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheets(which:Sheet,vm:Studio,t:Transport?,scan:()->Unit,folder:()->Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val ctx=LocalContext.current
    val s=vm.selected
    fun close(){vm.sheet=null}
    ModalBottomSheet(onDismissRequest={close()},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=colors.surface,contentWindowInsets={ WindowInsets.safeDrawing }) {
        if(which==Sheet.QUEUE) {
            Heading("播放队列 · ${vm.queue.size}")
            val state=rememberLazyListState(vm.index.coerceAtLeast(0))
            LazyColumn(state=state) {
                itemsIndexed(vm.queue) { i,item->
                    Row(Modifier.fillMaxWidth().clickable {vm.player?.seekTo(i,0);vm.player?.play();close()}.padding(start=19.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Label(if(i==vm.index) "▶" else (i+1).toString(),14,color=colors.primary); Gap(12)
                        Label(item.mediaMetadata.title.toString(),16,if(i==vm.index) FontWeight.Bold else FontWeight.Normal,modifier=Modifier.weight(1f))
                        if(i>0) Key(Icons.Rounded.ArrowUpward,"上移"){vm.player?.moveMediaItem(i,i-1)}
                        Key(Icons.Rounded.Close,"移出队列"){
                            vm.player?.removeMediaItem(i)
                            if(vm.queue.size<=1){close();vm.screen=0}
                        }
                    }
                }
            }
        } else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(bottom=28.dp)) {
            when(which) {
                Sheet.EQUALIZER->EqualizerPanel(vm,prefs)
                Sheet.UPDATES->UpdatePanel(vm,prefs)
                Sheet.BACKUP->BackupPanel(vm,prefs)
                Sheet.MANAGE->{
                    Heading("音乐库管理")
                    Option(Icons.Rounded.Refresh,"扫描设备音乐","仅查询系统音乐媒体库"){close();scan()}
                    Option(Icons.Outlined.Folder,"添加文件夹","同时读取同名 LRC、TTML、SRT 和 TXT"){close();folder()}
                    val roots by remember {vm.dao.roots()}.collectAsStateWithLifecycle(emptyList())
                    roots.forEach { root->
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)){Option(Icons.Outlined.FolderOpen,root.label,"点按重新扫描"){vm.scan(root.path);close()}}
                            Key(Icons.Outlined.LinkOff,"取消目录授权"){vm.run {
                                vm.dao.forget(root.path);vm.dao.prune(root.path,-1)
                                ctx.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(root.path),Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }}
                        }
                    }
                    var excluded by remember { mutableStateOf(prefs[excludeKey].orEmpty()) }
                    Field("排除含以下文字的路径，用 ; 分隔",excluded){excluded=it}
                    val min=prefs[minimumKey]?:0
                    Heading("最短时长 · $min 秒")
                    Choices(listOf("全部","15 秒","30 秒","60 秒"),listOf(0,15,30,60).indexOf(min)){vm.set(minimumKey,listOf(0,15,30,60)[it])}
                    Submit("保存并重新扫描") { vm.run {
                        vm.set(excludeKey,excluded).join()
                        if(vm.allowed())vm.scan(Scanner.MEDIA)
                        roots.forEach { vm.scan(it.path) }
                        close()
                    } }
                    Option(Icons.Outlined.Security,"系统应用权限"){ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+ctx.packageName)))}
                }
                Sheet.MENU->if(s!=null) {
                    Heading(s.title)
                    Option(Icons.AutoMirrored.Outlined.PlaylistAdd,"加入歌单"){ vm.sheet=Sheet.LIST }
                    Option(Icons.AutoMirrored.Rounded.QueueMusic,"下一首播放"){vm.player?.addMediaItem((vm.index+1).coerceAtMost(vm.queue.size),s.item());close()}
                    Option(Icons.Outlined.FavoriteBorder,"收藏或取消收藏"){vm.favorite(s);close()}
                    Option(Icons.Outlined.Edit,"修改歌曲信息"){vm.sheet=Sheet.EDIT}
                    Option(Icons.Outlined.Lyrics,"导入或编辑歌词"){vm.sheet=Sheet.WORDS}
                    Option(Icons.Outlined.Info,"音频信息"){vm.sheet=Sheet.QUALITY}
                    Option(Icons.Rounded.GraphicEq,"均衡器与 DSP"){vm.sheet=Sheet.EQUALIZER}
                    Option(Icons.Outlined.Timer,"倍速与定时停止"){vm.sheet=Sheet.PLAYBACK}
                    if(vm.browse.filter==4 && vm.browse.group!=null)
                        Option(Icons.Rounded.RemoveCircleOutline,"移出歌单"){vm.run {vm.dao.remove(vm.browse.group!!,s.uri);close()}}
                }
                Sheet.LIST->if(s!=null) {
                    Heading("加入歌单")
                    Option(Icons.Rounded.Add,"新建歌单"){vm.sheet=Sheet.NEW_LIST}
                    val lists by remember {vm.dao.lists()}.collectAsStateWithLifecycle(emptyList())
                    lists.forEach { Option(Icons.Rounded.MusicNote,it.name) { vm.run {vm.dao.link(Entry(it.name,s.uri));close()} } }
                }
                Sheet.NEW_LIST->{
                    var name by remember { mutableStateOf("") }
                    Field("歌单名称",name){name=it}
                    Submit("保存"){ if(name.isNotBlank()) vm.run {
                        vm.dao.create(Playlist(name.trim()))
                        if(s!=null) vm.dao.link(Entry(name.trim(),s.uri))
                        close()
                    } }
                }
                Sheet.DELETE->{
                    Heading("删除歌单？")
                    Empty("原始音乐文件会保留。")
                    Submit("删除歌单"){vm.run {vm.dao.erase(vm.browse.group!!);close();vm.back()}}
                }
                Sheet.EDIT->if(s!=null) {
                    var edit by remember { mutableStateOf(s) }
                    Heading("编辑音乐库信息")
                    Field("标题",edit.title){edit=edit.copy(title=it)}
                    Field("歌手",edit.artist){edit=edit.copy(artist=it)}
                    Field("专辑",edit.album){edit=edit.copy(album=it)}
                    Field("流派",edit.genre){edit=edit.copy(genre=it)}
                    var results by remember {mutableStateOf<List<Match>>(emptyList())}
                    var picked by remember {mutableStateOf<Match?>(null)}
                    var loading by remember {mutableStateOf(false)}
                    Option(Icons.Outlined.TravelExplore,if(loading) "正在查询…" else "搜索 MusicBrainz","仅点按时向该服务发送标题和歌手，选择结果后仍需保存"){
                        if(!loading) vm.run {
                            loading=true
                            try {results=MusicBrainz.search(ctx,edit);if(results.isEmpty()) vm.message("未匹配到歌曲")}
                            finally {loading=false}
                        }
                    }
                    results.forEach { hit->
                        Option(Icons.Outlined.Album,hit.title,hit.artist+" · "+hit.album+" · "+clock(hit.length)) {
                            picked=hit;edit=edit.copy(title=hit.title,artist=hit.artist,album=hit.album.ifBlank {edit.album})
                            results=emptyList()
                        }
                    }
                    picked?.release?.takeIf {it.isNotBlank()}?.let {rid->
                        Option(Icons.Outlined.Image,"查询专辑封面","将专辑 ID 发至 Cover Art Archive"){
                            vm.run {edit=edit.copy(art=CoverArchive.fetch(ctx,rid))}
                        }
                    }
                    if(edit.art.isNotBlank()) Cover(edit,Modifier.padding(horizontal=20.dp).size(84.dp))
                    Submit("仅保存至本机"){if(edit.title.isNotBlank()) vm.run {vm.dao.put(edit.copy(custom=true));close()}}
                }
                Sheet.QUALITY->if(s!=null) {
                    Heading("音频信息")
                    fun n(x:Int)=if(x>0) x.toString() else "未知"
                    Info("源音轨",s.codec.ifBlank {"未知"})
                    Info("源采样率",n(s.hz)+" Hz")
                    Info("位深 / 声道",n(s.bits)+" bit / "+n(s.channels))
                    Info("平均码率",n(s.bitrate/1000)+" kbps")
                    if(t?.song?.uri==s.uri) {
                        Info("解码器",AudioState.decoder.collectAsStateWithLifecycle().value)
                        Info("AudioTrack",AudioState.output.collectAsStateWithLifecycle().value)
                        Info("ReplayGain",s.replay?.let { "$it dB" }?:"未知")
                        Info("DSP",if(Dsp.rate>0 && Dsp.config.isNotEmpty()) "开启 · PCM 16-bit" else "未处理")
                        Info("系统路由",vm.route)
                        Info("硬件输出规格 / 重采样","未知")
                    }
                }
                Sheet.OUTPUT->{
                    Heading(vm.route)
                    Info("媒体音量","${vm.volume*100/vm.maximum}%")
                    Slider(vm.volume.toFloat(),{vm.audio.setStreamVolume(3,it.roundToInt(),0);vm.volume=it.roundToInt()},
                        Modifier.padding(horizontal=24.dp),valueRange=0f..vm.maximum.toFloat())
                    Option(Icons.Outlined.Speaker,"系统声音与输出设置","也可从媒体通知切换输出设备"){
                        ctx.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                    }
                }
                Sheet.WORDS->Words(vm,s,prefs)
                Sheet.LOOK->{
                    Heading("明暗模式")
                    Choices(listOf("系统","浅色","深色","纯黑"),prefs[themeKey]?:1){vm.set(themeKey,it)}
                    Heading("主题颜色")
                    Choices(listOf("共鸣","系统","封面","自定"),prefs[sourceKey]?:0){vm.set(sourceKey,it)}
                    if(prefs[sourceKey]==3) Slider(prefs[hueKey]?:104f,{ vm.set(hueKey,it) },Modifier.padding(horizontal=24.dp),valueRange=0f..359f)
                    Toggle("播放页独立跟随封面",prefs[albumKey]==true){vm.set(albumKey,it)}
                    Toggle("歌词页跟随封面",prefs[lyricsKey]!=false){vm.set(lyricsKey,it)}
                }
                Sheet.PLAYBACK->{
                    val speed=prefs[speedKey]?:1f
                    Heading("播放速度 · $speed ×")
                    Choices(listOf("0.75","1","1.25","1.5","2"),listOf(.75f,1f,1.25f,1.5f,2f).indexOf(speed)){
                        vm.set(speedKey,listOf(.75f,1f,1.25f,1.5f,2f)[it])
                    }
                    Heading("播放淡入")
                    Choices(listOf("关","0.5 秒","1 秒","2 秒"),listOf(0,500,1000,2000).indexOf(prefs[fadeKey]?:0)){
                        vm.set(fadeKey,listOf(0,500,1000,2000)[it])
                    }
                    Toggle("ReplayGain 单曲增益",prefs[replayKey]==true){vm.set(replayKey,it)}
                    val end by AudioState.sleepAt.collectAsStateWithLifecycle()
                    Heading("定时停止"+if(end>0) " · "+java.text.SimpleDateFormat("HH:mm",java.util.Locale.ROOT).format(java.util.Date(end)) else "")
                    Choices(listOf("关闭","15 分","30 分","60 分"),if(end==0L) 0 else -1){
                        AudioState.sleepAt.value=if(it==0) 0 else System.currentTimeMillis()+listOf(0,15,30,60)[it]*60000L
                    }
                }
                else->Unit
            }
        }
    }
}
@Composable fun Info(key:String,value:String) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=9.dp)) {
        Label(key,14,color=quiet);Gap(15)
        Text(value,Modifier.weight(1f),color=ink,textAlign=TextAlign.End,fontSize=14.sp)
    }
}
@Composable fun Field(key:String,value:String,multi:Boolean=false,edit:(String)->Unit) {
    OutlinedTextField(value,edit,Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=5.dp),label={Text(key)},
        singleLine=!multi,minLines=if(multi) 5 else 1,maxLines=if(multi) 10 else 1,shape=RoundedCornerShape(16.dp))
}
@Composable fun Submit(label:String,go:()->Unit) {
    Button(go,Modifier.padding(horizontal=20.dp,vertical=7.dp).fillMaxWidth().heightIn(min=48.dp)) { Text(label) }
}
@Composable fun Choices(options:List<String>,at:Int,set:(Int)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i,v->Capsule(v,i==at,strong=true){set(i)} }
    }
}
@Composable fun Toggle(name:String,value:Boolean,set:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically) {
        Label(name,15,modifier=Modifier.weight(1f),lines=2)
        Switch(value,set)
    }
}
@Composable private fun Words(vm:Studio,s:Song?,prefs:Preferences) {
    Heading("歌词字号")
    Choices(listOf("28","34","38","42","48"),listOf(28,34,38,42,48).indexOf(prefs[fontKey]?:48)){
        vm.set(fontKey,listOf(28,34,38,42,48)[it])
    }
    Toggle("封面氛围背景",prefs[lyricsKey]!=false){vm.set(lyricsKey,it)}
    if(s==null) return
    var text by remember {mutableStateOf("")}
    var offset by remember {mutableStateOf("0")}
    val state by remember(s.uri) { vm.dao.stats(s.uri) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(state?.lyrics,state?.offset) {
        offset=(state?.offset?:0).toString()
        text=state?.lyrics?:withContext(Dispatchers.IO) { File(vm.ctx.filesDir,cacheKey(s.uri)+".lrc").takeIf {it.isFile}?.readText().orEmpty() }
    }
    val load=rememberLauncherForActivityResult(OpenDocument()) {uri->
        if(uri!=null) vm.run { text=withContext(Dispatchers.IO){vm.ctx.readTextFile(uri)} }
    }
    Option(Icons.Outlined.FileOpen,"从文件导入","LRC、增强 LRC、SRT、TTML、TXT") {load.launch(arrayOf("*/*"))}
    Option(Icons.Rounded.Language,"匹配 LRCLIB 歌词","点按会发送歌名、歌手、专辑和时长。请核对后保存") {
        vm.run {text=LrcLib.find(vm.ctx,s)}
    }
    Field("歌词内容",text,true){text=it}
    Field("整体延后（毫秒，负数提前）",offset){offset=it}
    Submit("保存歌词"){vm.run {
        require(text.toByteArray().size<900000) {"歌词过长"}
        vm.dao.ensure(Stats(s.uri));vm.dao.setLyrics(s.uri,text,offset.toLongOrNull()?:0L)
        vm.sheet=null
    }}
}
