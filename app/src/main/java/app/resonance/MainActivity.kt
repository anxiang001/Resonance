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

import android.os.Bundle
import android.net.Uri
import android.content.Intent
import android.Manifest
import android.app.Activity
import android.provider.Settings
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import kotlinx.coroutines.flow.*
import java.io.File

class MainActivity:ComponentActivity() {
    private val studio by viewModels<Studio>()
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }
    private fun handle(source:Intent?) {
        if(source?.action=="app.resonance.UPDATE"){studio.navigate(3);studio.sheet=Sheet.UPDATES}
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent { ApplicationScreen(studio) }
    }
}

@Composable fun ApplicationScreen(vm:Studio) {
    val context=LocalContext.current
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val focusId by vm.focus.collectAsStateWithLifecycle()
    // Keep the rendered song until Room emits the next one. A track change is not a page change.
    val renderedSong by remember(focusId){vm.dao.song(focusId)}.collectAsStateWithLifecycle(null)
    val song=renderedSong
    val id=song?.uri.orEmpty()
    val currentStats by remember(id){vm.dao.stats(id)}.collectAsStateWithLifecycle(null)
    val stats=currentStats?.takeIf {it.uri==id}
    val t=song?.let { vm.transport(it,stats) }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val art=song?.art.orEmpty()
    val tones by produceState(Tones(),art) { value=if(art.isBlank()) Tones() else withContext(Dispatchers.Default){tones(art)} }
    val source=prefs[sourceKey]?:0
    val color=if(vm.screen>0 && prefs[albumKey]==true && art.isNotBlank()) 2 else source
    LaunchedEffect(vm.playing,vm.screen) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while(vm.playing) {
                vm.position=vm.player?.currentPosition?.coerceAtLeast(0)?:0
                if(vm.screen==2) withFrameNanos { } else delay(if(vm.screen==1) 160 else 800)
            }
        }
    }
    DisposableEffect(owner) {
        val cb=object:android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices:Array<android.media.AudioDeviceInfo>)=vm.refreshOutput()
            override fun onAudioDevicesRemoved(removedDevices:Array<android.media.AudioDeviceInfo>)=vm.refreshOutput()
        }
        val vol=object:android.database.ContentObserver(android.os.Handler(context.mainLooper)) {
            override fun onChange(selfChange:Boolean)=vm.refreshOutput()
        }
        vm.audio.registerAudioDeviceCallback(cb,null)
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI,true,vol)
        onDispose {vm.audio.unregisterAudioDeviceCallback(cb);context.contentResolver.unregisterContentObserver(vol)}
    }
    BackHandler(vm.screen!=0 || vm.tab!=1 || vm.browse!=Browse() || vm.zoom){vm.back()}
    val permission=rememberLauncherForActivityResult(RequestPermission()) {
        vm.rescanAll();if(!it)vm.message("仅扫描已授权的文件夹")
    }
    val tree=rememberLauncherForActivityResult(OpenDocumentTree()) { uri->
        if(uri!=null) vm.run {
            context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            vm.dao.watch(Root(uri.toString(),androidx.documentfile.provider.DocumentFile.fromTreeUri(context,uri)?.name?:uri.lastPathSegment.orEmpty().substringAfterLast(':').substringAfterLast('/')))
            vm.scan(uri.toString())
        }
    }
    val scan={ if(vm.allowed()) {vm.rescanAll();Unit} else permission.launch(vm.permission) }
    val folder={tree.launch(null)}
    ResonanceTheme(prefs[themeKey]?:1,if(color==2 && art.isBlank()) 0 else color,
        if(color==2) tones.hue else prefs[hueKey]?:104f,prefs[saturationKey]?:.45f,prefs[brightnessKey]?:.55f) {
        val light=!isDark && vm.screen!=2 && !vm.zoom
        SideEffect {
            val w=(context as Activity).window
            WindowCompat.getInsetsController(w,w.decorView).apply {
                isAppearanceLightStatusBars=light
                isAppearanceLightNavigationBars=light
            }
        }
        Surface(Modifier.fillMaxSize(),color=colors.background) {
            AnimatedContent(vm.screen,transitionSpec={
                if(targetState>initialState) (slideInVertically(spring(.91f,360f)){it/2}+fadeIn()) togetherWith
                    (scaleOut(targetScale=.94f)+fadeOut())
                else (fadeIn()+scaleIn(initialScale=.94f)) togetherWith (slideOutVertically{it/2}+fadeOut())
            }) { page->
                when {
                    page==1 && t!=null ->NowPlaying(t)
                    page==2 && t!=null -> {
                        key(id) {
                            val playingText by AudioState.embeddedText.collectAsStateWithLifecycle()
                            val embedded=playingText?.takeIf{it.first==id}?.second
                            val lines by produceState<List<Line>?>(null,id,stats?.lyrics,vm.lyricRevision,embedded,t.song.modified,t.song.bytes) {
                                val saved=stats?.takeIf{it.uri==id}?.lyrics
                                val ready=withContext(Dispatchers.IO){context.lyricLines(id,saved,embedded)}
                                // null is still loading. Only publish an empty list after checking the audio tags.
                                if(ready.isNotEmpty())value=ready
                                if(ready.size<2 || ready.first().time<0){
                                    val tags=context.embeddedLyrics(t.song)
                                    value=if(tags.isBlank())ready else withContext(Dispatchers.IO){context.lyricLines(id,saved,tags)}
                                }
                            }
                            LyricView(t,lines,if(prefs[lyricsKey]!=false) tones else Tones(),stats?.offset?:0,lyricFontSize(prefs[fontKey]),
                                LyricAlignment.from(prefs[lyricAlignKey]),{vm.set(lyricAlignKey,it.ordinal)}){vm.set(fontKey,it)}
                        }
                    }
                    else -> Browser(vm,t,scan,folder)
                }
            }
            if(vm.zoom && song!=null) {
                var z by remember {mutableFloatStateOf(1f)}
                var pan by remember {mutableStateOf(Offset.Zero)}
                Box(Modifier.fillMaxSize().background(Color.Black).clickable { vm.zoom=false }
                    .pointerInput(Unit){ detectTransformGestures { _,p,scale,_->
                        z=(z*scale).coerceIn(1f,5f);pan=if(z<=1f) Offset.Zero else pan+p
                    } },contentAlignment=Alignment.Center) {
                    Cover(song,Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer {
                        scaleX=z;scaleY=z;translationX=pan.x;translationY=pan.y
                    },0,true)
                }
            }
            vm.sheet?.let { Sheets(it,vm,t,scan,folder) }
        }
    }
}
