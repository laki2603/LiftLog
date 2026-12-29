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
}
