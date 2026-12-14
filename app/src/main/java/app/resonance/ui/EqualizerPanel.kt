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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable fun EqualizerPanel(vm:Studio,prefs:Preferences) {
    var eq by remember {mutableStateOf(Eq.decode(prefs[eqKey]))}
    var selected by remember {mutableIntStateOf(0)}
    var preset by remember {mutableStateOf("")}
    val presets=prefs[presetKey].orEmpty()
    val owner=LocalLifecycleOwner.current
    val load=rememberLauncherForActivityResult(OpenDocument()) {uri->
        if(uri!=null) vm.run {
            val parsed=withContext(Dispatchers.IO){Eq.parse(vm.ctx.readTextFile(uri))}
            selected=0;eq=parsed
        }
    }
    LaunchedEffect(eq) {
        delay(70)
        vm.set(eqKey,eq.encode())
    }
    val latest by rememberUpdatedState(eq)
    DisposableEffect(Unit) {onDispose { vm.set(eqKey,latest.encode()) }}
    Toggle("均衡器与 DSP",eq.enabled){eq=eq.copy(enabled=it)}
    val b=eq.bands[selected]
    fun change(next:Band) {eq=eq.copy(enabled=true,bands=eq.bands.toMutableList().apply {set(selected,next)})}
    Choices(listOf("5","10","15","31","PEQ"),if(eq.peq) 4 else listOf(5,10,15,31).indexOf(eq.bands.size)){
        selected=0
        eq=if(it==4) eq.copy(peq=true) else eq.copy(peq=false,bands=graphic(listOf(5,10,15,31)[it]))
    }
    val curve=remember(eq,Dsp.rate){Dsp.curve(eq.floats(),Dsp.rate.takeIf {it>0}?:48000)}
    val c=colors.primary
    val grid=quiet.copy(.25f)
    var meter by remember {mutableStateOf(emptyList<Float>())}
    LaunchedEffect(vm.playing) {
        if(vm.playing) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Dsp.monitoring=true
            try { while(isActive){meter=withContext(Dispatchers.Default){Dsp.spectrum()};delay(90)} }
            finally {Dsp.monitoring=false;meter=emptyList()}
        }
    }
    val drag by rememberUpdatedState<(Offset,IntSize)->Unit> { point,size->
        val gain=((.5f-point.y/size.height)*48f).coerceIn(-24f,24f)
        val hz=(20f*1000f.pow((point.x/size.width).coerceIn(0f,1f))).coerceIn(20f,20000f)
        if(!eq.peq) selected=eq.bands.indices.minBy { abs(ln(eq.bands[it].hz/hz)) }
        val old=eq.bands[selected]
        change(old.copy(db=gain,hz=if(eq.peq) hz else old.hz))
    }
    Canvas(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=10.dp).height(140.dp)
        .background(plate,RoundedCornerShape(20.dp)).padding(12.dp)
        .pointerInput(Unit){detectDragGestures {ch,_->ch.consume();drag(ch.position,size)}}) {
        val w=size.width;val h=size.height
        meter.forEachIndexed { i,v->drawRect(c.copy(.18f),Offset(i*w/36,h*(1-v)),Size(w/44,h*v)) }
        fun x(hz:Float)=w*log10(hz/20f)/3
        fun y(db:Float)=h*(.5f-db/48).coerceIn(0f,1f)
        for(i in -1..1) drawLine(grid,Offset(0f,y(i*12f)),Offset(w,y(i*12f)),2f)
        listOf(100f,1000f,10000f).forEach {drawLine(grid,Offset(x(it),0f),Offset(x(it),h),2f)}
        drawPath(Path().apply {
            moveTo(0f,y(curve[0]))
            for(i in 1..200) lineTo(i*w/200,y(curve[i]))
        },c,style=Stroke(2.dp.toPx()))
        eq.bands.forEachIndexed { i,band->
            drawCircle(c,if(i==selected) 6.dp.toPx() else 2.5.dp.toPx(),Offset(x(band.hz),y(band.db)))
        }
    }
    Info("20 Hz        100        1k        10k        20k","±24 dB")
    Choices(eq.bands.map { if(it.hz<1000) it.hz.roundToInt().toString() else "%.1fk".format(it.hz/1000) },selected){selected=it}
    SliderSetting("增益 · ${b.hz.roundToInt()} Hz",b.db,-24f..24f){ change(b.copy(db=it)) }
    if(eq.peq) {
        Choices(filterNames,b.type){change(b.copy(type=it))}
        SliderSetting("Q",b.q,.1f..16f){change(b.copy(q=it))}
        var freq by remember(b.hz) { mutableStateOf(b.hz.toString()) }
        var gain by remember(b.db) { mutableStateOf(b.db.toString()) }
        var q by remember(b.q) {mutableStateOf(b.q.toString())}
        Row {
            Box(Modifier.weight(1f)){Field("Hz",freq){freq=it}}
            Box(Modifier.weight(1f)){Field("dB",gain){gain=it}}
            Box(Modifier.weight(1f)){Field("Q",q){q=it}}
        }
        Row(Modifier.padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            Capsule("应用",true){runCatching {change(Band(freq.toFloat(),gain.toFloat(),q.toFloat(),b.type))}.onFailure {vm.message("检查频率、增益与 Q 值")}}
            if(eq.bands.size<31) Capsule("添加"){eq=eq.copy(bands=eq.bands+Band(1000f));selected=eq.bands.lastIndex}
            if(eq.bands.size>1) Capsule("移除"){eq=eq.copy(bands=eq.bands.filterIndexed {i,_->i!=selected});selected=0}
        }
    }
    SliderSetting("前级增益 · dB",eq.pre,-24f..18f){eq=eq.copy(enabled=true,pre=it)}
    SliderSetting("声场宽度 · 0 为单声道",eq.width,0f..2f){eq=eq.copy(width=it,enabled=true)}
    SliderSetting("左右平衡",eq.pan,-1f..1f){eq=eq.copy(pan=it,enabled=true)}
    Toggle("软限幅",eq.limiter){eq=eq.copy(limiter=it)}
    Row(Modifier.padding(horizontal=20.dp)) {
        Capsule("本段归零"){change(Band(b.hz,q=b.q))}
        Gap(8);Capsule("全部重置"){selected=0;eq=Eq()}
    }
    Option(Icons.Outlined.FileOpen,"导入 AutoEQ / Equalizer APO","PK、LS、HS 等滤波器或 GraphicEQ（近似映射至 31 段）"){load.launch(arrayOf("*/*"))}
    Field("预设名称或耳机型号",preset){preset=it.replace("|","")}
    Submit("保存当前设置为预设"){ if(preset.isNotBlank()) vm.set(presetKey,presets.filterNot {it.startsWith("$preset|")}.toSet()+("$preset|"+eq.encode())) }
    presets.sorted().filter {it.substringBefore('|').contains(preset,true)}.forEach { entry->
        Option(Icons.Outlined.Headphones,entry.substringBefore('|'),"点按载入") { selected=0;eq=Eq.decode(entry.substringAfter('|')) }
    }
}
@Composable fun SliderSetting(name:String,v:Float,range:ClosedFloatingPointRange<Float>,update:(Float)->Unit) {
    Info(name,"%.2f".format(v))
    Slider(v,{update((it*100).roundToInt()/100f)},Modifier.padding(horizontal=20.dp),valueRange=range)
}
