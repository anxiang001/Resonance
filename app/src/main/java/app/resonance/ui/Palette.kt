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
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey

val saturationKey=floatPreferencesKey("color_sat")
val brightnessKey=floatPreferencesKey("color_value")
private data class Tint(val title:String,val h:Float,val s:Float,val v:Float)
private val tints=listOf(Tint("薄荷青",164f,.61f,.57f),Tint("海盐蓝",204f,.58f,.70f),Tint("紫藤花",264f,.39f,.74f),
    Tint("桃花粉",340f,.46f,.77f),Tint("橙花蜜",28f,.72f,.82f),Tint("青竹绿",91f,.55f,.56f))

@Composable fun PalettePicker(vm:Studio,prefs:Preferences) {
    val enabled=prefs[sourceKey]==3
    var hue by remember(prefs[hueKey]){mutableFloatStateOf(prefs[hueKey]?:104f)}
    var sat by remember(prefs[saturationKey]){mutableFloatStateOf(prefs[saturationKey]?:.45f)}
    var value by remember(prefs[brightnessKey]){mutableFloatStateOf(prefs[brightnessKey]?:.55f)}
    fun save(){
        val h=hue;val s=sat;val v=value
        vm.run { vm.ctx.options.edit {it[sourceKey]=3;it[hueKey]=h;it[saturationKey]=s;it[brightnessKey]=v} }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        tints.chunked(3).forEach { line->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                line.forEach { tint->
                    val active=enabled && hue==tint.h && sat==tint.s && value==tint.v
                    val swatch=Color.hsv(tint.h,tint.s,tint.v)
                    Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(17.dp))
                        .background(swatch.copy(.13f)).then(if(active)Modifier.border(1.5.dp,swatch,RoundedCornerShape(17.dp)) else Modifier)
                        .clickable { hue=tint.h;sat=tint.s;value=tint.v;save() },
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                        Box(Modifier.size(17.dp).background(swatch,CircleShape))
                        Gap(6);Label(tint.title,13)
                    }
                }
            }
        }
        if(enabled){
            val tint=Color.hsv(hue,sat,value)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Label("调色盘",17,FontWeight.Bold,modifier=Modifier.weight(1f))
                Box(Modifier.size(22.dp).background(tint,CircleShape))
                Gap(8);Label("#%06X".format(tint.toArgb() and 0xffffff),14)
            }
            fun pick(pos:Offset,w:Int,h:Int){ sat=(pos.x/w).coerceIn(0f,1f);value=(1-pos.y/h).coerceIn(0f,1f) }
            Canvas(Modifier.fillMaxWidth().height(144.dp).clip(RoundedCornerShape(18.dp))
                .semantics {contentDescription="拖动选择饱和度和亮度"}
                .pointerInput(Unit){detectTapGestures{pick(it,size.width,size.height);save()}}
                .pointerInput(Unit){detectDragGestures(onDragEnd={save()},onDragCancel={save()}){change,_->
                    change.consume();pick(change.position,size.width,size.height)
                }}){
                drawRect(Brush.horizontalGradient(listOf(Color.White,Color.hsv(hue,1f,1f))))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color.Black)))
                val pos=Offset(size.width*sat,size.height*(1-value))
                drawCircle(Color.Black.copy(.42f),10.dp.toPx(),pos,style=Stroke(4.dp.toPx()))
                drawCircle(Color.White,10.dp.toPx(),pos,style=Stroke(2.dp.toPx()))
            }
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
                Box(Modifier.padding(horizontal=10.dp).fillMaxWidth().height(12.dp).background(
                    Brush.horizontalGradient((0..12).map{Color.hsv(it*30f,.72f,.95f)}),pill))
                Slider(hue,{hue=it},Modifier.semantics{contentDescription="色相"},valueRange=0f..359f,
                    onValueChangeFinished={save()},colors=SliderDefaults.colors(thumbColor=tint,
                        activeTrackColor=Color.Transparent,inactiveTrackColor=Color.Transparent))
            }
        }
    }
}
