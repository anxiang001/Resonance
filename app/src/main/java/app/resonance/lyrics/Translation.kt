package app.resonance

import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.*
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> Task<T>.awaitResult():T=suspendCancellableCoroutine { c->
    addOnSuccessListener { if(c.isActive)c.resume(it) }
    addOnFailureListener { if(c.isActive)c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

internal class Bilingual(lines:List<Line>) {
    val hasTranslation=lines.any { it.translation.isNotBlank() }
    var visible by mutableStateOf(hasTranslation)
    var choose by mutableStateOf(false)
    var machine by mutableStateOf(false)
    var working by mutableStateOf(false)
    var status by mutableStateOf("")
    var values by mutableStateOf<Map<String,String>>(emptyMap())
    var job:Job?=null
    fun tap(){
        when {
            working -> { job?.cancel();job=null;working=false;visible=false;values=emptyMap();machine=false;status="" }
            visible -> visible=false
            values.isNotEmpty()->visible=true
            hasTranslation -> {visible=true;machine=false}
            else -> choose=true
        }
    }
    fun start(scope:CoroutineScope,lines:List<Line>,manual:String?){
        choose=false
        job?.cancel()
        working=true
        status="正在识别歌词语言"
        job=scope.launch(start=CoroutineStart.LAZY) {
            try {
                val texts=lines.filter{it.translation.isBlank()}.map{it.text}.filter{it.isNotBlank()}.distinct()
                val language=manual?:LanguageIdentification.getClient().use { detector->
                    detector.identifyLanguage(texts.take(32).joinToString(" ").take(1000)).awaitResult()
                }
                val source=TranslateLanguage.fromLanguageTag(language)
                if(source==null || source==TranslateLanguage.CHINESE) {
                    status=if(source==null)"未识别语言，请手选原文语言" else "识别为中文，如有误请手选原文语言"
                    return@launch
                }
                val opts=TranslatorOptions.Builder().setSourceLanguage(source)
                    .setTargetLanguage(TranslateLanguage.CHINESE).build()
                Translation.getClient(opts).use { client->
                    status="正在准备离线语言包，再点可取消"
                    withTimeout(600000){client.downloadModelIfNeeded().awaitResult()}
                    machine=true;visible=true
                    val result=linkedMapOf<String,String>()
                    texts.forEachIndexed { i,text->
                        ensureActive()
                        status="Google 机翻 · "+(i+1)+" / "+texts.size
                        val value=client.translate(text).awaitResult().trim()
                        if(value.isNotBlank() && value!=text)result[text]=value
                        if(i%5==0)values=result.toMap()
                    }
                    values=result.toMap()
                    status=if(result.isEmpty())"没有可用译文" else ""
                    visible=result.isNotEmpty()
                }
            } catch(e:Exception){
                if(e is CancellationException && e !is TimeoutCancellationException)throw e
                status="翻译未完成，请检查网络或语言包后重试"
                visible=false;values=emptyMap()
            } finally {if(job==coroutineContext[Job])working=false}
        }
        job?.start()
    }
}
@Composable internal fun TranslationPrompt(state:Bilingual,lines:List<Line>){
    val scope=rememberCoroutineScope()
    var lang by remember {mutableIntStateOf(0)}
    val codes=listOf(null,"en","ja","ko","fr","de","es","ru","it","pt","th")
    if(state.choose)AlertDialog(onDismissRequest={state.choose=false},
        title={Text("把歌词翻成中文")},
        text={Column(Modifier.verticalScroll(rememberScrollState())){
            Text("Google 翻译在手机上运行，保留已有译文，只翻译缺少译文的行。首次使用需要联网下载语言包，建议用 Wi-Fi。歌词中的隐喻、人名可能译错。")
            Spacer(Modifier.height(12.dp));Text("原文语言")
            Choices(listOf("自动","英语","日语","韩语","法语","德语","西语","俄语","意语","葡语","泰语"),lang){lang=it}
        }},
        confirmButton={TextButton({state.start(scope,lines,codes[lang])}){Text("开始机翻")}},
        dismissButton={TextButton({state.choose=false}){Text("取消")}})
}
