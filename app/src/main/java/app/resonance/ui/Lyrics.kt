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

@Composable fun LyricView(t:Transport,loadedLines:List<Line>?,tones:Tones,offset:Long,font:Int,alignment:LyricAlignment,align:(LyricAlignment)->Unit,saveFont:(Int)->Unit) {
    val lines=loadedLines.orEmpty()
    var lyricSize by remember(font){mutableFloatStateOf(font.toFloat())}
    val trans=remember(t.song.uri,lines){Bilingual(lines)}
    key(t.song.uri,lines){TranslationPrompt(trans,lines)}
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
                    if(lines.isNotEmpty()) key(s.uri,lines){SyncedText(lines,t,offset,trans,accent,lyricSize.roundToInt(),alignment)}
                    else if(loadedLines!=null) NoLyrics(Modifier.align(Alignment.Center))
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Key(Icons.AutoMirrored.Rounded.ArrowBack,"返回",frost,cream){t.action(Action.BACK)}
                        Gap(8);Label(s.title,17,FontWeight.Bold,cream)
                    }
                    LyricTools(loadedLines,trans,lyricSize,{lyricSize=it},saveFont,alignment,align)
                    Wave(t,true,accent);Controls(t,true,accent)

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
                if(lines.isNotEmpty()) key(s.uri,lines) { SyncedText(lines,t,offset,trans,accent,lyricSize.roundToInt(),alignment) }
                else if(loadedLines!=null) NoLyrics(Modifier.align(Alignment.Center))
            }
            LyricTools(loadedLines,trans,lyricSize,{lyricSize=it},saveFont,alignment,align)
            Wave(t,true,accent)
            Gap(21)
            Controls(t,true,accent)
            Gap(24)
        }
    }
}
@Composable private fun NoLyrics(modifier:Modifier) {
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally){
        Icon(Icons.Rounded.MusicNote,null,Modifier.size(36.dp),cream.copy(.56f))
        Gap(10)
        Label(tr("纯音乐，请欣赏","Instrumental · Enjoy the music"),18,FontWeight.Medium,cream.copy(.76f))
    }
}
@Composable private fun LyricTools(lines:List<Line>?,trans:Bilingual,size:Float,preview:(Float)->Unit,save:(Int)->Unit,
    alignment:LyricAlignment,align:(LyricAlignment)->Unit) {
    if(lines.isNullOrEmpty()){
        if(lines==null)Spacer(Modifier.height(97.dp))
        return
    }
    var sizing by rememberSaveable {mutableStateOf(false)}
    val tint by animateColorAsState(if(sizing)lime else cream.copy(.10f),tween(180))
    val translated by animateColorAsState(if(trans.visible)lime else cream.copy(.10f),tween(180))
    val hasTranslation=trans.hasTranslation
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom){
        Column(Modifier.weight(1f).padding(end=6.dp),horizontalAlignment=Alignment.End) {
            if(trans.status.isNotBlank())Label(trans.status,12,color=cream,lines=2)
            else if(trans.visible && trans.machine)Label("Google 机翻 · 仅供参考",12,color=cream.copy(.78f))
            AnimatedVisibility(sizing,enter=expandHorizontally(expandFrom=Alignment.End)+fadeIn(),
                exit=shrinkHorizontally(shrinkTowards=Alignment.End)+fadeOut()) {
                Column(Modifier.widthIn(max=188.dp).clip(RoundedCornerShape(22.dp))
                    .background(Color.Black.copy(.20f)).border(1.dp,cream.copy(.18f),RoundedCornerShape(22.dp))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=2.dp),verticalAlignment=Alignment.CenterVertically) {
                        LyricAlignment.entries.forEach { option->
                            val active=alignment==option
                            val icon=when(option) {
                                LyricAlignment.LEFT->Icons.Rounded.FormatAlignLeft
                                LyricAlignment.CENTER->Icons.Rounded.FormatAlignCenter
                                LyricAlignment.RIGHT->Icons.Rounded.FormatAlignRight
                            }
                            Box(Modifier.weight(1f).height(46.dp).clip(pill)
                                .semantics { selected=active }
                                .clickable(role=Role.RadioButton){align(option)},contentAlignment=Alignment.Center){
                                Box(Modifier.size(40.dp,32.dp).background(if(active)lime else Color.Transparent,pill),
                                    contentAlignment=Alignment.Center){
                                    Icon(icon,tr("歌词"+option.zh,"Align lyrics "+option.en.lowercase()),Modifier.size(19.dp),if(active)olive else cream)
                                }
                            }
                        }
                    }
                    Row(Modifier.height(44.dp).fillMaxWidth()
                        .padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Label(size.roundToInt().toString(),14,FontWeight.SemiBold,cream)
                        Slider(size,preview,Modifier.weight(1f).semantics{contentDescription="歌词字号"},
                            valueRange=lyricSizeRange,onValueChangeFinished={save(size.roundToInt())},
                            colors=SliderDefaults.colors(thumbColor=lime,activeTrackColor=lime,inactiveTrackColor=frost))
                    }
                }
            }
        }
        Column(Modifier.clip(pill).background(Brush.verticalGradient(listOf(cream.copy(.085f),Color.Black.copy(.10f))))
            .border(1.dp,cream.copy(.17f),pill),horizontalAlignment=Alignment.CenterHorizontally) {
            if(lines.isNotEmpty()) {
                val description=when {
                    trans.working->"取消翻译"
                    trans.visible->"隐藏译文"
                    hasTranslation->"显示歌词自带译文"
                    else->"翻译歌词"
                }
                Box(Modifier.size(48.dp).clip(CircleShape)
                    .semantics {contentDescription=description; selected=trans.visible}
                    .clickable(role=Role.Button){trans.tap()},contentAlignment=Alignment.Center) {
                    Box(Modifier.size(35.dp).background(translated,CircleShape),contentAlignment=Alignment.Center) {
                        if(trans.working)CircularProgressIndicator(Modifier.size(20.dp),color=cream,strokeWidth=2.dp)
                        else Icon(Icons.Rounded.Translate,null,Modifier.size(19.dp),if(trans.visible)olive else cream)
                    }
                }
                Box(Modifier.width(17.dp).height(1.dp).background(cream.copy(.22f),pill))
            }
            Box(Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription=if(sizing)"收起字号" else "调节歌词字号" }
                .clickable(role=Role.Button){if(sizing)save(size.roundToInt());sizing=!sizing},
                contentAlignment=Alignment.Center) {
                Box(Modifier.size(35.dp).background(tint,CircleShape),contentAlignment=Alignment.Center){
                    if(sizing)Icon(Icons.Rounded.Check,null,Modifier.size(18.dp),olive)
                    else Row(verticalAlignment=Alignment.Bottom){
                        Text("A",color=cream,fontWeight=FontWeight.Medium,fontSize=10.sp,lineHeight=12.sp,modifier=Modifier.alignByBaseline())
                        Text("A",color=cream,fontWeight=FontWeight.SemiBold,fontSize=16.sp,lineHeight=18.sp,modifier=Modifier.alignByBaseline())
                    }
                }
            }
        }
    }
}
@Composable private fun SyncedText(lines:List<Line>,t:Transport,offset:Long,trans:Bilingual,accent:Color,font:Int,alignment:LyricAlignment) {
    val textAlign=when(alignment){
        LyricAlignment.LEFT->TextAlign.Left
        LyricAlignment.CENTER->TextAlign.Center
        LyricAlignment.RIGHT->TextAlign.Right
    }
    val timed=lines.size>1 && lines.first().time>=0
    val current by rememberUpdatedState(t)
    val active by remember(lines,offset) { derivedStateOf { if(timed) activeIndex(lines,current.position()-offset) else -1 } }
    val state=rememberLazyListState(initialFirstVisibleItemIndex=active.coerceAtLeast(0))
    var lastCentered by remember { mutableIntStateOf(-1) }
    val dragging by state.interactionSource.collectIsDraggedAsState()
    var manual by remember {mutableStateOf(false)}
    LaunchedEffect(dragging) {
        if(dragging && timed)manual=true
        else if(manual){delay(2500);manual=false}
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pad=maxHeight/2
        val center=active.coerceAtLeast(0)
        LaunchedEffect(center,manual,dragging,pad,font,maxWidth,trans.visible,trans.values[lines[center].text]) {
            if(!timed || dragging || manual) return@LaunchedEffect
            // Padding provides enough travel to centre the very first and last lines too.
            if(state.layoutInfo.visibleItemsInfo.none{it.index==center})state.scrollToItem(center)
            withFrameNanos{}
            fun distance():Float {
                val layout=state.layoutInfo
                val row=layout.visibleItemsInfo.firstOrNull{it.index==center}?:return 0f
                return row.offset+row.size/2f-(layout.viewportStartOffset+layout.viewportEndOffset)/2f
            }
            if(lastCentered>=0 && abs(center-lastCentered)==1)
                state.animateScrollBy(distance(),tween(290,easing=FastOutSlowInEasing))
            else state.scrollBy(distance())
            lastCentered=center
            withFrameNanos{}
            if(abs(distance())>1f)state.scrollBy(distance())
        }
        LazyColumn(Modifier.fillMaxSize().graphicsLayer { compositingStrategy=CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent,.12f to Color.Black,.88f to Color.Black,1f to Color.Transparent),blendMode=BlendMode.DstIn)
            },state,contentPadding=PaddingValues(vertical=if(timed)pad else 18.dp)) {
            itemsIndexed(lines) { i,line->
                val focus=active==i
                val distance=abs(i-active)
                val scale by animateFloatAsState(if(focus || !timed) 1f else if(distance==1).78f else .70f,tween(260))
                val opacity by animateFloatAsState(if(focus || !timed)1f else if(distance==1).67f else .40f,tween(240))
                val radius=when {focus||!timed||manual->0f;distance==1->1.05f;else->2.2f}
                val text=if(focus && line.words.isNotEmpty()){
                    val count=line.words.firstOrNull { it.time>t.position()-offset }?.start?:line.text.length
                    buildAnnotatedString {
                        append(line.text)
                        if(count in 1..line.text.length)addStyle(SpanStyle(color=accent),0,count)
                    }
                } else AnnotatedString(line.text)
                val sub=if(trans.visible)line.translation.ifBlank{trans.values[line.text].orEmpty()} else ""
                Column(Modifier.fillMaxWidth().then(if(timed)Modifier.clickable {
                    manual=false;t.seek((line.time+offset).coerceIn(0,t.song.duration.coerceAtLeast(0)))
                }else Modifier).heightIn(min=48.dp).padding(vertical=8.dp)
                    .graphicsLayer {scaleX=scale;scaleY=scale;alpha=opacity;transformOrigin=TransformOrigin(alignment.anchor,.5f)}
                    .then(if(radius>0f && android.os.Build.VERSION.SDK_INT>=31) Modifier.blur(radius.dp,BlurredEdgeTreatment.Unbounded) else Modifier)
                    .drawBehind {
                        if(focus && alignment!=LyricAlignment.CENTER) {
                            val bar=4.dp.toPx()
                            drawRoundRect(accent,Offset((size.width-bar)*alignment.anchor,0f),Size(bar,size.height),CornerRadius(bar))
                        }
                    }.padding(horizontal=13.dp,vertical=3.dp)) {
                    Text(text,Modifier.fillMaxWidth(),textAlign=textAlign,color=cream.copy(if(focus && line.words.isNotEmpty()) .76f else 1f),
                        fontSize=font.sp,lineHeight=(font*1.18f).sp,letterSpacing=(-font*.023f).sp,
                        fontWeight=FontWeight.Bold,style=LocalTextStyle.current.copy(shadow=
                            if(radius>0 && android.os.Build.VERSION.SDK_INT<31) Shadow(cream.copy(.55f),Offset.Zero,radius*5f) else null))
                    if(sub.isNotBlank()){
                        Gap(5)
                        Text(sub,Modifier.fillMaxWidth(),textAlign=textAlign,color=cream.copy(.88f),fontSize=(font*.55f).coerceIn(10f,28f).sp,
                            lineHeight=(font*.75f).coerceIn(14f,38f).sp)
                    }
                }
            }
        }
        if(manual)Capsule("回到当前歌词",true,mod=Modifier.align(Alignment.BottomCenter).width(164.dp)){manual=false}
    }
}
