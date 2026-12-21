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

import androidx.compose.ui.graphics.luminance
import coil.compose.AsyncImage
import java.io.File

val colors @Composable get() = MaterialTheme.colorScheme
val ink @Composable get() = colors.onSurface
val quiet @Composable get() = colors.onSurfaceVariant
val plate @Composable get() = colors.surfaceContainer
val mint @Composable get() = colors.primaryContainer
val sage @Composable get() = colors.secondary
val isDark @Composable get() = colors.background.luminance() < .35f
val lime = Color(0xffe6f5b6)
val cream = Color(0xffffffe9)
val olive = Color(0xff354c29)
val frost = Color.White.copy(.125f)
val pill = RoundedCornerShape(50)
val cn @Composable get() = LocalConfiguration.current.locales[0].language == "zh"
@Composable fun tr(zh: String, en: String) = if (cn) zh else en
private val light = lightColorScheme(
    background=Color(0xfff7f3ec), surface=Color(0xfff7f3ec), onBackground=Color(0xff191b16),
    onSurface=Color(0xff161713), onSurfaceVariant=Color(0xff585a53),
    surfaceContainer=Color(0xffeeeae1), surfaceContainerHigh=Color(0xffe9e5db),
    surfaceContainerLow=Color(0xfff2eee6), surfaceVariant=Color(0xffe8e5db),
    primary=Color(0xff415e35), onPrimary=Color.White, primaryContainer=Color(0xffdfe6cb),
    onPrimaryContainer=Color(0xff29461f), secondary=Color(0xff7c936b), onSecondary=Color.White,
    secondaryContainer=Color(0xfff5e2a3), onSecondaryContainer=Color(0xff342b08),
    tertiary=Color(0xff674f69), tertiaryContainer=Color(0xffe9dfed), onTertiaryContainer=Color(0xff312537),
    outline=Color(0xff73766b), outlineVariant=Color(0xffdcddd3), surfaceTint=Color.Transparent)
private val dark = darkColorScheme(
    background=Color(0xff131914),surface=Color(0xff131914),onBackground=Color(0xfff4f2e7),
    onSurface=Color(0xfff4f2e7),onSurfaceVariant=Color(0xffc0c6ba),
    surfaceContainer=Color(0xff252c25),surfaceContainerHigh=Color(0xff30372f),surfaceContainerLow=Color(0xff202720),
    surfaceVariant=Color(0xff343a32),primary=Color(0xffc1dcb2),onPrimary=Color(0xff23391a),
    primaryContainer=Color(0xff384933),onPrimaryContainer=Color(0xffdfefcb),
    secondary=Color(0xffa6c298),onSecondary=Color(0xff1b3217),secondaryContainer=Color(0xff564a25),
    onSecondaryContainer=Color(0xfffae9a8),tertiary=Color(0xffe6c4ed),
    tertiaryContainer=Color(0xff423645),onTertiaryContainer=Color(0xffe9dfed),
    outlineVariant=Color(0xff41473f),surfaceTint=Color.Transparent)

@Composable fun ResonanceTheme(mode:Int=1, source:Int=0, hue:Float=102f, saturation:Float=.45f, brightness:Float=.55f, content:@Composable ()->Unit) {
    val night = mode>=2 || (mode==0 && isSystemInDarkTheme())
    val ctx=LocalContext.current
    val base=if(night) dark else light
    val palette=when {
        source==1 && android.os.Build.VERSION.SDK_INT>=31 ->
            if(night) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        source>=2 -> {
            val h=(hue%360+360)%360
            val s=if(source==2).45f else saturation
            val raw=Color.hsv(h,s,if(source==2).55f else brightness)
            val accent=when {
                night && raw.luminance()<.38f -> lerp(raw,Color.White,.65f)
                !night && raw.luminance()>.16f -> lerp(raw,Color.Black,.58f)
                else -> raw
            }
            fun tone(angle:Float,amount:Float,l:Float,d:Float)=Color.hsl((h+angle)%360,(s*amount).coerceAtMost(1f),if(night)d else l)
            base.copy(primary=accent,secondary=raw,onSecondary=if(raw.luminance()>.18f)Color.Black else Color.White,
                primaryContainer=tone(0f,.78f,.87f,.23f),onPrimaryContainer=tone(0f,.78f,.17f,.91f),
                secondaryContainer=tone(52f,1.1f,.86f,.24f),onSecondaryContainer=tone(52f,.88f,.16f,.92f),
                tertiaryContainer=tone(322f,.7f,.9f,.23f),onTertiaryContainer=tone(322f,.72f,.16f,.92f),
                background=tone(0f,.44f,.973f,.092f),surfaceContainer=tone(0f,.46f,.931f,.158f),
                surfaceContainerHigh=tone(0f,.48f,.9f,.2f),surfaceContainerLow=tone(0f,.4f,.95f,.125f),
                surfaceVariant=tone(0f,.4f,.91f,.21f))
        }
        else -> base
    }
    val bg by animateColorAsState(if(mode==3) Color.Black else palette.background,tween(450))
    val p by animateColorAsState(palette.primary,tween(550))
    val pc by animateColorAsState(palette.primaryContainer,tween(550))
    val accent by animateColorAsState(palette.secondary,tween(550))
    MaterialTheme(colorScheme=palette.copy(background=bg,surface=bg,primary=p,primaryContainer=pc,secondary=accent),
        content=content)
}

