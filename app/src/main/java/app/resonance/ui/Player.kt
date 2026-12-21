package app.resonance

import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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

@Composable fun Wave(t:Transport, immersive:Boolean=false, accent:Color=lime) {
    var preview by remember(t.song.uri) { mutableStateOf<Long?>(null) }
    val duration=t.song.duration.coerceAtLeast(1)
    val elapsed=(preview?:t.position()).coerceIn(0,duration)
    val frac=elapsed.toFloat()/duration
    val front=if(immersive) accent else if(isDark) sage else colors.primary
    val thumb=if(immersive) accent else sage
    val track=if(immersive) cream.copy(.32f) else ink.copy(.13f)
    val phase=remember { Animatable(0f) }
    val amplitude by animateFloatAsState(if(t.playing) 1f else .4f,tween(420))
    LaunchedEffect(t.playing) {
        if(t.playing) {
            phase.animateTo(phase.value+1f,infiniteRepeatable(tween(3700,easing=LinearEasing)))
        }
    }
    Column(Modifier.fillMaxWidth().semantics {
        contentDescription="进度 "+clock(elapsed)
        progressBarRangeInfo=ProgressBarRangeInfo(frac,0f..1f)
        setProgress { t.seek((duration*it.coerceIn(0f,1f)).toLong());true }
    }.pointerInput(duration,t.song.uri) {
        awaitEachGesture {
            val down=awaitFirstDown()
            fun at(x:Float)=((x-8.dp.toPx())/(size.width-16.dp.toPx())).coerceIn(0f,1f)
            down.consume()
            preview=(at(down.position.x)*duration).toLong()
            try {
                drag(down.id) { it.consume();preview=(at(it.position.x)*duration).toLong() }
                preview?.let(t.seek)
            } finally { preview=null }
        }
    }) {
        Canvas(Modifier.fillMaxWidth().height(32.dp).padding(horizontal=8.dp)) {
            val x=size.width*frac;val mid=size.height*.58f;val sw=4.5.dp.toPx()
            drawLine(track,Offset(x,mid),Offset(size.width,mid),sw,StrokeCap.Round)
            val path=Path()
            val angle=phase.value*2*PI
            val wave=54.dp.toPx()
            val steps=max(1,(x/1.5.dp.toPx()).roundToInt())
            for(i in 0..steps) {
                val at=x*i/steps
                val y=mid+sin(at*2*PI/wave-angle).toFloat()*3.8.dp.toPx()*amplitude*min(1f,(x-at)/12.dp.toPx())
                if(i==0) path.moveTo(at,y) else path.lineTo(at,y)
            }
            drawPath(path,front,style=Stroke(sw,cap=StrokeCap.Round))
            drawCircle(thumb,if(preview!=null) 10.dp.toPx() else 8.dp.toPx(),Offset(x,mid))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            val fg=if(immersive) cream else quiet
            Label(clock(elapsed),13,color=fg);Label(clock(duration),13,color=fg)
        }
    }
}
private val PlayMode.icon get()=when(this){
    PlayMode.RANDOM->Icons.Rounded.Shuffle
    PlayMode.SINGLE->Icons.Rounded.RepeatOne
    PlayMode.LOOP->Icons.Rounded.Repeat
}
@Composable fun Controls(t:Transport, immersion:Boolean=false,accent:Color=lime) {
    val fg=if(immersion) cream else ink
    val small=if(immersion) frost else mint
    val container=if(immersion) frost else colors.secondaryContainer
    val prevFg=if(immersion) cream else colors.onSecondaryContainer
    val tiny=LocalConfiguration.current.screenWidthDp<360 || LocalConfiguration.current.screenHeightDp<450
    val prevShape=if(immersion) CircleShape else Stone
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
        if(immersion) Key(t.playMode.icon,"切换播放模式，当前"+t.playMode.title,frost,cream){ t.action(Action.MODE) }
        Key(Icons.Rounded.SkipPrevious,"上一首",container,prevFg,if(tiny)48 else 54,27,prevShape,if(immersion) 0f else 17f) { t.action(Action.PREV) }
        if(!immersion) Key(Icons.Rounded.Replay10,"后退 10 秒",small,fg,48) { t.action(Action.REWIND) }
        Key(if(t.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(t.playing) "暂停" else "播放",
            if(immersion) accent else sage,if(immersion) olive else colors.onSecondary,if(tiny)64 else 76,36,Stone,if(t.playing) 0f else 18f) { t.action(Action.PLAY) }
        if(!immersion) Key(Icons.Rounded.Forward10,"前进 10 秒",small,fg,48) { t.action(Action.FORWARD) }
        Key(Icons.Rounded.SkipNext,"下一首",container,prevFg,if(tiny)48 else 54,27,prevShape,if(immersion) 0f else -100f) { t.action(Action.NEXT) }
        if(immersion) Key(Icons.Rounded.GraphicEq,"均衡器",frost,cream){ t.action(Action.EQ) }
    }
}
@Composable fun PlayerActions(t:Transport) {
    BoxWithConstraints {
        val compact=maxWidth<304.dp || LocalDensity.current.fontScale>1.18f
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(Action.MODE,t.playMode.icon,tr(t.playMode.title,t.playMode.english)),
                Triple(Action.LYRICS,Icons.AutoMirrored.Rounded.QueueMusic,tr("歌词","Lyrics")),
                Triple(Action.EQ,Icons.Rounded.GraphicEq,tr("均衡器","EQ"))
            ).forEach { (a,icon,label)->
                val on=a==Action.LYRICS
                if(compact) Box(Modifier.weight(1f).height(48.dp).clip(pill).background(if(on)mint else plate)
                    .semantics {selected=on}.clickable { t.action(a) },contentAlignment=Alignment.Center) {
                    Icon(icon,label,tint=if(on) colors.primary else ink)
                } else Capsule(label,on,icon,Modifier.weight(1f)){t.action(a)}
            }
        }
    }
}
@Composable fun PlayerRoutes(t:Transport) {
    val compact=LocalDensity.current.fontScale>1.2f || LocalConfiguration.current.screenWidthDp<350
    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        RoutePill(Icons.Outlined.Speaker,t.route,t.volume.toString()+(if(compact) "%" else tr("% 系统","% System"))) {t.action(Action.OUTPUT)}
        RoutePill(Icons.AutoMirrored.Rounded.QueueMusic,tr("播放队列","Queue"),"${t.index} / ${t.count}") {t.action(Action.QUEUE)}
    }
}
@Composable fun WidePlayer(t:Transport) {
    val s=t.song
    Row(Modifier.widthIn(max=1050.dp).fillMaxSize().padding(horizontal=16.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)) {
        BoxWithConstraints(Modifier.weight(.92f).fillMaxHeight(),contentAlignment=Alignment.Center) {
            val side=minOf(maxWidth,maxHeight-12.dp)
            Cover(s,Modifier.size(side).clickable {t.action(Action.ZOOM)},32)
            Box(Modifier.align(Alignment.TopStart).padding(6.dp)) {
                Key(Icons.AutoMirrored.Rounded.ArrowBack,"返回",plate,d=40){t.action(Action.BACK)}
            }
        }
        Column(Modifier.weight(1.08f).verticalScroll(rememberScrollState()).padding(vertical=6.dp),
            verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable {t.action(Action.INFO)}) {
                    PlayerLine(30.sp){Label(s.title,20,FontWeight.Bold)}
                    PlayerLine(20.sp){Label(s.artist+"  ·  "+s.quality,13,color=quiet)}
                }
                Key(if(t.favorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,"收藏"){t.action(Action.FAVORITE)}
                Key(Icons.Rounded.MoreVert,"更多"){t.action(Action.MORE)}
            }
            Wave(t);Controls(t);PlayerActions(t);PlayerRoutes(t)
        }
    }
}
// Fallback fonts (notably CJK and Latin) have different line metrics. Reserve
// the same scaled line box so changing metadata never repositions the controls.
@Composable private fun PlayerLine(height:TextUnit,content:@Composable ()->Unit) {
    Box(Modifier.height(with(LocalDensity.current){height.toDp()}),contentAlignment=Alignment.Center) { content() }
}

