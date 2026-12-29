package io.liftlog.mobile

import io.liftlog.core.WorkoutEditor
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BackupCodecTest {
    private val editor=WorkoutEditor{1700000000000L}
    private fun sample():BackupData {
        var w=editor.addExercise(editor.start("Chest"),"Chest","Bench Press",2,8,20.0,90,"MANUAL")
        w=editor.updateSet(w,w.exercises()[0].id(),1,20.0,8,true,"MANUAL","WORKING",2)
        return BackupData(listOf(w),listOf(ReportRow("report","Offline",1700000000000L,"Progress report")),
            listOf(MeasurementRow("measure",1700000000000L,67.0,null,"")),
            listOf(TemplateRow("template","Chest",WorkoutJson.encode(w).toString())),
            listOf(CustomExerciseRow("custom","Chest","Custom press")),BackupPreferences(true,false,true,90))
    }
    @Test fun fullBackupRoundTripAndStableFingerprint(){
        val data=sample()
        val restored=BackupCodec.decode(BackupCodec.encode(data,1700000000000L))
        assertFalse(restored.legacy);assertEquals(1700000000000L,restored.createdAt)
        assertEquals(5,restored.data.count);assertEquals(data.workouts,restored.data.workouts)
        assertEquals(data.reports,restored.data.reports);assertEquals(data.measurements,restored.data.measurements)
        assertEquals(data.custom,restored.data.custom);assertEquals(data.preferences,restored.data.preferences)
        assertEquals(BackupCodec.fingerprint(data),BackupCodec.fingerprint(restored.data))
    }
    @Test fun legacyWorkoutOnly(){
        val data=sample()
        val old=BackupCodec.decode(WorkoutJson.backup(data.workouts))
        assertTrue(old.legacy);assertEquals(data.workouts,old.data.workouts);assertNull(old.data.preferences)
        assertTrue(old.data.reports.isEmpty())
    }
    @Test fun checksumRejectsModifiedPayload(){
        val j=JSONObject(BackupCodec.encode(sample()))
        j.put("payload",j.getString("payload").replace("Progress report","Different report"))
        assertThrows(IllegalArgumentException::class.java){BackupCodec.decode(j.toString())}
    }
    @Test fun duplicateWorkoutIDsRejected(){
        val data=sample()
        assertThrows(IllegalArgumentException::class.java){BackupCodec.decode(BackupCodec.encode(data.copy(workouts=data.workouts+data.workouts)))}
    }
}
