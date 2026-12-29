package io.liftlog.mobile

import android.content.Context
import androidx.room.*
import io.liftlog.core.*
import java.util.Optional

@Entity(tableName="workouts")
data class SessionRow(@PrimaryKey val id:String,val title:String,val startedAt:Long,val endedAt:Long?,val updatedAt:Long,val notes:String,
                      val serverVersion:Long=0,val dirty:Boolean=true,val deleted:Boolean=false)
@Entity(tableName="exercises",foreignKeys=[ForeignKey(entity=SessionRow::class,parentColumns=["id"],childColumns=["workoutId"],onDelete=ForeignKey.CASCADE)],indices=[Index("workoutId")])
data class ExerciseRow(@PrimaryKey val id:String,val workoutId:String,val position:Int,val muscle:String,val name:String,val restSeconds:Int,val notes:String)
@Entity(tableName="sets",foreignKeys=[ForeignKey(entity=ExerciseRow::class,parentColumns=["id"],childColumns=["exerciseId"],onDelete=ForeignKey.CASCADE)],indices=[Index("exerciseId")])
data class SetRow(@PrimaryKey val id:String,val exerciseId:String,val number:Int,val targetReps:Int?,val weightKg:Double?,val actualReps:Int?,val completedAt:Long?,val source:String,val type:String,val rir:Int?)
data class ExerciseGraph(@Embedded val exercise:ExerciseRow,@Relation(parentColumn="id",entityColumn="exerciseId") val sets:List<SetRow>)
data class SessionGraph(@Embedded val session:SessionRow,@Relation(entity=ExerciseRow::class,parentColumn="id",entityColumn="workoutId") val exerciseGraphs:List<ExerciseGraph>)
@Entity(tableName="reports")
data class ReportRow(@PrimaryKey val id:String,val provider:String,val createdAt:Long,val content:String)
@Entity(tableName="measurements")
data class MeasurementRow(@PrimaryKey val id:String,val date:Long,val weightKg:Double?,val waistCm:Double?,val notes:String)
@Entity(tableName="templates")
data class TemplateRow(@PrimaryKey val id:String,val name:String,val json:String)
@Entity(tableName="custom_exercises")
data class CustomExerciseRow(@PrimaryKey val id:String,val muscle:String,val name:String)
@Dao
interface WorkoutDao {
    @Transaction @Query("SELECT * FROM workouts WHERE deleted=0 ORDER BY startedAt DESC") fun all():List<SessionGraph>
    @Transaction @Query("SELECT * FROM workouts WHERE id=:id") fun graph(id:String):SessionGraph?
    @Query("SELECT * FROM workouts") fun rows():List<SessionRow>
    @Query("SELECT * FROM workouts WHERE id=:id") fun row(id:String):SessionRow?
    @Insert(onConflict=OnConflictStrategy.REPLACE) fun putSession(s:SessionRow)
    @Insert(onConflict=OnConflictStrategy.ABORT) fun putExercises(e:List<ExerciseRow>)
    @Insert(onConflict=OnConflictStrategy.ABORT) fun putSets(s:List<SetRow>)
    @Query("DELETE FROM exercises WHERE workoutId=:id") fun clearExercises(id:String)
    @Query("UPDATE workouts SET deleted=1,dirty=1,updatedAt=:now WHERE id=:id") fun tombstone(id:String,now:Long)
    @Query("UPDATE workouts SET serverVersion=:version,dirty=0 WHERE id=:id AND updatedAt=:expectedUpdatedAt") fun markSynced(id:String,version:Long,expectedUpdatedAt:Long):Int
    @Insert(onConflict=OnConflictStrategy.IGNORE) fun importReport(row:ReportRow):Long
    @Insert(onConflict=OnConflictStrategy.IGNORE) fun importMeasurement(row:MeasurementRow):Long
    @Insert(onConflict=OnConflictStrategy.IGNORE) fun importTemplate(row:TemplateRow):Long
    @Insert(onConflict=OnConflictStrategy.IGNORE) fun importCustom(row:CustomExerciseRow):Long
    @Query("SELECT * FROM reports ORDER BY createdAt DESC") fun reports():List<ReportRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) fun report(r:ReportRow)
    @Query("DELETE FROM reports WHERE id=:id") fun deleteReport(id:String)
    @Query("SELECT * FROM measurements ORDER BY date DESC") fun measurements():List<MeasurementRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) fun measurement(m:MeasurementRow)
    @Query("DELETE FROM measurements WHERE id=:id") fun deleteMeasurement(id:String)
    @Query("SELECT * FROM templates ORDER BY name") fun templates():List<TemplateRow>
    @Insert(onConflict=OnConflictStrategy.REPLACE) fun template(t:TemplateRow)
    @Query("DELETE FROM templates WHERE id=:id") fun deleteTemplate(id:String)
    @Query("SELECT * FROM custom_exercises ORDER BY name") fun customExercises():List<CustomExerciseRow>
    @Insert(onConflict=OnConflictStrategy.REPLACE) fun customExercise(e:CustomExerciseRow)
}
@Database(entities=[SessionRow::class,ExerciseRow::class,SetRow::class,ReportRow::class,MeasurementRow::class,TemplateRow::class,CustomExerciseRow::class],version=1,exportSchema=true)
abstract class LiftLogDb:RoomDatabase(){
    abstract fun dao():WorkoutDao
    companion object {
        @Volatile private var db:LiftLogDb?=null
        fun get(context:Context):LiftLogDb = db?:synchronized(this){
            db?:Room.databaseBuilder(context.applicationContext,LiftLogDb::class.java,"liftlog.db").build().also{db=it}
        }
    }
}
fun SessionGraph.domain():Workout=Workout(session.id,session.title,session.startedAt,session.endedAt,session.updatedAt,session.notes,
    exerciseGraphs.sortedBy{it.exercise.position}.map{g->val e=g.exercise;WorkoutExercise(e.id,e.muscle,e.name,e.restSeconds,e.notes,
        g.sets.sortedBy{it.number}.map{s->WorkoutSet(s.id,s.number,s.targetReps,s.weightKg,s.actualReps,s.completedAt,s.source,s.type,s.rir)})})