object Stone:Shape {
    override fun createOutline(size:Size,layoutDirection:LayoutDirection,density:Density):Outline {
        val w=size.width; val h=size.height
        return Outline.Generic(Path().apply {
            moveTo(.53f*w,.02f*h)
            cubicTo(.84f*w,-.06f*h,.93f*w,.19f*h,.987f*w,.48f*h)
            cubicTo(1.05f*w,.77f*h,.83f*w,1.06f*h,.51f*w,.989f*h)
            cubicTo(.22f*w,.94f*h,-.08f*w,.86f*h,.025f*w,.52f*h)
            cubicTo(.08f*w,.34f*h,.32f*w,.075f*h,.53f*w,.02f*h)
            close()
        })
    }
}
fun Modifier.stoneWash(tint:Color, large:Boolean=false)=drawBehind {
    val w=size.width
    fun petal(x:Float,y:Float,scale:Float,angle:Float) {
        val shape=Stone.createOutline(Size(w*scale,w*scale*.62f), layoutDirection,this)
        drawContext.canvas.save()
        drawContext.canvas.translate(w*x,w*y)
        drawContext.canvas.rotate(angle)
        drawOutline(shape,tint)
        drawContext.canvas.restore()
    }
    petal(.30f,-.025f,.53f,-23f)
    if(large) petal(.16f,.20f,.99f,25f)
}

@Composable fun Label(s:String, sp:Int=15, bold:FontWeight=FontWeight.Normal,
    color:Color=ink, modifier:Modifier=Modifier, lines:Int=1, center:Boolean=false) {
    Text(s,modifier,color=color,fontSize=sp.sp,fontWeight=bold,letterSpacing=(-sp*.023f).sp,
        lineHeight=(sp*1.23f).sp,maxLines=lines,overflow=TextOverflow.Ellipsis,
        textAlign=if(center) TextAlign.Center else TextAlign.Start)
}
@Composable fun Gap(dp:Int) = Spacer(Modifier.size(dp.dp))

@Composable fun Cover(song:Song,modifier:Modifier,r:Int=14,fit:Boolean=false) {
    Box(modifier.clip(RoundedCornerShape(r.dp)).background(mint),contentAlignment=Alignment.Center) {
        Icon(Icons.Rounded.MusicNote,null,Modifier.fillMaxSize(.45f),colors.primary)
        if(song.art.isNotBlank()) AsyncImage(File(song.art),null,Modifier.fillMaxSize(),
            contentScale=if(fit) ContentScale.Fit else ContentScale.Crop)
    }
}
@Composable fun Key(icon:ImageVector, name:String, bg:Color=Color.Transparent, fg:Color=ink,
    d:Int=48, glyph:Int=24, shape:Shape=CircleShape, tilt:Float=0f, tap:()->Unit) {
    val interaction=remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed) .88f else 1f,spring(.67f,580f))
    val haptic=LocalHapticFeedback.current
    Box(Modifier.size(max(48,d).dp).clickable(interaction,null,role=Role.Button) {
        if(d>=54) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        tap()
    },contentAlignment=Alignment.Center) {
        Box(Modifier.size(d.dp).graphicsLayer {
            rotationZ=tilt;scaleX=scale;scaleY=scale*scale
        }.background(if(pressed) androidx.compose.ui.graphics.lerp(bg,fg,.16f) else bg,shape))
        Icon(icon,name,Modifier.size(glyph.dp).scale(scale),tint=fg)
    }
}
@Composable fun Capsule(text:String,on:Boolean=false,icon:ImageVector?=null,mod:Modifier=Modifier,
    strong:Boolean=false,click:()->Unit) {
    val bg by animateColorAsState(if(!on) plate else if(strong) colors.primary else mint)
    val fg=if(!on) ink else if(strong) colors.onPrimary else colors.onPrimaryContainer
    Box(mod.heightIn(min=48.dp).clip(pill).clickable(role=Role.Button,onClick=click)
        .semantics { selected=on },contentAlignment=Alignment.Center) {
        Row(Modifier.then(if(mod!=Modifier) Modifier.fillMaxWidth() else Modifier)
            .background(bg,pill).padding(horizontal=if(icon==null) 16.dp else 8.dp,vertical=9.dp),
            horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
            if(icon!=null) { Icon(icon,null,Modifier.size(18.dp),fg);Gap(6) }
            Label(text,if(icon==null) 14 else 13,if(on) FontWeight.Medium else FontWeight.Normal,fg)
        }
    }
}
