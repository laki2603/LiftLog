package io.liftlog.mobile

import io.liftlog.core.*
import org.json.JSONArray
import org.json.JSONObject

object WorkoutJson {
    private fun JSONObject.nullInt(k:String):Int?=if(isNull(k))null else getInt(k)
    private fun JSONObject.nullLong(k:String):Long?=if(isNull(k))null else getLong(k)
    private fun JSONObject.nullDouble(k:String):Double?=if(isNull(k))null else getDouble(k)
    private fun objects(a:JSONArray):List<JSONObject> =(0 until a.length()).map{a.getJSONObject(it)}
    private fun JSONObject.n(k:String,v:Any?):JSONObject=put(k,v?:JSONObject.NULL)
    fun encode(w:Workout):JSONObject=JSONObject().put("id",w.id()).put("title",w.title()).put("startedAt",w.startedAt()).n("endedAt",w.endedAt()).put("updatedAt",w.updatedAt()).put("notes",w.notes()).put("exercises",JSONArray(w.exercises().map{e->
        JSONObject().put("id",e.id()).put("muscle",e.muscle()).put("name",e.name()).put("restSeconds",e.restSeconds()).put("notes",e.notes()).put("sets",JSONArray(e.sets().map{s->
            JSONObject().put("id",s.id()).put("number",s.number()).n("targetReps",s.targetReps()).n("weightKg",s.weightKg()).n("actualReps",s.actualReps()).n("completedAt",s.completedAt()).put("source",s.source()).put("type",s.type()).n("rir",s.rir())
        }))
    }))
    fun decode(j:JSONObject):Workout=Workout(j.getString("id"),j.getString("title"),j.getLong("startedAt"),j.nullLong("endedAt"),j.getLong("updatedAt"),j.optString("notes"),objects(j.getJSONArray("exercises")).map{e->
        WorkoutExercise(e.getString("id"),e.getString("muscle"),e.getString("name"),e.optInt("restSeconds",90),e.optString("notes"),objects(e.getJSONArray("sets")).map{s->
            WorkoutSet(s.getString("id"),s.getInt("number"),s.nullInt("targetReps"),s.nullDouble("weightKg"),s.nullInt("actualReps"),s.nullLong("completedAt"),s.optString("source","IMPORT"),s.optString("type","WORKING"),s.nullInt("rir"))
        })
    })
    fun backup(workouts:List<Workout>):String=JSONObject().put("format","liftlog-workouts-v1").put("workouts",JSONArray(workouts.map(::encode))).toString(2)
    fun restore(text:String):List<Workout>{
        require(text.length<=20_000_000){"Backup too large"}
        val j=JSONObject(text);require(j.getString("format")=="liftlog-workouts-v1"){"Unknown backup format"}
        val a=j.getJSONArray("workouts");require(a.length()<=10000){"Too many workouts"}
        return objects(a).map(::decode)
    }
    fun csv(workouts:List<Workout>):String {
        fun q(v:Any?):String {
            val raw=v?.toString()?:"";val safe=if(raw.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r')) "'"+raw else raw
            return "\""+safe.replace("\"","\"\"")+"\""
        }
        return buildString{
            appendLine("workout,date_utc,exercise,muscle,set,weight_kg,target_reps,actual_reps,completed_at_utc,source,type,rir")
            workouts.forEach{w->w.exercises().forEach{e->e.sets().forEach{s->appendLine(listOf(w.title(),java.time.Instant.ofEpochMilli(w.startedAt()),e.name(),e.muscle(),s.number(),s.weightKg(),s.targetReps(),s.actualReps(),s.completedAt()?.let{java.time.Instant.ofEpochMilli(it)},s.source(),s.type(),s.rir()).joinToString(","){q(it)})}}}
        }
    }
}
