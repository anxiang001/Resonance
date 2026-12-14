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
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.datastore.preferences.core.*

val syncAddress=stringPreferencesKey("sync_address")
@Composable fun BackupPanel(vm:Studio,p:Preferences) {
    var address by remember {mutableStateOf(p[syncAddress].orEmpty())}
    var token by remember {mutableStateOf("")}
    var password by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    var status by remember {mutableStateOf("")}
    fun task(block:suspend ()->String) {
        if(!busy) vm.run {
            busy=true
            try {status=block();vm.message(status)}
            finally {busy=false}
        }
    }
    val write=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")){ uri->
        uri?.let {task { Archive.local(vm.ctx,it,password,true) }}
    }
    val read=rememberLauncherForActivityResult(OpenDocument()){uri->
        uri?.let {task {Archive.local(vm.ctx,it,password,false)}}
    }
    Heading("加密备份")
    Empty("包含歌单、收藏、历史、歌词、编辑信息、主题与均衡器。不含音乐和封面。恢复会合并记录并应用备份的主题与 EQ。")
    Secret("备份口令 · 至少 12 个字符",password){password=it}
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(status.isNotBlank()) Empty(status)
    Row(Modifier.padding(horizontal=20.dp)) {
        Capsule("导出",true){if(password.length>=12)write.launch("Resonance.res") else vm.message("请先设置至少 12 个字符的口令")}
        Gap(8);Capsule("导入并合并"){read.launch(arrayOf("*/*"))}
    }
    Heading("私有服务器")
    Empty("仅手动传输上述加密副本。记住服务器地址，口令与令牌关闭后不保存。")
    Field("私有 HTTPS 服务器",address){address=it}
    Secret("同步令牌",token){token=it}
    Row(Modifier.padding(horizontal=20.dp)) {
        listOf("下载并合并","上传副本").forEachIndexed {i,title->
            Capsule(title,i==0) {task {
                require(password.length>=12 && token.isNotBlank())
                val result=Archive.sync(vm.ctx,address,token,password,i==1)
                vm.set(syncAddress,address)
                result
            }}
            Gap(7)
        }
    }
}
@Composable private fun Secret(label:String,value:String,set:(String)->Unit) {
    OutlinedTextField(value,set,Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=6.dp),
        label={Text(label)},singleLine=true,visualTransformation=PasswordVisualTransformation(),shape=RoundedCornerShape(16.dp))
}
