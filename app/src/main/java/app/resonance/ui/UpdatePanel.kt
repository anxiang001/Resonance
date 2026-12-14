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
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.flow.first

@Composable fun UpdatePanel(vm:Studio,p:Preferences) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var url by remember {mutableStateOf(p[urlKey].orEmpty())}
    var pin by remember {mutableStateOf(p[publicKey].orEmpty())}
    var channel by remember {mutableStateOf(p[channelKey]?:"stable")}
    var hours by remember {mutableIntStateOf(p[periodKey]?:0)}
    var start by remember {mutableStateOf(p[onLaunchKey]==true)}
    var notice by remember {mutableStateOf(p[notifyKey]==true)}
    var wifi by remember {mutableStateOf(p[wifiKey]!=false)}
    val permission=rememberLauncherForActivityResult(RequestPermission()){notice=it}
    var result by remember(url,pin,channel) {mutableStateOf<Release?>(null)}
    var progress by remember {mutableFloatStateOf(0f)}
    var status by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    Heading("应用更新 · "+BuildConfig.VERSION_NAME)
    Empty("需要可信的 HTTPS 更新服务及独立核对过的 P-256 公钥。默认不联网检查。")
    Field("服务器地址",url){url=it}
    Field("公钥 · DER Base64",pin){pin=it}
    Choices(listOf("稳定版","测试版"),if(channel=="stable")0 else 1){channel=if(it==0)"stable" else "beta"}
    Toggle("仅 Wi-Fi 下载",wifi){wifi=it}
    Toggle("新版本通知",notice){
        if(it && android.os.Build.VERSION.SDK_INT>=33) permission.launch("android.permission.POST_NOTIFICATIONS") else notice=it
    }
    if(notice) {
        Toggle("启动时检查",start){start=it}
        Choices(listOf("关闭定期检查","每天","每周"),listOf(0,24,168).indexOf(hours)){hours=listOf(0,24,168)[it]}
    }
    if(!busy) Submit("保存并检查更新") {
        scope.launch {
            busy=true;status="正在验证…";result=null
            try {
                val updated=ctx.options.edit {
                    it[urlKey]=url.trim();it[publicKey]=pin.trim();it[channelKey]=channel
                    it[wifiKey]=wifi;it[periodKey]=if(notice)hours else 0
                    it[onLaunchKey]=notice&&start;it[notifyKey]=notice
                    Updates.validate(it)
                }
                Updates.schedule(ctx,updated)
                result=Updates.check(updated)
                status=if(result==null) "此频道暂无更高版本" else "发布签名验证通过"
            } catch(e:Exception){status="检查失败 · "+e.message} finally {busy=false}
        }
    }
    if(status.isNotEmpty()) Empty(status)
    result?.let { r->
        Heading("版本 "+r.version+if(r.mandatory)" · 当前版本已低于最低兼容版本" else "")
        Text(r.notes,Modifier.padding(horizontal=20.dp))
        if(progress>0f) LinearProgressIndicator({progress},Modifier.fillMaxWidth().padding(20.dp))
        if(!busy) Submit("下载、验证并请求安装 · ${r.size/1048576} MB") {
            scope.launch {
                busy=true
                try {
                    val apk=Updates.download(ctx,r,ctx.options.data.first()){progress=it}
                    status="验证通过。若系统要求授权，请授权后再次点按安装。"
                    Updates.install(ctx,apk)
                } catch(e:Exception){status="安装前检查失败 · "+e.message} finally {busy=false}
            }
        }
    }
    if(!busy) Option(Icons.Outlined.LinkOff,"停用并清除更新配置") {
        vm.run {
            val updated=ctx.options.edit {it.remove(urlKey);it.remove(publicKey);it.remove(periodKey);it.remove(onLaunchKey);it.remove(notifyKey)}
            Updates.schedule(ctx,updated);vm.sheet=null
        }
    }
}
