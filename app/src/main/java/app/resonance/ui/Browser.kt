package app.resonance

import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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

import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable fun Browser(vm:Studio,t:Transport?,scan:()->Unit,folder:()->Unit) {
    val short=LocalConfiguration.current.screenHeightDp<480
    val tab=vm.tab
    val query=vm.browse
    val filter=query.filter
    val groups=filter>=2 && query.group==null
    val home=tab<2 && filter==0 && query.kind==null
    val shown=if(tab==0) Browse(kind=CollectionKind.HISTORY,limit=24) else query
    val songs by remember(shown){vm.dao.page(shown.sql())}.collectAsStateWithLifecycle(emptyList())
    val total by remember {vm.dao.total()}.collectAsStateWithLifecycle(0)
    val state=rememberLazyListState()
    LaunchedEffect(tab,query.copy(limit=0)) {state.scrollToItem(0)}
    val compact by remember { derivedStateOf {state.firstVisibleItemIndex>0 || state.firstVisibleItemScrollOffset>90} }
    Box(Modifier.fillMaxSize().stoneWash(mint.copy(.65f)).safeDrawingPadding(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=680.dp).fillMaxSize().imePadding()) {
            CompositionLocalProvider(LocalFilter provides filter) {
                LibraryBar(tab,{vm.browse=Browse(it)},if(compact || short) 1f else 0f,{vm.navigate(2)},{vm.sheet=Sheet.MANAGE})
            }
            if(tab==2) OutlinedTextField(query.text,{vm.browse=Browse(text=it)},
                Modifier.fillMaxWidth().padding(horizontal=18.dp),singleLine=true,shape=pill,
                leadingIcon={Icon(Icons.Outlined.Search,null)},placeholder={Label(tr("歌曲、歌手或专辑","Songs, artists, albums"),color=quiet)})
            if(vm.busy.isNotBlank()) Label(vm.busy,13,color=colors.primary,modifier=Modifier.padding(horizontal=20.dp,vertical=4.dp))
            val grouped=if(groups) remember(filter){vm.dao.groups(groupsFor(filter))}.collectAsStateWithLifecycle(emptyList()).value else emptyList()
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),state,contentPadding=PaddingValues(bottom=12.dp,top=if(tab==1) 13.dp else 4.dp)) {
                when {
                    tab==3 -> item { SettingsView(vm) }
                    groups -> {
                        if(filter==4) item { Option(Icons.Rounded.Add,tr("新建歌单","New playlist")) { vm.selected=null;vm.sheet=Sheet.NEW_LIST } }
                        items(grouped,key={it.name}) { group->
                            Option(when(filter){2->Icons.Outlined.Album;3->Icons.Outlined.Person;4->Icons.AutoMirrored.Outlined.PlaylistPlay;5->Icons.Outlined.Folder;else->Icons.Outlined.Style},
                                group.name,group.total.toString()) { vm.browse=Browse(filter,group.name) }
                        }
                        if(grouped.isEmpty()) item { Empty(tr("暂无分组","No groups yet")) }
                    }
                    home -> {
                        if(t!=null) item {
                            Heading(tr("继续播放","Continue Listening"))
                            Continue(t,{vm.screen=1})
                            Gap(14)
                        }
                        if(total==0) item { Welcome(scan,folder) }
                        if(songs.isNotEmpty()) item {
                            Heading(if(tab==0) tr("最近播放","Recently Played") else tr("最近加入","Recently Added")) {
                                vm.navigate(1);vm.browse=shown.copy(filter=1,limit=100)
                            }
                            Shelf(songs.take(20),{vm.play(songs,it)},vm::more)
                            Gap(14)
                        }
                        if(tab==0 && songs.isEmpty() && total>0) item { Option(Icons.Rounded.LibraryMusic,tr("浏览音乐库","Browse library")){vm.navigate(1)} }
                        item {
                            Heading(tr("智能歌单","Smart Collections"))
                            Collections { vm.navigate(1);vm.browse=Browse(filter=1,kind=it) }
                        }
                    }
                    else -> {
                        if(query.kind!=null || query.group!=null) item {
                            Row(Modifier.padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                Key(Icons.AutoMirrored.Rounded.ArrowBack,"返回"){vm.back()}
                                Label(query.group?:query.kind!!.let {tr(it.zh,it.en.replace("\n"," "))},19,FontWeight.Bold,modifier=Modifier.weight(1f))
                                if(filter==4) Key(Icons.Outlined.Delete,"删除歌单"){vm.sheet=Sheet.DELETE}
                            }
                        }
                        items(songs,key={it.uri}) { s->
                            Row(Modifier.fillMaxWidth().clickable { vm.play(songs,s) }.padding(start=20.dp,end=6.dp,top=7.dp,bottom=7.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Cover(s,Modifier.size(51.dp),12);Gap(13)
                                Column(Modifier.weight(1f)) {
                                    Label(s.title,16,FontWeight.SemiBold,if(s.uri==t?.song?.uri) colors.primary else ink)
                                    Label(s.artist,14,color=quiet)
                                }
                                Label(clock(s.duration),12,color=quiet)
                                Key(Icons.Rounded.MoreVert,"歌曲操作"){vm.more(s)}
                            }
                        }
                        if(songs.size==query.limit) item {LaunchedEffect(query){vm.browse=query.copy(limit=query.limit+100)} }
                        if(songs.isEmpty()) item { Empty(tr("暂无歌曲","No songs here yet")) }
                    }
                }
            }
            if(t!=null && !short) Continue(t,{vm.screen=1},true)
            if(short && t!=null) Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {Continue(t,{vm.screen=1},true)}
                Box(Modifier.weight(1f)) {Nav(tab,vm::navigate)}
            } else Nav(tab,vm::navigate)
        }
    }
}
@Composable fun Empty(msg:String) { Label(msg,16,color=quiet,modifier=Modifier.padding(24.dp),lines=5) }
@Composable private fun Welcome(scan:()->Unit,folder:()->Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=16.dp).background(mint.copy(.78f),RoundedCornerShape(28.dp)).padding(22.dp)) {
        Box(Modifier.size(72.dp).background(sage,Stone),contentAlignment=Alignment.Center) {
            Icon(Icons.Rounded.GraphicEq,null,Modifier.size(37.dp),colors.onSecondary)
        }
        Gap(22)
        Label(tr("从一首歌开始","Start with your music"),24,FontWeight.Bold,lines=2)
        Gap(9)
        Label(tr("扫描设备音乐，或选择存放歌曲和歌词的文件夹。文件留在你的设备上。","Scan audio on this device or choose a folder with music and lyrics. Your files stay on your device."),15,color=quiet,lines=5)
        Gap(18)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Capsule(tr("扫描音乐","Scan audio"),true,strong=true,click=scan)
            Capsule(tr("选文件夹","Add folder"),click=folder)
        }
    }
}
@Composable fun Option(icon:ImageVector,name:String,detail:String="",click:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=click).heightIn(min=56.dp).padding(horizontal=20.dp,vertical=9.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(24.dp),colors.primary)
        Gap(17)
        Column(Modifier.weight(1f)) {
            Label(name,16,FontWeight.Medium,lines=2)
            if(detail.isNotBlank()) Label(detail,13,color=quiet,lines=3)
        }
        Icon(Icons.Rounded.ChevronRight,null,tint=quiet)
    }
}
@Composable fun SettingsView(vm:Studio) {
    Heading("个性化")
    Option(Icons.Outlined.Palette,"外观与主题","品牌色、封面取色、深色与 AMOLED") { vm.sheet=Sheet.LOOK }
    Option(Icons.Outlined.Lyrics,"歌词排版","字号与背景") { vm.selected=null; vm.sheet=Sheet.WORDS }
    Heading("音乐与播放")
    Option(Icons.Outlined.Headphones,"播放设置","倍速、定时停止、淡入"){vm.sheet=Sheet.PLAYBACK}
    Option(Icons.Rounded.GraphicEq,"均衡器与 DSP","图形均衡、参数均衡与 AutoEQ"){vm.sheet=Sheet.EQUALIZER}
    Option(Icons.Outlined.Speaker,"音频输出",vm.route){vm.sheet=Sheet.OUTPUT}
    Option(Icons.Outlined.LibraryMusic,"音乐库管理","扫描、授权目录、时长过滤"){vm.sheet=Sheet.MANAGE}
    Heading("数据与维护")
    Option(Icons.Outlined.Backup,"备份与私有同步","手动备份、合并与恢复"){vm.sheet=Sheet.BACKUP}
    Option(Icons.Outlined.SystemUpdate,"检查更新","当前版本 "+BuildConfig.VERSION_NAME){vm.sheet=Sheet.UPDATES}
    Heading("关于")
    Empty("RESONANCE  ·  共鸣  ${BuildConfig.VERSION_NAME}\n本地音乐播放器。未开启网络服务时，音乐库与播放记录仅保存在设备上。")
}
