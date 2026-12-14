package app.resonance

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.session.*
import kotlinx.coroutines.*

class MusicWidget:AppWidgetProvider() {
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        val pending=goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val last=context.dao.restore().firstOrNull()
                draw(context,last,false)
            } finally {pending.finish()}
        }
    }
    companion object {
        fun installed(c:Context):Boolean=AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c,MusicWidget::class.java)).isNotEmpty()
        fun draw(c:Context,s:Song?,playing:Boolean) {
            val manager=AppWidgetManager.getInstance(c)
            val ids=manager.getAppWidgetIds(ComponentName(c,MusicWidget::class.java))
            if(ids.isEmpty()) return
            val views=RemoteViews(c.packageName,R.layout.widget)
            views.setTextViewText(R.id.track,s?.title?:"RESONANCE")
            views.setTextViewText(R.id.artist,s?.artist?:"共鸣")
            if(!s?.art.isNullOrBlank()) {
                val b=BitmapFactory.decodeFile(s!!.art,BitmapFactory.Options().apply {inSampleSize=4})
                if(b!=null) views.setImageViewBitmap(R.id.art,b)
            } else views.setImageViewResource(R.id.art,R.drawable.mark)
            views.setImageViewResource(R.id.play,if(playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            views.setContentDescription(R.id.play,if(playing)"暂停" else "播放")
            val open=PendingIntent.getActivity(c,1,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.info,open)
            views.setOnClickPendingIntent(R.id.art,open)
            for((i,id) in listOf(R.id.prev,R.id.play,R.id.next).withIndex()) {
                val intent=Intent(c,WidgetCommand::class.java).putExtra("control",i)
                views.setOnClickPendingIntent(id,if(s==null)open else PendingIntent.getBroadcast(c,i,intent,PendingIntent.FLAG_IMMUTABLE))
            }
            manager.updateAppWidget(ids,views)
        }
    }
}

class WidgetCommand:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val result=goAsync()
        val link=MediaController.Builder(context,SessionToken(context,ComponentName(context,PlaybackService::class.java))).buildAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withTimeout(6500) {
                    while(!link.isDone) delay(30)
                    val p=link.get()
                    var tries=0
                    while(p.mediaItemCount==0 && tries++<20) delay(60)
                    if(p.mediaItemCount==0) return@withTimeout
                    when(intent.getIntExtra("control",-1)) {
                        0->p.seekToPreviousMediaItem()
                        1->if(p.isPlaying) p.pause() else {
                            if(p.playbackState==Player.STATE_IDLE)p.prepare()
                            if(p.playbackState==Player.STATE_ENDED)p.seekTo(0)
                            p.play()
                        }
                        2->p.seekToNextMediaItem()
                    }
                    delay(250)
                }
            } catch(_:Exception) { /* Disconnected session. The widget still opens the library. */ }
            finally { MediaController.releaseFuture(link);result.finish() }
        }
    }
}
