package io.liftlog.mobile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.liftlog.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.HttpURLConnection
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credentials are never part of backups or public configuration. */
class CloudSettings(context:Context){
    private val p=context.getSharedPreferences("cloud",Context.MODE_PRIVATE)
    private fun key():SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey("liftlog_cloud",null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder("liftlog_cloud",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    val url:String get()=p.getString("url","")?:""
    fun save(base:String,token:String) {
        val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key())
        val bytes=c.doFinal(token.toByteArray(Charsets.UTF_8))
        p.edit().putString("url",base).putString("token",Base64.encodeToString(c.iv+bytes,Base64.NO_WRAP)).apply()
    }
    fun token():String?=try{
        val raw=p.getString("token",null)?.let{Base64.decode(it,Base64.NO_WRAP)}
        if(raw==null)null else {val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,raw.copyOfRange(0,12)));String(c.doFinal(raw.copyOfRange(12,raw.size)),Charsets.UTF_8)}
    }catch(_:Exception){null}
    fun clear(){p.edit().clear().apply()}
}
data class RemoteSnapshot(val id:String,val version:Long,val deleted:Boolean,val workout:Workout)
data class SyncResult(val pushed:Int,val pulled:Int,val conflicts:Int)
interface CloudGateway {
    fun push(workout:Workout,expectedVersion:Long,deleted:Boolean):RemoteSnapshot?
    fun list():List<RemoteSnapshot>
    fun report(summary:WorkoutSummary):AnalysisReport
}
class CloudHttp(private val base:String,private val token:String?):CloudGateway{
    init{val u=URI(base);require(u.scheme=="https"&&!u.host.isNullOrBlank()&&u.userInfo==null&&u.query==null&&u.fragment==null){"An HTTPS backend URL is required"}}
    private fun request(path:String,body:JSONObject?=null):Pair<Int,String>{
        val c=URI(base.trimEnd('/')+path).toURL().openConnection() as HttpURLConnection
        c.instanceFollowRedirects=false
        c.connectTimeout=20000;c.readTimeout=60000
        c.requestMethod=if(body==null)"GET" else "POST"
        c.setRequestProperty("Accept","application/json"); token?.let{c.setRequestProperty("Authorization","Bearer $it")}
        if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}}
        return try{
            val status=c.responseCode
            val stream=if(status in 200..299)c.inputStream else c.errorStream
            val result=stream?.bufferedReader()?.use{r->val b=StringBuilder();val chars=CharArray(8192);while(true){val n=r.read(chars);if(n<0)break;b.append(chars,0,n);require(b.length<25_000_000){"Response too large"}};b.toString()}?:""
            status to result
        }finally{c.disconnect()}
    }
    private fun successful(result:Pair<Int,String>):String{
        if(result.first !in 200..299)throw IllegalStateException("Backend request failed (HTTP ${result.first}). Check sign-in and server.")
        return result.second
    }
    fun login(username:String,password:String):String=JSONObject(successful(request("/api/v1/auth/token",JSONObject().put("username",username).put("password",password)))).getString("token")
    private fun snapshot(o:JSONObject):RemoteSnapshot=RemoteSnapshot(o.getString("id"),o.getLong("version"),o.getBoolean("deleted"),WorkoutJson.decode(o.getJSONObject("workout")))
    override fun push(workout:Workout,expectedVersion:Long,deleted:Boolean):RemoteSnapshot?{
        val op=java.util.UUID.nameUUIDFromBytes((workout.id()+":"+expectedVersion+":"+deleted+":"+WorkoutJson.encode(workout).toString()).toByteArray()).toString()
        val r=request("/api/v1/sync",JSONObject().put("workout",WorkoutJson.encode(workout)).put("expectedVersion",expectedVersion).put("deleted",deleted).put("operationId",op))
        if(r.first==409)return null
        return snapshot(JSONObject(successful(r)))
    }
    override fun list():List<RemoteSnapshot>{
        val data=JSONArray(successful(request("/api/v1/sync")))
        return (0 until data.length()).map{snapshot(data.getJSONObject(it))}
    }
    override fun report(summary:WorkoutSummary):AnalysisReport{
        fun json(e:WorkoutSummary.ExerciseProgress)=JSONObject().put("name",e.name()).put("muscle",e.muscle()).put("sets",e.sets()).put("reps",e.reps()).put("volumeKg",e.volumeKg()).put("maxWeight",e.maxWeight()).put("bestRepsAtMax",e.bestRepsAtMax()).put("estimated1Rm",e.estimated1Rm()?:JSONObject.NULL).put("previousBestWeight",e.previousBestWeight()?:JSONObject.NULL).put("points",JSONArray(e.points().map{p->JSONObject().put("date",p.date()).put("weight",p.weight()).put("reps",p.reps())}))
        val body=JSONObject().put("fromInclusive",summary.fromInclusive()).put("toExclusive",summary.toExclusive()).put("workouts",summary.workouts()).put("sets",summary.sets()).put("reps",summary.reps()).put("volumeKg",summary.volumeKg()).put("durationMinutes",summary.durationMinutes()).put("muscleSets",JSONObject(summary.muscleSets())).put("exercises",JSONArray(summary.exercises().map(::json))).put("days",JSONArray(summary.days().map{d->JSONObject().put("date",d.date()).put("volumeKg",d.volumeKg())}))
        summary.insights()?.let{i->
            fun period(p:TrainingInsights.PeriodStats)=JSONObject().put("sessions",p.sessions()).put("activeDays",p.activeDays()).put("completedSets",p.completedSets())
                .put("nonWarmupSets",p.nonWarmupSets()).put("warmupSets",p.warmupSets()).put("externalVolume",p.externalVolume())
                .put("rirSamples",p.rirSamples()).put("averageRir",p.averageRir()?:JSONObject.NULL)
            body.put("insights",JSONObject().put("previousFromInclusive",i.previousFromInclusive())
                .put("current",period(i.current())).put("previous",period(i.previous()))
                .put("nonWarmupMuscleSets",JSONObject(i.nonWarmupMuscleSets())).put("previousNonWarmupMuscleSets",JSONObject(i.previousNonWarmupMuscleSets()))
                .put("weeks",JSONArray(i.weeks().map{w->JSONObject().put("monday",w.monday()).put("sessions",w.sessions()).put("nonWarmupSets",w.nonWarmupSets()).put("externalVolume",w.externalVolume()).put("partial",w.partial())}))
                .put("trends",JSONArray(i.trends().map{t->JSONObject().put("name",t.name()).put("muscle",t.muscle()).put("matchedReps",t.matchedReps()).put("sessions",t.sessions())
                    .put("firstDate",t.firstDate()).put("latestDate",t.latestDate()).put("firstLoad",t.firstLoad()).put("latestLoad",t.latestLoad())
                    .put("lastThreeAverage",t.lastThreeAverage()?:JSONObject.NULL).put("priorThreeAverage",t.priorThreeAverage()?:JSONObject.NULL).put("flatRecentLoad",t.flatRecentLoad())})))
        }
        val result=JSONObject(successful(request("/api/v1/reports",body)))
        return AnalysisReport(result.getString("provider"),result.getLong("createdAt"),result.getString("content"))
    }
}
class RemoteAiProvider(private val gateway:CloudGateway):AiProvider{
    override fun name()="Configured backend"
    override fun generateReport(summary:WorkoutSummary):AnalysisReport=gateway.report(summary)
}
class SyncService(private val repo:SyncLocalStore,private val cloud:CloudGateway){
    /** Dirty local records never get overwritten by conflicting remote edits. */
    fun sync():SyncResult{
        var pushed=0;var pulled=0;var conflicts=0
        repo.pendingSnapshots().forEach{local->
            val reply=cloud.push(local.workout,local.serverVersion,local.deleted)
            if(reply==null)conflicts++ else{
                repo.acknowledge(local.workout.id(),reply.version,local.updatedAt)
                pushed++
            }
        }
        cloud.list().forEach{r->if(repo.acceptRemote(r.workout,r.version,r.deleted))pulled++}
        return SyncResult(pushed,pulled,conflicts)
    }
}