class RoomWorkoutRepository(private val db:LiftLogDb):MobileStore,SyncLocalStore {
    private val dao=db.dao()
    override fun list():List<Workout> = dao.all().map{it.domain()}
    override fun find(id:String):Optional<Workout> = Optional.ofNullable(dao.graph(id)?.takeUnless{it.session.deleted}?.domain())
    override fun save(workout:Workout) { db.runInTransaction(Runnable {
        val old=dao.row(workout.id())
        // REPLACE cascades old child rows. The entire graph is recreated atomically.
        putGraph(workout,old?.serverVersion?:0,true,false)
    }) }
    private fun putGraph(w:Workout,version:Long,dirty:Boolean,deleted:Boolean){
        dao.clearExercises(w.id())
        dao.putSession(SessionRow(w.id(),w.title(),w.startedAt(),w.endedAt(),w.updatedAt(),w.notes(),version,dirty,deleted))
        dao.putExercises(w.exercises().mapIndexed{i,e->ExerciseRow(e.id(),w.id(),i,e.muscle(),e.name(),e.restSeconds(),e.notes())})
        dao.putSets(w.exercises().flatMap{e->e.sets().map{s->SetRow(s.id(),e.id(),s.number(),s.targetReps(),s.weightKg(),s.actualReps(),s.completedAt(),s.source(),s.type(),s.rir())}})
    }
    override fun delete(id:String) {dao.tombstone(id,System.currentTimeMillis())}
    override fun importNew(workouts:List<Workout>):Int{
        var count=0
        db.runInTransaction {workouts.forEach{if(dao.row(it.id())==null){putGraph(it,0,true,false);count++}}}
        return count
    }
    /** All sections commit or roll back together. Existing IDs and tombstones win. */
    override fun mergeBackup(data:BackupData):RestoreCounts{
        var counts=RestoreCounts(0,0,0,0,0)
        db.runInTransaction {
            var workouts=0
            data.workouts.forEach{if(dao.row(it.id())==null){putGraph(it,0,true,false);workouts++}}
            counts=RestoreCounts(workouts,data.reports.count{dao.importReport(it)!=-1L},
                data.measurements.count{dao.importMeasurement(it)!=-1L},data.templates.count{dao.importTemplate(it)!=-1L},
                data.custom.count{dao.importCustom(it)!=-1L})
        }
        return counts
    }
    override fun pendingSnapshots():List<PendingSnapshot> = dao.rows().filter{it.dirty}.mapNotNull{r->dao.graph(r.id)?.let{PendingSnapshot(it.domain(),r.serverVersion,r.deleted,r.updatedAt)}}
    override fun acknowledge(id:String,version:Long,updatedAt:Long){dao.markSynced(id,version,updatedAt)}
    override fun reports()=dao.reports()
    override fun saveReport(report:ReportRow){dao.report(report)}
    override fun deleteReport(id:String){dao.deleteReport(id)}
    override fun measurements()=dao.measurements()
    override fun saveMeasurement(row:MeasurementRow){dao.measurement(row)}
    override fun deleteMeasurement(id:String){dao.deleteMeasurement(id)}
    override fun templates()=dao.templates()
    override fun saveTemplate(row:TemplateRow){dao.template(row)}
    override fun deleteTemplate(id:String){dao.deleteTemplate(id)}
    override fun customExercises()=dao.customExercises()
    override fun saveCustomExercise(row:CustomExerciseRow){dao.customExercise(row)}
    override fun acceptRemote(workout:Workout,version:Long,deleted:Boolean):Boolean {
        val w=workout
        var ok=false
        db.runInTransaction {
            val local=dao.row(w.id())
            if(local==null||(!local.dirty&&local.serverVersion<version)){putGraph(w,version,false,deleted);ok=true}
        }
        return ok
    }
}
