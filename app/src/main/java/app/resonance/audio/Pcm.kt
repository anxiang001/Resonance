@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.resonance

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.*

object Dsp {
    init {System.loadLibrary("resonance")}
    external fun create(rate:Int,channels:Int):Long
    external fun destroy(handle:Long)
    external fun process(handle:Long,src:ByteBuffer,start:Int,dst:ByteBuffer,bytes:Int,config:FloatArray?)
    external fun curve(config:FloatArray,rate:Int):FloatArray
    @Volatile var config=FloatArray(0)
    @Volatile var rate=0
    @Volatile var monitoring=false
    val samples=FloatArray(2048)
    @Volatile var cursor=0
    fun spectrum():List<Float> {
        val sr=rate
        if(sr<=0) return emptyList()
        val end=cursor
        val data=FloatArray(2048){ samples[(end+it) and 2047]*(.5f-.5f*cos(2f*PI.toFloat()*it/2048)) }
        return List(36) { b->
            val coeff=2*cos(2*PI*min(sr*.48,45*400.0.pow(b/35.0))/sr)
            var a=0.0;var c=0.0
            for(x in data){val y=x+coeff*a-c;c=a;a=y}
            val power=(a*a+c*c-coeff*a*c).coerceAtLeast(1e-9)
            ((10*log10(power/262144)+80)/80).coerceIn(0.0,1.0).toFloat()
        }
    }
}

class Pcm:BaseAudioProcessor() {
    private var handle=0L
    private var applied:FloatArray?=null
    override fun onConfigure(format:AudioProcessor.AudioFormat)=
        if(format.encoding==C.ENCODING_PCM_16BIT && format.channelCount in 1..8) format else AudioProcessor.AudioFormat.NOT_SET
    override fun onFlush() {
        if(handle!=0L) Dsp.destroy(handle)
        Dsp.rate=inputAudioFormat.sampleRate
        handle=Dsp.create(inputAudioFormat.sampleRate,inputAudioFormat.channelCount)
        applied=null
    }
    override fun onReset() {
        if(handle!=0L) Dsp.destroy(handle)
        handle=0;Dsp.rate=0;applied=null
    }
    override fun queueInput(input:ByteBuffer) {
        val length=input.remaining()
        if(length==0) return
        val out=replaceOutputBuffer(length)
        val params=Dsp.config
        if(handle!=0L && input.isDirect && (params.isNotEmpty() || applied?.isNotEmpty()==true)) {
            Dsp.process(handle,input,input.position(),out,length,if(params!==applied) params else null)
            out.position(length);input.position(input.limit())
        } else out.put(input)
        applied=params
        out.flip()
        if(Dsp.monitoring) {
            var i=0;var end=Dsp.cursor
            while(i+1<length) {
                Dsp.samples[end and 2047]=out.getShort(i)/32768f
                end++;i+=inputAudioFormat.channelCount*2
            }
            Dsp.cursor=end
        }
    }
}
class AudioPipeline(ctx:Context):DefaultRenderersFactory(ctx) {
    init {setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)}
    override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(Pcm())).build()
}