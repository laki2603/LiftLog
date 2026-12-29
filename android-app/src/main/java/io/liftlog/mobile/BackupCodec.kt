package io.liftlog.mobile

import io.liftlog.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Credentials, backend tokens, AI accounts, sync state and signing keys are intentionally absent. */
data class BackupPreferences(val dark:Boolean,val pounds:Boolean,val autoRest:Boolean,val rest:Int)
data class BackupData(
    val workouts:List<Workout>,val reports:List<ReportRow>,val measurements:List<MeasurementRow>,
    val templates:List<TemplateRow>,val custom:List<CustomExerciseRow>,val preferences:BackupPreferences?
) {
    val count get()=workouts.size+reports.size+measurements.size+templates.size+custom.size
}
data class BackupDocument(val data:BackupData,val createdAt:Long?,val legacy:Boolean)
data class RestoreCounts(val workouts:Int,val reports:Int,val measurements:Int,val templates:Int,val custom:Int) {
    val total get()=workouts+reports+measurements+templates+custom
}
interface BackupRepository {
    fun mergeBackup(data:BackupData):RestoreCounts
}

/** Versioned portable JSON. Digest detects accidental corruption, not malicious tampering. */
object BackupCodec {
    const val MAX_BYTES=24_000_000
    private const val FORMAT="liftlog-full-v2"
    private fun digest(input:String)=MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun payload(b:BackupData)=JSONObject()
        .put("workouts",JSONArray(b.workouts.sortedBy{it.id()}.map(WorkoutJson::encode)))
        .put("reports",JSONArray(b.reports.sortedBy{it.id}.map{JSONObject().put("id",it.id).put("provider",it.provider).put("createdAt",it.createdAt).put("content",it.content)}))
        .put("measurements",JSONArray(b.measurements.sortedBy{it.id}.map{JSONObject().put("id",it.id).put("date",it.date).put("weightKg",it.weightKg?:JSONObject.NULL).put("waistCm",it.waistCm?:JSONObject.NULL).put("notes",it.notes)}))
        .put("templates",JSONArray(b.templates.sortedBy{it.id}.map{JSONObject().put("id",it.id).put("name",it.name).put("workout",JSONObject(it.json))}))
        .put("custom",JSONArray(b.custom.sortedBy{it.id}.map{JSONObject().put("id",it.id).put("muscle",it.muscle).put("name",it.name)}))
        .put("preferences",b.preferences?.let{JSONObject().put("dark",it.dark).put("pounds",it.pounds).put("autoRest",it.autoRest).put("rest",it.rest)}?:JSONObject.NULL)
    fun fingerprint(b:BackupData)=digest(payload(b).toString())
    fun encode(b:BackupData,now:Long=System.currentTimeMillis()):String{
        val data=payload(b).put("createdAt",now).toString()
        return JSONObject().put("format",FORMAT).put("sha256",digest(data)).put("payload",data).toString().also{
            require(it.toByteArray(Charsets.UTF_8).size<=MAX_BYTES){"Backup is too large. Export smaller data separately."}
        }
    }
    private fun rowId(j:JSONObject)=j.getString("id").also{require(it.isNotBlank()&&it.length<=150){"Invalid backup record ID"}}
    private fun string(j:JSONObject,key:String,max:Int,nonBlank:Boolean=false)=j.getString(key).also{require(it.length<=max&&(!nonBlank||it.isNotBlank())){"Invalid backup text"}}
    private fun time(j:JSONObject,key:String)=j.getLong(key).also{require(it>=0){"Invalid backup date"}}
    private fun rows(j:JSONObject,k:String,limit:Int):List<JSONObject>{
        val a=j.getJSONArray(k);require(a.length()<=limit){"Too many backup records"}
        return (0 until a.length()).map{a.getJSONObject(it)}
    }
    private fun <T> unique(rows:List<T>,key:(T)->String):List<T>{
        require(rows.map(key).toSet().size==rows.size){"Duplicate IDs in backup"};return rows
    }
    private fun validateWorkouts(ws:List<Workout>):List<Workout>{
        unique(ws){it.id()}
        val exercises=ws.flatMap{it.exercises()}
        unique(exercises){it.id()}
        unique(exercises.flatMap{it.sets()}){it.id()}
        return ws
    }
    fun decode(text:String):BackupDocument{
        require(text.toByteArray(Charsets.UTF_8).size<=MAX_BYTES){"Backup is too large"}
        val envelope=JSONObject(text)
        if(envelope.optString("format")=="liftlog-workouts-v1")
            return BackupDocument(BackupData(validateWorkouts(WorkoutJson.restore(text)),emptyList(),emptyList(),emptyList(),emptyList(),null),null,true)
        require(envelope.optString("format")==FORMAT){"Unknown LiftLog backup format"}
        val body=envelope.getString("payload")
        require(MessageDigest.isEqual(envelope.getString("sha256").toByteArray(),digest(body).toByteArray())){"Backup checksum does not match. Choose a different copy."}
        val j=JSONObject(body)
        val workouts=validateWorkouts(rows(j,"workouts",10000).map(WorkoutJson::decode))
        val reports=unique(rows(j,"reports",10000).map{ReportRow(rowId(it),string(it,"provider",200,true),time(it,"createdAt"),string(it,"content",100000,true))}){it.id}
        val measurements=unique(rows(j,"measurements",10000).map{
            val weight=if(it.isNull("weightKg"))null else it.getDouble("weightKg")
            val waist=if(it.isNull("waistCm"))null else it.getDouble("waistCm")
            require((weight!=null||waist!=null)&&(weight==null||weight.isFinite()&&weight in 1.0..1000.0)&&(waist==null||waist.isFinite()&&waist in 1.0..500.0)){"Invalid measurement"}
            MeasurementRow(rowId(it),time(it,"date"),weight,waist,string(it,"notes",4000))
        }){it.id}
        val templates=unique(rows(j,"templates",10000).map{
            val workout=WorkoutJson.decode(it.getJSONObject("workout"))
            TemplateRow(rowId(it),string(it,"name",4000,true),WorkoutJson.encode(workout).toString())
        }){it.id}
        val custom=unique(rows(j,"custom",10000).map{CustomExerciseRow(rowId(it),string(it,"muscle",100,true),string(it,"name",4000,true))}){it.id}
        val prefs=j.optJSONObject("preferences")?.let{BackupPreferences(it.getBoolean("dark"),it.getBoolean("pounds"),it.getBoolean("autoRest"),it.getInt("rest").also{r->require(r in 15..3600){"Invalid rest preference"}})}
        return BackupDocument(BackupData(workouts,reports,measurements,templates,custom,prefs),time(j,"createdAt"),false)
    }
}
