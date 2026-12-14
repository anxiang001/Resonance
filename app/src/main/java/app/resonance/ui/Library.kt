package app.resonance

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

@Composable fun LibraryBar(tab:Int,setTab:(Int)->Unit,compact:Float,search:()->Unit,options:()->Unit) {
    val big by animateFloatAsState(compact,tween(210))
    Row(Modifier.fillMaxWidth().padding(start=20.dp,end=8.dp,top=(32-29*big).dp,bottom=(10-7*big).dp),
        verticalAlignment=Alignment.CenterVertically) {
        Label(when(tab){0->tr("首页","Home");1->tr("音乐库","Library");2->tr("搜索","Search");else->tr("设置","Settings")},
            (36-12*big).roundToInt(),FontWeight.Bold,modifier=Modifier.weight(1f))
        if(tab!=2) Key(Icons.Rounded.Search,"搜索",glyph=25,tap=search)
        Key(Icons.Rounded.MoreVert,"管理音乐库",tap=options)
    }
    if(tab==1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        val list=if(cn) listOf("全部","歌曲","专辑","歌手","歌单","文件夹","流派") else listOf("All","Songs","Albums","Artists","Playlists","Folders","Genres")
        list.forEachIndexed { i,name->Capsule(name,LocalFilter.current==i,strong=true){setTab(i)} }
    }
}
val LocalFilter=compositionLocalOf { 0 }

@Composable fun Heading(title:String,see:(()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp).heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
        Label(title,20,FontWeight.Bold,modifier=Modifier.weight(1f))
        if(see!=null) Box(Modifier.heightIn(min=48.dp).clip(pill).clickable(onClick=see),contentAlignment=Alignment.Center) {
            Label(tr("查看全部","See all"),14,FontWeight.Medium,colors.primary)
        }
    }
}

