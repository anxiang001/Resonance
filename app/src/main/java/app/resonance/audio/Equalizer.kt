package app.resonance

import androidx.datastore.preferences.core.*
import kotlin.math.*

val eqKey=stringPreferencesKey("dsp")
val presetKey=stringSetPreferencesKey("presets")
val ffKey=booleanPreferencesKey("ff")
val filterNames=listOf("PK","LS","HS","LP","HP","BP","NO","AP")
data class Band(val hz:Float,val db:Float=0f,val q:Float=1.41f,val type:Int=0) {
    init {
        require(hz in 20f..20000f && db in -24f..24f && q in .1f..16f && type in 0..7)
    }
}
fun graphic(n:Int):List<Band> {
    val freqs=when(n) {
        5->listOf(60,230,910,3600,14000)
        10->listOf(31,63,125,250,500,1000,2000,4000,8000,16000)
        15->listOf(25,40,63,100,160,250,400,630,1000,1600,2500,4000,6300,10000,16000)
        else->listOf(20,25,31,40,50,63,80,100,125,160,200,250,315,400,500,630,800,1000,1250,1600,2000,2500,3150,4000,5000,6300,8000,10000,12500,16000,20000)
    }
    return freqs.map {Band(it.toFloat(),q=when(n){5->.67f;10->1.41f;15->2.14f;else->4.32f})}
}
data class Eq(val enabled:Boolean=false,val pre:Float=0f,val width:Float=1f,val pan:Float=0f,
    val limiter:Boolean=true,val peq:Boolean=false,val bands:List<Band> = graphic(10)) {
    init {require(pre in -24f..18f && width in 0f..2f && pan in -1f..1f && bands.size in 1..31)}
    fun floats()=floatArrayOf(pre,width,pan,if(limiter) 1f else 0f)+bands.flatMap { listOf(it.type.toFloat(),it.hz,it.db,it.q) }.toFloatArray()
    fun encode()="$enabled|$peq|"+floats().joinToString(",")
    companion object {
        fun decode(value:String?)=runCatching {
            val (ena,peq,params)=value!!.split('|')
            val x=params.split(',').map {it.toFloat()}
            Eq(ena.toBoolean(),x[0],x[1],x[2],x[3]>0,peq.toBoolean(),x.drop(4).chunked(4).map { Band(it[1],it[2],it[3],it[0].toInt()) })
        }.getOrElse {Eq()}
        fun parse(input:String):Eq {
            val number="""([-+]?\d+(?:\.\d+)?)"""
            val pre=Regex("Preamp:\\s*$number",RegexOption.IGNORE_CASE).find(input)?.groupValues?.get(1)?.toFloat()?:0f
            val pattern=Regex("""ON\s+(PK|LSC?|HSC?|LP|HP|BP|NO|AP)\s+Fc\s+$number\s+Hz(?:\s+Gain\s+$number\s+dB)?(?:\s+Q\s+$number)?""",RegexOption.IGNORE_CASE)
            val bands=pattern.findAll(input).map {
                val (type,hz,db,q)=it.destructured
                Band(hz.toFloat(),db.toFloatOrNull()?:0f,q.toFloatOrNull()?:.707f,filterNames.indexOf(type.take(2).uppercase()))
            }.toList()
            if(bands.isNotEmpty()) return Eq(true,pre,peq=true,bands=bands)
            val points=input.lineSequence().firstOrNull { it.startsWith("GraphicEQ:",true) }?.substringAfter(':')
                ?.split(';')?.filter {it.isNotBlank()}?.map { t->
                    val (x,y)=t.trim().split(Regex("""\s+"""))
                    x.toFloat() to y.toFloat()
                }?.sortedBy { it.first }?:error("无法解析 AutoEQ / Equalizer APO 配置")
            require(points.isNotEmpty())
            val out=graphic(31).map { band->
                val right=points.indexOfFirst { it.first>=band.hz }
                val gain=when(right) {
                    -1->points.last().second
                    0->points.first().second
                    else->{
                        val a=points[right-1];val b=points[right]
                        a.second+(b.second-a.second)*ln(band.hz/a.first)/ln(b.first/a.first)
                    }
                }
                band.copy(db=gain.coerceIn(-24f,24f))
            }
            return Eq(true,pre,bands=out)
        }
    }
}
