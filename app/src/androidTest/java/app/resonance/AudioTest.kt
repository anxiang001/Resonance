@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.resonance

import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.*
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.room.Room
import android.util.Log
import java.nio.*
import java.util.concurrent.*
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*

class AudioTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val context=runner.targetContext
    private fun block(n:Int)=ByteBuffer.allocateDirect(n*2).order(ByteOrder.nativeOrder())
    @Test fun peakingAndCeiling() {
        val n=48000
        val input=block(n)
        val output=block(n)
        for(i in 0 until n) input.putShort((sin(i*PI/24)*4000).roundToInt().toShort())
        val eq=Eq(true,limiter=false,bands=listOf(Band(1000f,6f,1f)))
        val handle=Dsp.create(48000,1)
        try {
            Dsp.process(handle,input,0,output,2*n,eq.floats())
            fun energy(b:ByteBuffer)=(24000 until n).sumOf { b.getShort(2*it).toDouble().pow(2) }
            val db=10*log10(energy(output)/energy(input))
            assertEquals(6.0,db,.04)
            val bypass=block(n)
            Dsp.process(handle,input,0,bypass,2*n,floatArrayOf())
            assertEquals(energy(input),energy(bypass),0.1)
            Dsp.process(handle,input,0,output,2*n,eq.copy(pre=18f,limiter=true).floats())
            val peak=(24000 until n).maxOf { abs(output.getShort(it*2).toInt()) }
            Log.i("ResonanceQA","EQ 1kHz gain=$db dB, limited peak=$peak")
            assertTrue(peak in 30000..32700)
        } finally {Dsp.destroy(handle)}
    }
    @Test fun tenThousandSongs()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,LibraryDb::class.java).build()
        try {
            val dao=db.library()
            val before=System.nanoTime()
            repeat(20){k->dao.add(List(500){i->val j=500*k+i;Song("$j","Song $j","Artist ${j%80}",3000,added=j.toLong())})}
            val middle=System.nanoTime()
            assertEquals(100,dao.page(Browse().sql()).first().size)
            assertEquals(1,dao.page(Browse(text="Song 9999").sql()).first().size)
            assertEquals(80,dao.groups(groupsFor(3)).first().size)
            val end=System.nanoTime()
            Log.i("ResonanceQA","10000 rows ${(middle-before)/1000000} ms; page+search+groups ${(end-middle)/1000000} ms")
            dao.create(Playlist("A"));dao.link(Entry("A","99"))
            assertEquals("99",dao.page(Browse(4,"A").sql()).first().single().uri)
            dao.ensure(Stats("99"));dao.flip("99")
            assertTrue(dao.stats("99").first()!!.favorite)
        } finally {db.close()}
    }
    @Test fun embeddedTimelineBeforePlayback()=runBlocking {
        val dir=java.io.File(context.cacheDir,"verified").apply{mkdirs()}
        val audio=java.io.File.createTempFile("timed-", ".flac",dir)
        try {
            runner.context.assets.open("timed.flac").use{input->audio.outputStream().use{input.copyTo(it)}}
            val uri=androidx.core.content.FileProvider.getUriForFile(context,"app.resonance.files",audio).toString()
            val song=Song(uri,"Fixture","Test",6000,modified=audio.lastModified(),bytes=audio.length())
            val timed=context.embeddedLyrics(song)
            val lines=context.lyricLines(uri,"One\nTwo\nThree",timed)
            assertEquals(listOf(0L,2000L,4000L),lines.map{it.time})
            assertEquals("Two",lines[activeIndex(lines,2500)].text)
            assertEquals(timed,context.embeddedLyrics(song))
        } finally { audio.delete() }
        Unit
    }
    @Test fun fixturePlayback() {
        val songs=runBlocking {
            Scanner.scan(context,Scanner.MEDIA,0,"") {}
            context.dao.page(Browse().sql()).first()
        }
        // Test device only. Use scripts/fixtures.ps1 and an empty emulator before invoking.
        val fixtures=songs.filter { it.title.startsWith("Signal") || it.artist in listOf("Resonance","Livia","Kairo","Elen") }
        assertEquals(8,fixtures.size)
        var errors=0
        val ff=runCatching {Class.forName("androidx.media3.decoder.ffmpeg.FfmpegLibrary")}.isSuccess
        for((i,s) in fixtures.withIndex()) {
            val latch=CountDownLatch(1)
            var decoder="PCM"
            lateinit var player:ExoPlayer
            Dsp.monitoring=true
            val cursor=Dsp.cursor
            Dsp.config=if(i%2==1) Eq(true,pre=-3f,bands=graphic(5)).floats() else floatArrayOf()
            runner.runOnMainSync {
                val factory=AudioPipeline(context)
                if(ff && i==0) factory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                player=ExoPlayer.Builder(context,factory).build()
                player.addAnalyticsListener(object:AnalyticsListener {
                    override fun onAudioDecoderInitialized(eventTime:AnalyticsListener.EventTime,decoderName:String,
                        initializedTimestampMs:Long,initializationDurationMs:Long) {decoder=decoderName}
                })
                player.addListener(object:Player.Listener {
                    override fun onIsPlayingChanged(isPlaying:Boolean){ if(isPlaying) latch.countDown() }
                    override fun onPlayerError(error:PlaybackException){ latch.countDown() }
                })
                player.setMediaItem(s.item());player.prepare();player.play()
            }
            latch.await(5,TimeUnit.SECONDS)
            Thread.sleep(750)
            runner.runOnMainSync {
                Log.i("ResonanceQA","${s.title} ${s.codec} decoder=$decoder ms=${player.currentPosition} pcmFrames=${Dsp.cursor-cursor} error=${player.playerError}")
                if(!player.isPlaying || player.currentPosition<=100 || cursor==Dsp.cursor) errors++
                player.pause();player.release()
            }
            Dsp.monitoring=false
        }
        assertEquals(0,errors)
    }
}