@Composable fun Continue(t:Transport,expand:()->Unit,mini:Boolean=false) {
    val s=t.song
    val drag=if(mini) Modifier.pointerInput(Unit) {
        var dy=0f
        detectVerticalDragGestures(onDragStart={dy=0f},onDragEnd={ if(dy < -28.dp.toPx()) expand() }) { change,y->change.consume();dy+=y }
    } else Modifier
    Row(Modifier.fillMaxWidth().padding(horizontal=if(mini) 10.dp else 20.dp)
        .clip(RoundedCornerShape(19.dp)).background(plate).then(drag).clickable(onClick=expand)
        .padding(start=11.dp,end=6.dp,top=if(mini) 7.dp else 11.dp,bottom=if(mini) 7.dp else 11.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Cover(s,Modifier.size(if(mini) 46.dp else 76.dp),if(mini) 10 else 15)
        Gap(14)
        Column(Modifier.weight(1f)) {
            Label(s.title,if(mini) 14 else 17,FontWeight.Bold)
            Gap(2);Label(s.artist,if(mini) 12 else 14,color=quiet)
            if(!mini) {
                Gap(12)
                val tint=colors.primary
                Canvas(Modifier.fillMaxWidth().padding(end=11.dp).height(5.dp).clip(pill).background(quiet.copy(.18f))) {
                    val fraction=(t.position().toFloat()/s.duration.coerceAtLeast(1)).coerceIn(0f,1f)
                    drawRoundRect(tint,size=Size(fraction*size.width,size.height),cornerRadius=CornerRadius(12f))
                }
            }
        }
        if(mini && LocalConfiguration.current.screenWidthDp>=360) Key(Icons.Rounded.SkipPrevious,"上一首"){t.action(Action.PREV)}
        Key(if(t.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(t.playing) "暂停" else "播放",mint,d=40){t.action(Action.PLAY)}
        if(mini) Key(Icons.Rounded.SkipNext,"下一首"){t.action(Action.NEXT)}
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Shelf(songs:List<Song>,onPlay:(Song)->Unit,more:(Song)->Unit) {
    BoxWithConstraints {
        val span=((maxWidth-60.dp)/3).coerceAtMost(168.dp)
        LazyRow(Modifier.padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            items(songs,key={it.uri}) { s ->
                Column(Modifier.width(span).clip(RoundedCornerShape(12.dp)).combinedClickable(onClick={onPlay(s)},onLongClick={more(s)})) {
                    Cover(s,Modifier.size(span),16)
                    Gap(6)
                    Label(s.title,15,FontWeight.SemiBold,modifier=Modifier.padding(start=3.dp))
                    Label(s.artist,14,color=quiet,modifier=Modifier.padding(start=3.dp))
                }
            }
        }
    }
}

enum class CollectionKind(val zh:String,val en:String,val icon:ImageVector) {
    OFTEN("经常播放","Frequently\nPlayed",Icons.Rounded.AutoAwesome),
    HEART("我的收藏","Favorites",Icons.Outlined.FavoriteBorder),
    NIGHT("夜间聆听","Night\nListening",Icons.Outlined.DarkMode),
    HISTORY("最近播放","History",Icons.Outlined.History),
    LOSSLESS("无损音乐","Lossless",Icons.Outlined.Hd),
    HIGH("高解析度","Hi-Res",Icons.Rounded.GraphicEq),
    NEW("从未播放","Unplayed",Icons.Rounded.FiberNew),
    REPEAT("疑似重复","Duplicates",Icons.Rounded.ContentCopy)
}
@Composable fun Collections(choose:(CollectionKind)->Unit) {
    BoxWithConstraints {
        val span=((maxWidth-56.dp)/3).coerceAtMost(164.dp)
        LazyRow(Modifier.padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            items(CollectionKind.entries) { item->
                val bg=when(item) {
                    CollectionKind.OFTEN->mint.copy(.72f)
                    CollectionKind.HEART->if(isDark) Color(0xff4b392d) else Color(0xfff4e6d7)
                    CollectionKind.NIGHT->colors.tertiaryContainer
                    else-> plate
                }
                Column(Modifier.width(span).heightIn(min=92.dp).clip(RoundedCornerShape(21.dp)).background(bg)
                    .clickable { choose(item) }.padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    if(item==CollectionKind.OFTEN) {
                        val c=colors.primary
                        Canvas(Modifier.size(25.dp)) {
                            val h=size.width*.5f
                            drawPath(Path().apply {
                                moveTo(h,0f);quadraticTo(h,h,h*2,h);quadraticTo(h,h,h,2*h)
                                quadraticTo(h,h,0f,h);quadraticTo(h,h,h,0f)
                            },c)
                        }
                    } else Icon(item.icon,null,Modifier.size(25.dp),ink)
                    Gap(6);Label(tr(item.zh,item.en),14,FontWeight.Medium,lines=3,center=true)
                }
            }
        }
    }
}
@Composable fun Nav(tab:Int,open:(Int)->Unit) {
    val icons=listOf(Icons.Outlined.Home,Icons.Outlined.LibraryMusic,Icons.Outlined.Search,Icons.Outlined.Settings)
    val names=if(cn) listOf("首页","音乐库","搜索","设置") else listOf("Home","Library","Search","Settings")
    Row(Modifier.fillMaxWidth().padding(top=7.dp,bottom=6.dp)) {
        icons.forEachIndexed { i,ic ->
            val selected=tab==i
            val width by animateDpAsState(if(selected) 64.dp else 34.dp,spring(.72f))
            Column(Modifier.weight(1f).heightIn(min=52.dp).clip(pill).clickable(role=Role.Tab) { open(i) }
                .semantics { this.selected=selected },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Box(Modifier.size(width,29.dp).background(if(selected) mint else Color.Transparent,pill),contentAlignment=Alignment.Center) {
                    Icon(ic,null,Modifier.size(22.dp),if(selected) colors.primary else ink)
                }
                Gap(2)
                Label(names[i],12,if(selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}