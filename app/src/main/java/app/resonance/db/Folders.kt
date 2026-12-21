package app.resonance

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.*
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

val hiddenKey=stringSetPreferencesKey("hidden_folders")
val restoredKey=stringSetPreferencesKey("restored_subfolders")
internal fun folderIsHidden(path:String,hidden:Set<String>,restored:Set<String>):Boolean {
    val block=hidden.filter {path.startsWith(it)}.maxOfOrNull {it.length}?:return false
    return restored.none {it.length>block && path.startsWith(it)}
}
internal fun MutablePreferences.restorePath(key:String) {
    val below=this[hiddenKey].orEmpty().filterNot{it.startsWith(key)}.toSet()
    this[hiddenKey]=below
    val allowed=this[restoredKey].orEmpty().filterNot{it.startsWith(key)}.toSet()
    this[restoredKey]=if(below.any{key.startsWith(it)})allowed+key else allowed
}
private const val AUTH="com.android.externalstorage.documents"

fun folderKey(origin:String,folder:String):String {
    val sub=folder.trim('/')
    if(origin.startsWith("volume:")){
        val volume=origin.removePrefix("volume:").let { if(it=="external_primary")"primary" else it.lowercase() }
        return "$volume:$sub/"
    }
    if(origin.startsWith("content://")){
        val tree=Uri.parse(origin)
        val relative=sub.substringAfter('/',"")
        if(tree.authority==AUTH) {
            val id=DocumentsContract.getTreeDocumentId(tree)
            val base=id.substringAfter(':').trim('/')
            return id.substringBefore(':').lowercase()+":"+listOf(base,relative).filter(String::isNotBlank).joinToString("/")+"/"
        }
        return origin+"|"+sub+"/"
    }
    return origin+"|"+sub+"/"
}
fun originOf(source:String,uri:Uri)=if(source==Scanner.MEDIA)"volume:"+uri.pathSegments.firstOrNull().orEmpty() else source

data class FolderTarget(val origin:String,val folder:String){
    val key get()=folderKey(origin,folder)
    val title get()=key.substringAfter('|').removeSuffix("/")
    val rootTree get()=origin.startsWith("content://") && !folder.trim('/').contains('/')
    fun matches(picked:Uri):Boolean {
        if(!DocumentsContract.isTreeUri(picked))return false
        val id=DocumentsContract.getTreeDocumentId(picked)
        if(id.substringAfter(':',id).trim('/').isBlank())return false
        if(picked.authority!=AUTH)return rootTree && picked.toString()==origin
        val path=id.substringAfter(':').trim('/')
        if(path.split('/').any{it==".."||it=="."||it.isBlank()})return false
        return id.substringBefore(':').lowercase()+":"+path+"/"==key
    }
}

fun Studio.showFolder(folder:FolderTarget) {folderTarget=folder;sheet=Sheet.FOLDER}
fun Studio.removeFolder(target:FolderTarget,delete:Uri?=null)=run {
    val removed=withContext(Dispatchers.IO){
        Scanner.lock.withLock {
            val key=target.key
            val ids=mutableSetOf<String>()
            var page=0
            do {
                val chunk=dao.chunk(400,page)
                chunk.filter { folderKey(originOf(it.source,Uri.parse(it.uri)),it.folder).startsWith(key) }
                    .mapTo(ids){it.uri}
                page+=chunk.size
            }while(chunk.size==400)
            if(delete!=null) {
                require(target.matches(delete)){"选中的不是原文件夹，已取消"}
                val doc=DocumentsContract.buildDocumentUriUsingTree(delete,DocumentsContract.getTreeDocumentId(delete))
                check(ctx.checkCallingOrSelfUriPermission(doc,Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==android.content.pm.PackageManager.PERMISSION_GRANTED){"未获得写入授权，未删除"}
                check(DocumentsContract.deleteDocument(ctx.contentResolver,doc)){"系统未能删除这个文件夹"}
            }else ctx.options.edit { p->
                p[hiddenKey]=p[hiddenKey].orEmpty().filterNot{it.startsWith(key)}.toSet()+key
                p[restoredKey]=p[restoredKey].orEmpty().filterNot{it.startsWith(key)}.toSet()
            }
            LibraryDb.get(ctx).withTransaction {
                ids.chunked(400).forEach {dao.unindex(it)}
                if(delete!=null && target.rootTree) dao.forget(target.origin)
            }
            if(delete!=null && target.rootTree)runCatching {
                ctx.contentResolver.releasePersistableUriPermission(Uri.parse(target.origin),Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ids
        }
    }
    player?.let { p-> for(i in p.mediaItemCount-1 downTo 0)if(p.getMediaItemAt(i).mediaId in removed)p.removeMediaItem(i) }
    if(browse.filter==5)browse=Browse(5)
    if(focus.value in removed || player?.mediaItemCount==0)screen=0
    sheet=null
    message(if(delete==null)"已从音乐库移除，原文件保留" else "已删除设备中的文件夹")
}
fun Studio.unhide(key:String)=run {
    ctx.options.edit { it.restorePath(key) }
    if(allowed())scan(Scanner.MEDIA,true).join()
    dao.roots().first().forEach {scan(it.path,true).join()}
    message("已恢复扫描")
}