@Composable fun NowPlaying(t:Transport) {
    val s=t.song
    BoxWithConstraints(Modifier.fillMaxSize().stoneWash(mint.copy(.58f),true).safeDrawingPadding(),contentAlignment=Alignment.TopCenter) {
        if(maxWidth>=570.dp && maxWidth>maxHeight) {
            WidePlayer(t)
            return@BoxWithConstraints
        }
        val side=minOf(maxWidth*.705f,(maxHeight-395.dp).coerceAtLeast(214.dp),392.dp)
        Column(Modifier.widthIn(max=550.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .heightIn(min=maxHeight).padding(horizontal=18.dp,vertical=18.dp),
            verticalArrangement=Arrangement.SpaceBetween,horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth()) {
                Key(Icons.AutoMirrored.Rounded.ArrowBack,"返回",plate,d=40){t.action(Action.BACK)}
                Spacer(Modifier.weight(1f))
                Key(if(t.favorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,"收藏",fg=if(t.favorite) colors.primary else ink){t.action(Action.FAVORITE)}
                Key(Icons.Rounded.MoreVert,"更多"){t.action(Action.MORE)}
            }
            Gap(4)
            Crossfade(s,animationSpec=tween(420)) {
                Cover(it,Modifier.size(side).clip(RoundedCornerShape(42.dp)).clickable { t.action(Action.ZOOM) }.semantics { contentDescription="查看封面" },42)
            }
            Gap(6)
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                PlayerLine(40.sp) {
                    Text(s.title,Modifier.basicMarquee(iterations=Int.MAX_VALUE),color=ink,
                        fontSize=27.sp,lineHeight=34.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.62).sp,
                        textAlign=TextAlign.Center,maxLines=1,softWrap=false)
                }
                Gap(3)
                PlayerLine(26.sp){Label(s.artist,17,color=quiet)}
                Box(Modifier.heightIn(min=48.dp).clip(pill).clickable { t.action(Action.INFO) },contentAlignment=Alignment.Center) {
                    Row(Modifier.background(mint,pill).padding(horizontal=13.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(if(s.lossless) Icons.Rounded.Hd else Icons.Rounded.GraphicEq,null,Modifier.size(16.dp),colors.primary)
                        Gap(5);Label(s.quality,11,FontWeight.Bold,colors.primary)
                    }
                }
            }
            Wave(t)
            Gap(4)
            Controls(t)
            Gap(6)
            PlayerActions(t)
            Gap(18)
            PlayerRoutes(t)
            Gap(4)
        }
    }
}
@Composable fun RowScope.RoutePill(icon:ImageVector,top:String,bottom:String,click:()->Unit) {
    val compact=LocalDensity.current.fontScale>1.2f || LocalConfiguration.current.screenWidthDp<350
    Row(Modifier.weight(1f).clip(pill).background(mint.copy(.77f)).clickable(onClick=click)
        .heightIn(min=56.dp).padding(horizontal=12.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
        if(!compact){Icon(icon,null,tint=colors.primary);Gap(10)}
        Column(Modifier.weight(1f)) {
            Label(top,13,FontWeight.Medium,lines=2);Label(bottom,12,color=quiet,lines=2)
        }
        Icon(Icons.Rounded.ChevronRight,null,Modifier.size(19.dp),colors.primary)
    }
}
