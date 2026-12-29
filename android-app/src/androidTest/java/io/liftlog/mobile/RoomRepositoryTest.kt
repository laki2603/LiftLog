package io.liftlog.mobile
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.liftlog.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class RoomRepositoryTest {
    @Test fun workoutRoundTripsAndPreservesIndividualSets(){
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,LiftLogDb::class.java).allowMainThreadQueries().build()
        try{
            val ed=WorkoutEditor {1700000000000L}
            var w=ed.addExercise(ed.start("Chest"),"Chest","Bench Press",3,15,20.0,90,"VOICE")
            w=ed.updateSet(w,w.exercises()[0].id(),1,20.0,15,true,"VOICE","WORKING",null)
            val repo=RoomWorkoutRepository(db)
            repo.save(w)
            val stored=repo.find(w.id()).orElseThrow()
            assertEquals(w,stored);assertEquals(1,stored.completedSets());assertEquals(300.0,stored.volume(),0.0)
            assertNull(stored.exercises()[0].sets()[1].weightKg())
            assertEquals(w,WorkoutJson.decode(WorkoutJson.encode(w)))
            repo.delete(w.id());assertTrue(repo.list().isEmpty())
        }finally{db.close()}
    }
    @Test fun fullBackupMergeIsIdempotentAndRespectsTombstones(){
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,LiftLogDb::class.java).allowMainThreadQueries().build()
        try{
            val repo=RoomWorkoutRepository(db)
            val ed=WorkoutEditor {1700000000000L}
            val w=ed.start("Chest")
            val data=BackupData(listOf(w),listOf(ReportRow("r","Offline",1700000000000L,"Report")),
                listOf(MeasurementRow("m",1700000000000L,67.0,null,"")),
                listOf(TemplateRow("t","Chest",WorkoutJson.encode(w).toString())),
                listOf(CustomExerciseRow("c","Chest","Press")),null)
            assertEquals(5,repo.mergeBackup(data).total)
            assertEquals(0,repo.mergeBackup(data).total)
            assertEquals(1,repo.reports().size)
            repo.delete(w.id())
            assertEquals(0,repo.mergeBackup(data).workouts)
            assertTrue(repo.list().isEmpty())
        }finally{db.close()}
    }
}
