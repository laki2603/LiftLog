package io.liftlog.mobile
import android.content.Context
import io.liftlog.core.Workout
import io.liftlog.core.WorkoutRepository

interface MobileStore:WorkoutRepository,BackupRepository {
    fun importNew(workouts:List<Workout>):Int
    fun reports():List<ReportRow>
    fun saveReport(report:ReportRow)
    fun deleteReport(id:String)
    fun measurements():List<MeasurementRow>
    fun saveMeasurement(row:MeasurementRow)
    fun deleteMeasurement(id:String)
    fun templates():List<TemplateRow>
    fun saveTemplate(row:TemplateRow)
    fun deleteTemplate(id:String)
    fun customExercises():List<CustomExerciseRow>
    fun saveCustomExercise(row:CustomExerciseRow)
}
data class PendingSnapshot(val workout:Workout,val serverVersion:Long,val deleted:Boolean,val updatedAt:Long)
interface SyncLocalStore{
    fun pendingSnapshots():List<PendingSnapshot>
    fun acknowledge(id:String,version:Long,updatedAt:Long)
    fun acceptRemote(workout:Workout,version:Long,deleted:Boolean):Boolean
}
data class MobileDependencies(val store:MobileStore,val syncStore:SyncLocalStore,val timerAlert:TimerAlert,val plan:PlanConnection,val backupFiles:BackupFileStore){
    companion object {
        fun create(context:Context):MobileDependencies{
            val repository=RoomWorkoutRepository(LiftLogDb.get(context))
            return MobileDependencies(repository,repository,AndroidTimerAlert(context),ChatGptPlan(context.applicationContext),AndroidBackupFileStore(context.applicationContext))
        }
    }
}
