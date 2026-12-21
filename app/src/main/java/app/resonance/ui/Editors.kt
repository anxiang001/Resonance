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
import androidx.compose.ui.text.style.TextAlign
import android.net.Uri
import kotlinx.coroutines.flow.first

@Composable fun FolderActions(vm:Studio){
    val target=vm.folderTarget?:return
    var verified by remember(target){mutableStateOf<Uri?>(null)}
    val pick=rememberLauncherForActivityResult(OpenDocumentTree()){uri->
        if(uri!=null){
            if(runCatching{target.matches(uri)}.getOrDefault(false))verified=uri
            else vm.message("请选择同一个文件夹。未删除任何内容")
        }
    }
    Heading("管理文件夹")
    Text(target.title,Modifier.padding(horizontal=20.dp,vertical=10.dp),color=ink,fontWeight=FontWeight.SemiBold)
    Option(Icons.Outlined.FolderOff,"仅从音乐库移除","保留文件和读取授权。主动重新扫描或再次添加该文件夹时恢复。"){
        vm.removeFolder(target)
    }
    HorizontalDivider(Modifier.padding(horizontal=20.dp,vertical=6.dp))
    Option(Icons.Outlined.DeleteForever,"从设备永久删除","将删除整个文件夹，包含子文件夹、歌曲、图片及其他文件。需在系统中选择原目录并再次确认。"){
        pick.launch(if(target.rootTree)Uri.parse(target.origin) else null)
    }
    verified?.let { uri->
        AlertDialog(onDismissRequest={verified=null},title={Text("永久删除整个文件夹？")},
            text={Text(target.title+"\n\n将删除上述目录和其中的所有文件，包括非音乐文件。无法通过扫描恢复。")},
            confirmButton={TextButton({verified=null;vm.sheet=null;vm.removeFolder(target,uri)}){Text("永久删除",color=colors.error)}},
            dismissButton={TextButton({verified=null}){Text("取消")}})
    }
}

@Composable fun PlaylistEditor(vm:Studio,editing:Boolean,s:Song?){
    val old=if(editing)vm.browse.group else null
    var name by rememberSaveable(old){mutableStateOf(old.orEmpty())}
    var cover by remember(old){mutableStateOf<String?>(null)}
    var ready by remember(old){mutableStateOf(old==null)}
    LaunchedEffect(old){
        if(old!=null){cover=vm.dao.playlist(old)?.cover;ready=true}
    }
    val art=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null)vm.run {
            ready=false
            try {
                cover=withContext(Dispatchers.IO){
                    val bytes=vm.ctx.contentResolver.openInputStream(uri)?.use { input->
                        val out=java.io.ByteArrayOutputStream()
                        val buffer=ByteArray(16384)
                        while(true) {
                            val n=input.read(buffer)
                            if(n<0)break
                            require(out.size()+n<=16*1024*1024){"请选择 16 MB 以内的图片"}
                            out.write(buffer,0,n)
                        }
                        out.toByteArray()
                    }?:error("图片无法读取")
                    vm.ctx.cacheCover("list-"+java.util.UUID.randomUUID(),bytes).also { require(it.isNotBlank()){"图片无法解码"} }
                }
            } finally {ready=true}
        }
    }
    Heading(if(editing)"编辑歌单" else "创建歌单")
    val fallback=if(old!=null)remember(old){vm.dao.page(Browse(4,old,limit=1).sql())}
        .collectAsStateWithLifecycle(emptyList()).value.firstOrNull()?.art else s?.art
    Box(Modifier.fillMaxWidth().padding(vertical=12.dp),contentAlignment=Alignment.Center){
        Box(Modifier.size(126.dp).clip(RoundedCornerShape(24.dp)).background(mint)
            .clickable(enabled=ready){art.launch(arrayOf("image/*"))},contentAlignment=Alignment.Center){
            Icon(Icons.Rounded.AddPhotoAlternate,"选择封面",Modifier.size(38.dp),tint=colors.primary)
            (cover?:fallback)?.takeIf{it.isNotBlank()}?.let{
                coil.compose.AsyncImage(File(it),"歌单封面",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            }
        }
    }
    Field("歌单名称",name){name=it.take(80)}
    Option(Icons.Rounded.PhotoLibrary,"更换封面",if(cover==null)"默认使用第一首加入的歌曲封面" else "使用自选图片"){
        if(ready)art.launch(arrayOf("image/*"))
    }
    if(cover!=null)Option(Icons.Rounded.Restore,"恢复第一首歌曲封面"){cover=null}
    Submit(if(ready)"保存歌单" else "正在读取图片…"){
        if(ready)vm.run {
            val next=name.trim()
            vm.dao.editList(old,next,cover,if(editing)null else s?.uri)
            if(old!=null)vm.browse=vm.browse.copy(group=next)
            else if(s==null)vm.browse=Browse(4,next)
            vm.sheet=null
        }
    }
}

@Composable fun PickSongs(vm:Studio,name:String){
    var search by rememberSaveable{mutableStateOf("")}
    var limit by remember(search){mutableIntStateOf(100)}
    val songs by remember(search,limit){vm.dao.page(Browse(text=search,limit=limit).sql())}.collectAsStateWithLifecycle(emptyList())
    val included by produceState<Set<String>?>(null,name){value=vm.dao.orderedUris(Browse(4,name,limit=-1).sql(true)).toHashSet()}
    val picked=remember(name){mutableStateListOf<String>()}
    Column(Modifier.fillMaxWidth().fillMaxHeight(.86f).imePadding()){
        Heading("添加到 "+name)
        Field("搜索歌曲、歌手或专辑",search){search=it}
        val state=rememberLazyListState()
        LaunchedEffect(search){state.scrollToItem(0)}
        LazyColumn(Modifier.weight(1f),state){
            items(songs,key={it.uri}) {song->
                val exists=included?.contains(song.uri)==true
                val selected=exists || song.uri in picked
                Row(Modifier.fillMaxWidth().clickable(enabled=!exists && included!=null){
                    if(!picked.remove(song.uri))picked.add(song.uri)
                }.padding(horizontal=20.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
                    Cover(song,Modifier.size(44.dp));Gap(12)
                    Column(Modifier.weight(1f)){
                        Label(song.title,16,FontWeight.SemiBold);Label(song.artist,13,color=quiet)
                    }
                    if(exists)Label("已加入",13,color=quiet) else Checkbox(selected,onCheckedChange=null)
                }
            }
            if(songs.size==limit)item{LaunchedEffect(limit){limit+=100}}
            if(songs.isEmpty())item{Empty("没有找到歌曲")}
        }
        Submit(if(picked.isEmpty())"完成" else "添加 "+picked.size+" 首歌曲"){
            val ids=picked.toList()
            vm.run {
                vm.dao.addToPlaylist(name,ids)
                vm.sheet=null
            }
        }
    }
}
