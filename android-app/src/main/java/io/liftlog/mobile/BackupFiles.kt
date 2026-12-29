package io.liftlog.mobile

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.util.UUID

data class BackupFile(val uri:String,val name:String,val location:String,val modified:Long=0)
data class BackupCandidate(val file:BackupFile,val document:BackupDocument)
data class BackupStatus(val enabled:Boolean,val destination:String,val latest:BackupFile?,val lastTime:Long?,val error:String?,val hasFolder:Boolean)
interface BackupFileStore {
    val supportsDefault:Boolean
    fun status():BackupStatus
    fun chooseFolder(uri:String)
    fun chooseDefault()
    fun enable(value:Boolean)
    fun detect():BackupCandidate?
    fun inspect(uri:String):BackupCandidate
    fun write(data:BackupData,automatic:Boolean,uri:String?=null):BackupFile?
}

/**
 * Uses only the app-owned Downloads collection and explicitly granted document folders.
 * Uninstall removes grants/ownership; manual SAF selection is required when Android blocks discovery.
 */
class AndroidBackupFileStore(private val context:Context):BackupFileStore{
    private val resolver=context.contentResolver
    private val p=context.getSharedPreferences("backup_files",Context.MODE_PRIVATE)
    private val relative=Environment.DIRECTORY_DOWNLOADS+"/LiftLog/"
    override val supportsDefault get()=Build.VERSION.SDK_INT>=29
    private fun folder():Uri?=p.getString("folder",null)?.let(Uri::parse)
    private fun latest():BackupFile?=p.getString("lastUri",null)?.let{
        BackupFile(it,p.getString("lastName","LiftLog backup")!!,p.getString("lastLocation","Selected file")!!,p.getLong("lastTime",0))
    }
    private fun treeLocation(uri:Uri):String{
        val id=DocumentsContract.getTreeDocumentId(uri)
        return if(uri.authority=="com.android.externalstorage.documents"){
            val volume=id.substringBefore(':');val path=id.substringAfter(':',"")
            (if(volume=="primary")"Internal storage" else volume)+"/"+path
        }else "Selected folder / "+(id.substringAfterLast('/').ifBlank{"LiftLog"})
    }
    override fun status()=BackupStatus(p.getBoolean("enabled",false),folder()?.let{runCatching{treeLocation(it)}.getOrDefault("Selected folder")}
        ?:if(supportsDefault)"Internal storage / Download / LiftLog" else "Choose a backup folder",
        latest(),p.getLong("lastTime",0).takeIf{it>0},p.getString("error",null),folder()!=null)
    override fun chooseFolder(uri:String){
        val u=Uri.parse(uri)
        require(DocumentsContract.isTreeUri(u)){"Choose a backup folder"}
        resolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        // Do not release retained previous grants until the user has completed migration.
        p.edit().putString("folder",uri).remove("fingerprint").remove("error").apply()
    }
    override fun chooseDefault(){check(supportsDefault){"Choose a folder on this Android version"};p.edit().remove("folder").remove("fingerprint").remove("error").apply()}
    override fun enable(value:Boolean){
        require(!value||supportsDefault||folder()!=null){"Choose a backup folder first"}
        p.edit().putBoolean("enabled",value).remove("error").apply()
    }
    private fun filename(automatic:Boolean)="LiftLog-"+(if(automatic)"auto-" else "backup-")+java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.now())+"-"+UUID.randomUUID().toString().take(8)+".json"
    private fun isBackupName(name:String)=name.startsWith("LiftLog-",true)&&name.endsWith(".json",true)
    private fun description(uri:Uri):BackupFile{
        var name="Selected backup";var modified=0L
        resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())name=it.getString(0)?:name}
        val location=if(uri.authority=="com.android.externalstorage.documents"){
            val id=runCatching{DocumentsContract.getDocumentId(uri)}.getOrNull()
            if(id!=null){
                val volume=id.substringBefore(':');(if(volume=="primary")"Internal storage" else volume)+"/"+id.substringAfter(':',"")
            }else "Selected document / "+name
        }else if(uri.authority=="media"&&Build.VERSION.SDK_INT>=29){
            var path:String?=null
            resolver.query(uri,arrayOf(MediaStore.MediaColumns.RELATIVE_PATH,MediaStore.MediaColumns.DATE_MODIFIED),null,null,null)?.use{
                if(it.moveToFirst()){modified=it.getLong(1)*1000;path=it.getString(0)}
            }
            path?.let{"Shared storage / "+it.trimEnd('/')+"/"+name}?:("Shared storage / "+name)
        }else "Files provider ("+(uri.authority?:"selected")+") / "+name
        return BackupFile(uri.toString(),name,location,modified)
    }
    private fun read(file:BackupFile):BackupCandidate{
        val uri=Uri.parse(file.uri)
        val bytes=resolver.openInputStream(uri)?.use{input->
            val out=ByteArrayOutputStream();val buf=ByteArray(8192)
            while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=BackupCodec.MAX_BYTES){"Backup too large"};out.write(buf,0,n)}
            out.toByteArray()
        }?:error("Cannot open backup")
        return BackupCandidate(file,BackupCodec.decode(String(bytes,Charsets.UTF_8)))
    }
    override fun inspect(uri:String):BackupCandidate{
        val u=Uri.parse(uri)
        require(u.scheme=="content"){"Choose a file in Android Files"}
        return read(description(u))
    }
    private fun folderFiles(tree:Uri):List<BackupFile>{
        val parent=DocumentsContract.getTreeDocumentId(tree)
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent)
        val fields=arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val found=ArrayList<BackupFile>()
        resolver.query(children,fields,null,null,null)?.use{c->while(c.moveToNext()){
            val name=c.getString(1)?:continue
            if(isBackupName(name))found.add(BackupFile(DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)).toString(),name,treeLocation(tree).trimEnd('/')+"/"+name,c.getLong(2)))
        }}
        return found
    }
    @androidx.annotation.RequiresApi(29)
    private fun downloadsFiles():List<BackupFile>{
        val found=ArrayList<BackupFile>()
        val collection=MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val columns=arrayOf(MediaStore.MediaColumns._ID,MediaStore.MediaColumns.DISPLAY_NAME,MediaStore.MediaColumns.DATE_MODIFIED)
        resolver.query(collection,columns,MediaStore.MediaColumns.RELATIVE_PATH+"=? AND "+MediaStore.MediaColumns.IS_PENDING+"=0",arrayOf(relative),MediaStore.MediaColumns.DATE_MODIFIED+" DESC")?.use{c->
            while(c.moveToNext()){
                val name=c.getString(1)?:continue
                if(isBackupName(name))found.add(BackupFile(ContentUris.withAppendedId(collection,c.getLong(0)).toString(),name,"Internal storage / "+relative+name,c.getLong(2)*1000))
            }
        }
        return found
    }
    override fun detect():BackupCandidate?{
        val files=ArrayList<BackupFile>()
        latest()?.let{files.add(it)}
        folder()?.let{files.addAll(runCatching{folderFiles(it)}.getOrDefault(emptyList()))}
        if(Build.VERSION.SDK_INT>=29)files.addAll(runCatching{downloadsFiles()}.getOrDefault(emptyList()))
        // Newest accessible and VALID copy; skipped corrupt files remain on disk for inspection.
        return files.distinctBy{it.uri}.sortedByDescending{it.modified}.take(30).firstNotNullOfOrNull{runCatching{read(it)}.getOrNull()}
    }
    private fun writeBytes(uri:Uri,text:String){
        resolver.openOutputStream(uri,"wt")?.use{it.write(text.toByteArray(Charsets.UTF_8))}?:error("Cannot save backup file")
    }
    @androidx.annotation.RequiresApi(29)
    private fun download(name:String,text:String):BackupFile{
        val collection=MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri=resolver.insert(collection,ContentValues().apply{
            put(MediaStore.MediaColumns.DISPLAY_NAME,name);put(MediaStore.MediaColumns.MIME_TYPE,"application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH,relative);put(MediaStore.MediaColumns.IS_PENDING,1)
        })?:error("Cannot create backup")
        try{
            writeBytes(uri,text)
            check(resolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)>0){"Cannot publish backup"}
            return BackupFile(uri.toString(),name,"Internal storage / "+relative+name,System.currentTimeMillis())
        }catch(e:Exception){runCatching{resolver.delete(uri,null,null)};throw e}
    }
    private fun document(tree:Uri,name:String,text:String):BackupFile{
        val parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
        val uri=DocumentsContract.createDocument(resolver,parent,"application/json",name)?:error("Cannot create backup in selected folder")
        try{
            writeBytes(uri,text)
            val actual=description(uri).name
            return BackupFile(uri.toString(),actual,treeLocation(tree).trimEnd('/')+"/"+actual,System.currentTimeMillis())
        }catch(e:Exception){runCatching{DocumentsContract.deleteDocument(resolver,uri)};throw e}
    }
    private fun remember(file:BackupFile,fingerprint:String,automatic:Boolean){
        p.edit().putString("lastUri",file.uri).putString("lastName",file.name).putString("lastLocation",file.location)
            .putLong("lastTime",file.modified.takeIf{it>0}?:System.currentTimeMillis()).remove("error").apply()
        if(automatic)p.edit().putString("fingerprint",fingerprint).putString("lastAutoUri",file.uri).apply()
    }
    private fun rotate(file:BackupFile){
        // Only this installation's own automatic files are eligible. Manual copies are never deleted.
        val old=runCatching{JSONArray(p.getString("autoHistory","[]"))}.getOrDefault(JSONArray())
        val entries=(0 until old.length()).mapNotNull{old.optString(it).takeIf(String::isNotBlank)}.filter{it!=file.uri}
        val all=listOf(file.uri)+entries
        all.drop(3).forEach{item->runCatching{
            val u=Uri.parse(item)
            if(DocumentsContract.isDocumentUri(context,u))DocumentsContract.deleteDocument(resolver,u) else resolver.delete(u,null,null)
        }}
        p.edit().putString("autoHistory",JSONArray(all.take(3)).toString()).apply()
    }
    override fun write(data:BackupData,automatic:Boolean,uri:String?):BackupFile?{
        if(automatic&&!status().enabled)return null
        return try{
            val fingerprint=BackupCodec.fingerprint(data)
            if(automatic&&p.getString("fingerprint",null)==fingerprint&&p.getString("lastAutoUri",null)!=null){
                // If the user deleted the last copy, recreate it rather than trusting an old marker.
                val exists=runCatching{resolver.openInputStream(Uri.parse(p.getString("lastAutoUri",null)!!))?.use{true}?:false}.getOrDefault(false)
                if(exists)return null
            }
            val text=BackupCodec.encode(data)
            val file=if(uri!=null){
                val u=Uri.parse(uri);require(u.scheme=="content")
                writeBytes(u,text);description(u).copy(modified=System.currentTimeMillis())
            }else folder()?.let{document(it,filename(automatic),text)}
                ?:if(Build.VERSION.SDK_INT>=29)download(filename(automatic),text) else error("Choose a backup folder first")
            // Read back and validate before updating status or rotating old versions.
            check(read(file).document.data.count==data.count){"Could not verify backup"}
            remember(file,fingerprint,automatic)
            if(automatic)rotate(file)
            file
        }catch(e:Exception){
            p.edit().putString("error","Backup could not be saved. Check the folder or choose another location.").apply()
            throw IllegalStateException("Backup could not be saved. Check the folder or choose another location.",e)
        }
    }
}
