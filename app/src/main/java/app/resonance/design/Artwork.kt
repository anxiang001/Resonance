package app.resonance

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.LruCache
import kotlin.math.*

data class Tones(val blur:Bitmap?=null,val hue:Float=153f,val aux:Float=125f)
private val cache=LruCache<String,Tones>(10)
fun tones(file:String):Tones {
    cache.get(file)?.let { return it }
    val image=BitmapFactory.decodeFile(file,BitmapFactory.Options().apply { inSampleSize=4 }) ?:return Tones()
    val n=32
    val src=Bitmap.createScaledBitmap(image,n,n,true)
    val pixels=IntArray(n*n)
    src.getPixels(pixels,0,n,0,0,n,n)
    val hsv=FloatArray(3)
    val buckets=FloatArray(24)
    for(c in pixels) {
        Color.colorToHSV(c,hsv)
        buckets[(hsv[0]/15).toInt()%24]+=hsv[1]*(1-abs(hsv[2]-.5f))
    }
    val peaks=buckets.indices.sortedByDescending { buckets[it] }
    val main=if(buckets[peaks.first()]<8) 94f else peaks.first()*15f+7
    val aux=peaks.firstOrNull { abs(it-peaks.first()) in 3..21 && buckets[it]>10 }?.let { it*15f+7 } ?: (main+329)%360
    // Separable Gaussian filter on the thumbnail. Only cache the small result.
    val kernel=FloatArray(15){exp(-(it-7f).pow(2)/20)}
    val sum=kernel.sum()
    fun pass(input:IntArray)=IntArray(n*n) { i->
        val x=i/n;val y=i%n
        var r=0f;var g=0f;var b=0f
        for(k in kernel.indices) {
            val c=input[y*n+(x+k-7).coerceIn(0,n-1)]
            r+=Color.red(c)*kernel[k];g+=Color.green(c)*kernel[k];b+=Color.blue(c)*kernel[k]
        }
        Color.rgb((r/sum).toInt(),(g/sum).toInt(),(b/sum).toInt())
    }
    return Tones(Bitmap.createBitmap(pass(pass(pixels)),n,n,Bitmap.Config.ARGB_8888),main,aux).also {cache.put(file,it)}
}