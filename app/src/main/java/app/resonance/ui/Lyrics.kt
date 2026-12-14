package app.resonance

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

@Composable fun LyricView(t:Transport,lines:List<Line>,tones:Tones,offset:Long,font:Int) {
    var translate by rememberSaveable { mutableStateOf(true) }
    val accent by animateColorAsState(Color.hsl((tones.hue*.75f+tones.aux*.25f+281)%360,.63f,.83f),tween(650))
    val s=t.song
    Box(Modifier.fillMaxSize().background(Color(0xff344839))) {
        Crossfade(tones,animationSpec=tween(680)) { tone->
            val fog=Color.hsl((tone.hue+330)%360,.21f,.135f)
            val soft=Color.hsl((tone.hue+266)%360,.22f,.49f)
            Box(Modifier.fillMaxSize().background(fog)) {
                tone.blur?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxSize().scale(1.35f),contentScale=ContentScale.Crop,
                    filterQuality=FilterQuality.Medium) }
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(fog.copy(.68f))
                    drawRect(Brush.radialGradient(listOf(soft.copy(.58f),Color.Transparent),Offset(size.width*.62f,size.height*.55f),size.width*.56f))
                    drawRect(Brush.radialGradient(listOf(soft.copy(.39f),Color.Transparent),Offset(size.width*.35f,size.height*.22f),size.width*.46f))
                    drawRect(Brush.verticalGradient(listOf(fog.copy(.58f),Color.Transparent,fog.copy(.48f))))
                }
            }
        }
        if(LocalConfiguration.current.screenHeightDp<480 && LocalConfiguration.current.screenWidthDp>555) {
            Row(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if(lines.isNotEmpty()) key(s.uri,lines){SyncedText(lines,t,offset,translate,accent,32)}
                    else Capsule(tr("导入歌词","Import lyrics")){t.action(Action.LYRIC_OPTIONS)}
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Key(Icons.AutoMirrored.Rounded.ArrowBack,"返回",frost,cream){t.action(Action.BACK)}
                        Gap(8);Label(s.title,17,FontWeight.Bold,cream)
                    }
                    Wave(t,true,accent);Controls(t,true,accent)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                        Key(Icons.Rounded.Tune,"歌词设置",fg=cream){t.action(Action.LYRIC_OPTIONS)}
                        Key(Icons.Rounded.Translate,"翻译",fg=cream){translate=!translate}
                    }
                }
            }
        } else Column(Modifier.align(Alignment.Center).widthIn(max=620.dp).fillMaxSize().safeDrawingPadding().padding(horizontal=20.dp)) {
            Gap(32)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Cover(s,Modifier.size(63.dp).clickable { t.action(Action.BACK) })
                Gap(14)
                Column(Modifier.weight(1f)) {
                    Label(s.title,18,FontWeight.Bold,cream);Gap(3)
                    Label(s.artist,14,color=cream.copy(.86f))
                }
                Key(Icons.Rounded.KeyboardArrowDown,"收起歌词",frost,cream,40){t.action(Action.BACK)}
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if(lines.isEmpty()) Column(Modifier.align(Alignment.CenterStart)) {
                    Label(tr("还没有歌词","No lyrics yet"),30,FontWeight.Bold,cream)
                    Gap(14)
                    Capsule(tr("导入或编辑歌词","Import or edit lyrics")){t.action(Action.LYRIC_OPTIONS)}
                } else key(s.uri,lines) { SyncedText(lines,t,offset,translate,accent,font) }
            }
            Wave(t,true,accent)
            Gap(21)
            Controls(t,true,accent)
            Gap(28)
            Row(Modifier.fillMaxWidth().padding(horizontal=28.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Key(Icons.Rounded.Tune,"歌词设置",frost,cream,40){t.action(Action.LYRIC_OPTIONS)}
                Key(Icons.Rounded.GraphicEq,"均衡器",fg=cream){t.action(Action.EQ)}
                Key(Icons.Rounded.Translate,"翻译",if(translate) frost else Color.Transparent,if(translate) cream else cream.copy(.6f),40){translate=!translate}
            }
            Gap(8)
        }
    }
}
@Composable private fun SyncedText(lines:List<Line>,t:Transport,offset:Long,translate:Boolean,accent:Color,font:Int) {
    val state=rememberLazyListState()
    val timed=lines.first().time>=0
    val active by remember(lines,t,offset) { derivedStateOf { if(timed) activeIndex(lines,t.position()-offset) else -1 } }
    val dragging by state.interactionSource.collectIsDraggedAsState()
    var manual by remember { mutableStateOf(false) }
    LaunchedEffect(dragging) {if(dragging && timed) manual=true}
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pad=maxHeight*.26f
        LaunchedEffect(active,manual,pad) {
            if(!manual && timed) state.animateScrollToItem(active.coerceAtLeast(0))
        }
        LazyColumn(Modifier.fillMaxSize().graphicsLayer { compositingStrategy=CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Transparent,.09f to Color.Black,.88f to Color.Black,1f to Color.Transparent),blendMode=BlendMode.DstIn)
            },state,contentPadding=PaddingValues(top=if(timed) pad else 24.dp,bottom=maxHeight*.67f)) {
            itemsIndexed(lines) { i,line ->
                val focus=active==i
                val size by animateFloatAsState(if(focus) if(LocalConfiguration.current.screenWidthDp<375) min(42f,font.toFloat()) else font.toFloat() else 24f,spring(.89f,330f))
                val alpha by animateFloatAsState(if(!timed || focus) 1f else if(abs(active-i)==1) .68f else .46f,tween(320))
                Column(Modifier.fillMaxWidth().then(if(timed) Modifier.clickable {
                    manual=false;t.seek((line.time+offset).coerceAtLeast(0))
                } else Modifier).heightIn(min=48.dp)
                    .padding(vertical=if(focus) 16.dp else 9.dp)
                    .drawBehind { if(focus) drawRoundRect(accent,Offset.Zero,Size(4.5.dp.toPx(),this.size.height),CornerRadius(8f)) }
                    .padding(start=if(focus) 20.dp else 9.dp,end=if(focus) 28.dp else 0.dp)) {
                    val txt=if(focus && line.words.isNotEmpty()) {
                        val count=line.words.firstOrNull { it.time>t.position()-offset }?.start?:line.text.length
                        buildAnnotatedString {
                            append(line.text)
                            if(count>0) addStyle(SpanStyle(color=cream),0,count)
                        }
                    } else AnnotatedString(line.text)
                    Text(txt,color=cream.copy(if(focus && line.words.isNotEmpty()) .48f else alpha),
                        fontSize=size.sp,lineHeight=(size*1.11f).sp,letterSpacing=(-size*.025f).sp,
                        fontWeight=if(focus) FontWeight.Bold else FontWeight.Medium)
                    if(translate && line.translation.isNotBlank() && (focus || !timed)) {
                        Gap(8)
                        Text(line.translation,color=cream.copy(.86f),fontSize=17.sp,letterSpacing=1.6.sp)
                    }
                    if(focus && line.end!=null && t.position()-offset>line.end+1500) Label("•  •  •",18,color=accent)
                }
            }
        }
        if(manual) Capsule(tr("回到当前歌词","Follow lyrics"),true,mod=Modifier.align(Alignment.BottomCenter).width(180.dp)) {manual=false}
    }
}
