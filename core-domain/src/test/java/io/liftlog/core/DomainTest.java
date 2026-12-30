package io.liftlog.core;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.time.ZoneId;
import java.util.List;

class DomainTest {
    private static final long NOW=1_700_000_000_000L;
    private final WorkoutEditor editor=new WorkoutEditor(()->NOW);
    private final RuleBasedVoiceParser parser=new RuleBasedVoiceParser(ExerciseCatalog.standard());
    @Test void voicePlanIncludesSeparateWeights(){
        var c=parser.parse("chest day bench press 15 reps 3 set 1set 20kg");
        assertEquals(VoiceCommand.Action.ADD_EXERCISE,c.action());
        var w=new SetCommandExecutor(editor).execute(null,null,c,false);
        assertEquals(3,w.exercises().get(0).sets().size());
        assertEquals(20.0,w.exercises().get(0).sets().get(0).weightKg());
        assertNull(w.exercises().get(0).sets().get(1).weightKg());
        assertEquals(0,w.completedSets());
        assertTrue(w.canDiscardDraft());
    }
    @Test void namedVoiceCommandsNeverOverwriteSelectedExercise(){
        var w=editor.addExercise(editor.start("Push day"),"Chest","Bench Press",3,10,20.0,90,"TEMPLATE");
        var bench=w.exercises().get(0);
        var exec=new SetCommandExecutor(editor);
        var first=parser.parse("dumbbell press 20 kg");
        assertEquals(VoiceCommand.Action.ADD_EXERCISE,exec.prepare(w,bench.id(),first).action());
        var a=exec.execute(w,bench.id(),first,false);
        var b=exec.execute(a,bench.id(),parser.parse("dumble press 25 kg"),false);
        assertEquals(bench,b.exercises().get(0));
        assertEquals("Dumbbell Press",b.exercises().get(1).name());
        assertEquals(20.0,b.exercises().get(1).sets().get(0).weightKg());
        assertEquals(25.0,b.exercises().get(1).sets().get(1).weightKg());
        assertEquals(VoiceCommand.Action.UNKNOWN,parser.parse("unrecognized press 30 kg").action());
        assertEquals(VoiceCommand.Action.ADD_EXERCISE,parser.parse("had a workout called dumbbell press").action());
        assertEquals(VoiceCommand.Action.ADD_EXERCISE,parser.parse("add a workout called machine pullover").action());
        var completed=exec.execute(b,bench.id(),parser.parse("dumbbell press first set 20 kg 10 reps complete"),true);
        assertThrows(IllegalArgumentException.class,()->exec.execute(completed,bench.id(),parser.parse("dumbbell press first set 25 kg"),false));
        assertThrows(IllegalArgumentException.class,()->exec.execute(w,bench.id(),parser.parse("start workout called pull day"),false));
    }
    @Test void completedOnlyAndRepeatIsPlan(){
        var w=editor.addExercise(editor.start("Chest"),"Chest","Bench Press",3,15,20.0,90,"MANUAL");
        w=editor.updateSet(w,w.exercises().get(0).id(),1,20.0,15,true,"MANUAL","WORKING",null);
        assertEquals(300.0,w.volume());
        assertFalse(w.canDiscardDraft());
        var result=new LocalAnalytics(ZoneId.of("UTC")).summarize(List.of(w),NOW-1,NOW+1);
        assertEquals(1,result.sets());
        assertEquals(300.0,result.volumeKg());
        assertEquals(0,editor.repeat(w).completedSets());
    }
    @Test void missingDataCannotCompleteSet(){
        var w=editor.addExercise(editor.start("Chest"),"Chest","Bench Press",3,15,null,90,"MANUAL");
        assertThrows(IllegalArgumentException.class,()->editor.updateSet(w,w.exercises().get(0).id(),1,null,15,true,"MANUAL","WORKING",null));
    }
    @Test void timerRestoresAndPauses(){
        var timer=RestTimer.ready(90).start(NOW);
        assertEquals(60000,timer.left(NOW+30000));
        var paused=timer.pause(NOW+30000);
        assertEquals(60000,paused.left(NOW+200000));
        assertEquals(90000,paused.extend(30,NOW+200000).left(NOW+500000));
    }
    @Test void alignedPeriodAndExactReps(){
        var zone=ZoneId.of("Asia/Kolkata");
        long day=86400000L;
        long from=java.time.LocalDate.of(2026,1,5).atStartOfDay(zone).toInstant().toEpochMilli();
        var rows=new java.util.ArrayList<Workout>();
        for(int i=-1;i<4;i++){
            long time=from+i*7*day;
            var ed=new WorkoutEditor(()->time);
            var w=ed.addExercise(ed.start("Chest"),"Chest","Bench Press",3,8,20.0,90,"MANUAL");
            var id=w.exercises().get(0).id();
            w=ed.updateSet(w,id,1,20.0,8,true,"MANUAL","WORKING",2);
            w=ed.updateSet(w,id,2,60.0,8,true,"MANUAL","WARMUP",0);
            rows.add(w);
        }
        var a=new LocalAnalytics(zone).summarize(rows,from,from+28*day).insights();
        assertEquals(4,a.current().sessions());
        assertEquals(1,a.previous().sessions());
        assertEquals(8,a.current().completedSets());
        assertEquals(4,a.current().rirSamples());
        assertEquals(2.0,a.current().averageRir());
        assertEquals(20.0,a.trends().get(0).latestLoad());
        assertTrue(a.trends().get(0).flatRecentLoad());
    }
    @Test void providerCanBeReplacedWithoutChangingService(){
        var summary=new LocalAnalytics(ZoneId.of("UTC")).summarize(List.of(),NOW-1,NOW+1);
        AiProvider adapter=new AiProvider(){
            public String name(){return "Test adapter";}
            public AnalysisReport generateReport(WorkoutSummary s){return new AnalysisReport(name(),NOW,"test");}
        };
        assertEquals("Test adapter",new ReportService(adapter).analyze(summary).provider());
    }
}
