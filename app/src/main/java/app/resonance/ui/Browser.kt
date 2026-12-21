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
    val home=tab==1 && filter==0 && query.kind==null
    val shown=query
    val playlists=if(home)remember{vm.dao.groups(groupsFor(4))}.collectAsStateWithLifecycle(emptyList()).value else emptyList()
    val songs by remember(shown){vm.dao.page(shown.sql())}.collectAsStateWithLifecycle(emptyList())
    val state=rememberLazyListState()
    val current=t?.song?.uri
    val here=remember(songs,current){songs.indexOfFirst {it.uri==current}}
    val base=query.copy(limit=0)
    LaunchedEffect(tab,base){state.scrollToItem(0)}
    LaunchedEffect(tab,base,current,vm.screen,here,songs.isEmpty()){
        if(vm.screen!=0 || home || groups || tab==3 || current==null || songs.isEmpty())return@LaunchedEffect
        if(here<0 && songs.size>=query.limit) {
            val rank=vm.dao.orderedUris(query.copy(limit=-1).sql(true)).indexOf(current)
            if(rank>=query.limit && vm.browse==query)vm.browse=query.copy(limit=rank+50)
        }else if(here>=0) {
            val header=if(query.kind!=null || query.group!=null)1 else 0
            val target=here+header
            if(state.layoutInfo.visibleItemsInfo.none{it.index==target && it.offset>=0 && it.offset+it.size<=state.layoutInfo.viewportEndOffset}){
                state.scrollToItem((target-2).coerceAtLeast(0))
                withFrameNanos{}
                if(state.layoutInfo.visibleItemsInfo.none {it.index==target})state.scrollToItem(target)
            }
        }
    }
    // Resizing the header can push a short list back across its own collapse threshold.
    val fixedHeader=home || filter==4
    val compact by remember { derivedStateOf {state.firstVisibleItemIndex>0 || state.firstVisibleItemScrollOffset>90} }
    Box(Modifier.fillMaxSize().stoneWash(mint.copy(.65f)).safeDrawingPadding(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=680.dp).fillMaxSize().imePadding()) {
            CompositionLocalProvider(LocalFilter provides filter) {
                LibraryBar(tab,{vm.browse=Browse(it)},if(short || (!fixedHeader && compact)) 1f else 0f,{vm.navigate(2)},{vm.sheet=Sheet.MANAGE})
            }
            if(tab==2) OutlinedTextField(query.text,{vm.browse=Browse(text=it)},
                Modifier.fillMaxWidth().padding(horizontal=18.dp),singleLine=true,shape=pill,
                leadingIcon={Icon(Icons.Outlined.Search,null)},placeholder={Label(tr("歌曲、歌手或专辑","Songs, artists, albums"),color=quiet)})
            if(vm.busy.isNotBlank()) Label(vm.busy,13,color=colors.primary,modifier=Modifier.padding(horizontal=20.dp,vertical=4.dp))
            val grouped=if(groups) remember(filter){vm.dao.groups(groupsFor(filter))}.collectAsStateWithLifecycle(emptyList()).value else emptyList()
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),state,contentPadding=PaddingValues(bottom=if(fixedHeader && t!=null) 24.dp else 12.dp,top=if(tab==1) 13.dp else 4.dp)) {
                when {
                    tab==3 -> item { SettingsView(vm) }
                    groups -> {
                        if(filter==5) item { FolderBar(scan,folder) }
                        if(filter==4) item { Option(Icons.Rounded.Add,tr("新建歌单","New playlist")) { vm.selected=null;vm.sheet=Sheet.NEW_LIST } }
                        items(grouped,key={it.origin+"|"+it.name}) { group->GroupRow(vm,filter,group) }
                        if(grouped.isEmpty()) item { Empty(tr("暂无分组","No groups yet")) }
                    }
                    home -> {
                        if(t!=null) item {
                            Heading(tr("继续播放","Continue Listening"))
                            Continue(t,{vm.screen=1})
                            Gap(14)
                        }
                        item {
                            Shortcuts {vm.browse=Browse(filter=1,kind=it)}
                        }
                        if(songs.isNotEmpty())item {
                            Heading(tr("最近加入","Recently Added")) {vm.browse=Browse(filter=1)}
                            Shelf(songs.take(20),{vm.play(songs,it)},vm::more)
                            Gap(12)
                        }
                        item {
                            Heading(tr("我的歌单","My playlists")){vm.browse=Browse(4)}
                            Option(Icons.Rounded.Add,"新建歌单"){vm.selected=null;vm.sheet=Sheet.NEW_LIST}
                        }
                        items(playlists,key={it.name}){GroupRow(vm,4,it)}
                    }
                    else -> {
                        if(query.kind!=null || query.group!=null) item {
                            Row(Modifier.padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                Key(Icons.AutoMirrored.Rounded.ArrowBack,"返回"){vm.back()}
                                Label(query.group?:query.kind!!.let {tr(it.zh,it.en.replace("\n"," "))},19,FontWeight.Bold,modifier=Modifier.weight(1f))
                                if(filter==4) Key(Icons.Rounded.Add,"添加歌曲"){vm.sheet=Sheet.ADD_SONGS}
                                if(filter==4) Key(Icons.Outlined.Edit,"修改歌单"){vm.selected=null;vm.sheet=Sheet.EDIT_LIST}
                                if(filter==5) Key(Icons.Outlined.FolderDelete,"移除文件夹"){vm.showFolder(FolderTarget(query.origin,query.group!!))}
                                if(filter==4) Key(Icons.Outlined.Delete,"删除歌单"){vm.sheet=Sheet.DELETE}
                            }
                        }
                        items(songs,key={it.uri}) { s->
                            Row(Modifier.fillMaxWidth().background(if(s.uri==current)mint.copy(.48f) else Color.Transparent).clickable { vm.play(songs,s) }.padding(start=20.dp,end=6.dp,top=7.dp,bottom=7.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Cover(s,Modifier.size(51.dp),12);Gap(13)
                                Column(Modifier.weight(1f)) {
                                    Label(s.title,16,FontWeight.SemiBold,if(s.uri==t?.song?.uri) colors.primary else ink)
                                    Label(s.artist,14,color=quiet)
                                }
                                if(s.uri==current)Icon(Icons.Rounded.GraphicEq,"正在播放",tint=colors.primary) else Label(clock(s.duration),12,color=quiet)
                                Key(Icons.Rounded.MoreVert,"歌曲操作"){vm.more(s)}
                            }
                        }
                        if(songs.size==query.limit) item {LaunchedEffect(query){if(vm.browse==query)vm.browse=query.copy(limit=query.limit+100)} }
                        if(songs.isEmpty()) item {
                            if(filter==4)Option(Icons.Rounded.Add,"添加歌曲","第一首歌曲的封面将作为默认歌单封面"){vm.sheet=Sheet.ADD_SONGS}
                            else Empty(tr("暂无歌曲","No songs here yet"))
                        }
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
    Option(Icons.Outlined.Palette,"外观与主题","清新配色、调色盘、封面取色和深色模式") { vm.sheet=Sheet.LOOK }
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

@Composable fun GroupRow(vm:Studio,filter:Int,group:Group) {
    val artist=filter==3
    Row(Modifier.fillMaxWidth().clickable {vm.browse=Browse(filter,group.name,origin=group.origin)}
        .padding(start=20.dp,end=10.dp,top=8.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
        val art=group.art.orEmpty()
        Box(Modifier.size(56.dp).clip(if(artist)CircleShape else RoundedCornerShape(15.dp))
            .background(Brush.linearGradient(listOf(mint,colors.tertiaryContainer))),contentAlignment=Alignment.Center){
            if(filter==5)Icon(Icons.Outlined.Folder,null,tint=colors.primary)
            else if(art.isNotBlank())coil.compose.AsyncImage(java.io.File(art),group.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else if(filter==4)Icon(Icons.AutoMirrored.Outlined.PlaylistPlay,null,tint=colors.primary)
            else Label(group.name.take(1).uppercase(),23,FontWeight.Bold,colors.primary)
        }
        Gap(14)
        Column(Modifier.weight(1f)){
            Label(group.name,16,FontWeight.SemiBold)
            Label(group.total.toString()+tr(" 首"," tracks"),13,color=quiet)
        }
        if(filter==5)Key(Icons.Outlined.MoreVert,"移除文件夹"){vm.showFolder(FolderTarget(group.origin,group.name))}
        else Icon(Icons.Rounded.ChevronRight,null,Modifier.padding(end=10.dp),quiet)
    }
}

@Composable private fun FolderBar(scan:()->Unit,folder:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Capsule("添加文件夹",false,Icons.Outlined.CreateNewFolder,Modifier.weight(1.18f)){folder()}
        Capsule("重新扫描",false,Icons.Rounded.Refresh,Modifier.weight(1f)){scan()}
    }
}
