package app.resonance

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.*
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.*
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.*
import java.security.*
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit

val urlKey=stringPreferencesKey("release_url")
val publicKey=stringPreferencesKey("release_public_key")
val channelKey=stringPreferencesKey("channel")
val onLaunchKey=booleanPreferencesKey("launch_check")
val periodKey=intPreferencesKey("period")
val wifiKey=booleanPreferencesKey("wifi_only")
val notifyKey=booleanPreferencesKey("update_alert")
data class Release(val version:String,val code:Long,val size:Long,val sha:String,val cert:String,val notes:String,val mandatory:Boolean)
fun digest(value:ByteArray)=MessageDigest.getInstance("SHA-256").digest(value).joinToString(""){"%02x".format(it)}
fun secureUrl(src:String):HttpUrl=src.trim().trimEnd('/').toHttpUrl().also {
    require(it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query==null && it.fragment==null){"请填写 HTTPS 服务地址"}
}

object Updates {
    private val http=OkHttpClient.Builder().followRedirects(false).readTimeout(30,TimeUnit.SECONDS).build()
    private fun key(s:String)=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(s.trim(),Base64.DEFAULT)))
    fun validate(settings:Preferences) {
        secureUrl(settings[urlKey].orEmpty())
        key(settings[publicKey].orEmpty())
    }
    fun verify(env:JSONObject,pin:String,channel:String):Release {
        val json=Base64.decode(env.getString("payload"),Base64.DEFAULT)
        val signature=Signature.getInstance("SHA256withECDSA")
        signature.initVerify(key(pin));signature.update(json)
        require(signature.verify(Base64.decode(env.getString("signature"),Base64.DEFAULT))) {"发布签名无效"}
        val m=JSONObject(String(json,Charsets.UTF_8))
        require(m.getString("package")==BuildConfig.APPLICATION_ID && m.getString("channel")==channel)
        require(m.getInt("minSdk")<=Build.VERSION.SDK_INT) {"Android 版本过低"}
        val v=m.getString("version")
        require(v.matches(Regex("""\d+\.\d+\.\d+(?:-beta\d+)?""")))
        val hash=m.getString("sha256")
        require(hash.matches(Regex("[0-9a-f]{64}")) && m.getLong("size") in 1..268435456L)
        return Release(v,m.getLong("code"),m.getLong("size"),hash,m.getString("certificate"),m.getString("notes"),
            m.getInt("minCode")>BuildConfig.VERSION_CODE)
    }
    suspend fun check(p:Preferences)=withContext(Dispatchers.IO) {
        validate(p)
        val channel=p[channelKey]?:"stable"
        val base=secureUrl(p[urlKey]!!)
        val request=Request.Builder().url("$base".trimEnd('/')+"/api/v1/releases/latest?channel=$channel").build()
        http.newCall(request).execute().use { response->
            if(response.code==404) return@withContext null
            check(response.isSuccessful) {"更新服务 HTTP ${response.code}"}
            val data=response.peekBody(65537).bytes()
            require(data.size<=65536)
            verify(JSONObject(String(data)),p[publicKey]!!,channel).takeIf { it.code>BuildConfig.VERSION_CODE }
        }
    }
    @Suppress("DEPRECATION")
    fun verifyApk(ctx:Context,file:File,m:Release) {
        require(file.length()==m.size) {"文件长度不一致"}
        val hash=MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use {stream->
            val buf=ByteArray(65536)
            while(true) { val n=stream.read(buf); if(n<0) break;hash.update(buf,0,n) }
        }
        require(hash.digest().joinToString(""){"%02x".format(it)}==m.sha) {"文件哈希不符"}
        val pm=ctx.packageManager
        val target=pm.getPackageArchiveInfo(file.absolutePath,PackageManager.GET_SIGNING_CERTIFICATES)?:error("无法解析 APK")
        require(target.packageName==ctx.packageName && target.longVersionCode==m.code && target.versionName==m.version) {"应用或版本不符"}
        val source=pm.getPackageInfo(ctx.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
        val local=source.signingInfo!!.apkContentsSigners.single()
        require(local==target.signingInfo!!.apkContentsSigners.single() && digest(local.toByteArray())==m.cert) {"签名证书不一致"}
    }
    suspend fun download(ctx:Context,m:Release,p:Preferences,progress:(Float)->Unit)=withContext(Dispatchers.IO) {
        require(m.code>BuildConfig.VERSION_CODE)
        val cm=ctx.getSystemService(ConnectivityManager::class.java)
        fun networkCheck() {
            if(p[wifiKey]!=false) check(cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true) {"请连接 Wi-Fi"}
        }
        val dir=File(ctx.cacheDir,"verified").apply {mkdirs()}
        val output=File(dir,m.sha+".apk")
        val request=Request.Builder().url(secureUrl(p[urlKey]!!).toString().trimEnd('/')+"/api/v1/releases/${m.version}/download")
        for(attempt in 0..2) {
            val start=output.length()
            if(start==m.size) break
            networkCheck()
            try {
                http.newCall(request.header("Range","bytes=$start-").build()).execute().use { response->
                    check(response.code in listOf(200,206)) {"下载失败 HTTP ${response.code}"}
                    val partial=response.code==206
                    if(partial) require(response.header("Content-Range")?.startsWith("bytes $start-")==true)
                    var bytes=if(partial) start else 0L
                    var last=0L
                    output.outputStreamWithAppend(partial).use { file->
                        val buf=ByteArray(65536)
                        val input=response.body!!.byteStream()
                        while(true) {
                            ensureActive()
                            val n=input.read(buf)
                            if(n<0) break
                            bytes+=n
                            require(bytes<=m.size)
                            file.write(buf,0,n)
                            if(bytes-last>512000) {networkCheck();progress(bytes.toFloat()/m.size);last=bytes}
                        }
                    }
                }
                if(output.length()==m.size) break
            } catch(e:IOException) {if(attempt==2) throw e;delay(1200L shl attempt)}
        }
        check(output.length()==m.size) {"文件未下载完，可重试续传"}
        try {verifyApk(ctx,output,m)} catch(e:Exception){output.delete();throw e}
        progress(1f)
        output
    }
    private fun File.outputStreamWithAppend(append:Boolean)=FileOutputStream(this,append)
    fun install(ctx:Context,file:File) {
        if(!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+ctx.packageName)))
            return
        }
        val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",file)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
    fun schedule(ctx:Context,p:Preferences,once:Boolean=false) {
        val manager=WorkManager.getInstance(ctx)
        val network=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val hours=p[periodKey]?:0
        if(once) manager.enqueueUniqueWork("check",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(network).build())
        else if(hours==0) manager.cancelUniqueWork("updates")
        else manager.enqueueUniquePeriodicWork("updates",ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<UpdateWorker>(hours.toLong(),TimeUnit.HOURS).setConstraints(network).build())
    }
}
class UpdateWorker(ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params) {
    override suspend fun doWork():Result {
        val c=applicationContext
        val p=c.options.data.first()
        if(p[urlKey].isNullOrEmpty() || p[notifyKey]!=true) return Result.success()
        try {
            val r=Updates.check(p)?:return Result.success()
            val manager=c.getSystemService(NotificationManager::class.java)
            if(manager.areNotificationsEnabled()) {
                manager.createNotificationChannel(NotificationChannel("updates","应用更新",NotificationManager.IMPORTANCE_DEFAULT))
                val intent=PendingIntent.getActivity(c,5,Intent(c,MainActivity::class.java).setAction("app.resonance.UPDATE"),PendingIntent.FLAG_IMMUTABLE)
                manager.notify(204,Notification.Builder(c,"updates").setSmallIcon(R.drawable.mark)
                    .setContentTitle("RESONANCE "+r.version).setContentText(r.notes).setContentIntent(intent).setAutoCancel(true).build())
            }
            return Result.success()
        } catch(e:IOException){return if(runAttemptCount<3) Result.retry() else Result.failure()}
        catch(e:Exception){return Result.failure()}
    }
}
