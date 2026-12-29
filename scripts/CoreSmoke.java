import io.liftlog.core.*;
import java.util.*;
import java.time.ZoneId;
public class CoreSmoke {
  static int checks=0;
  static void eq(Object actual,Object expected){checks++;if(!Objects.equals(actual,expected))throw new AssertionError("Expected "+expected+" got "+actual);}
  static void yes(boolean value){eq(value,true);}
  static void reject(Runnable r){checks++;try{r.run();throw new AssertionError("Expected validation failure");}catch(IllegalArgumentException|IllegalStateException expected){}}
  public static void main(String[] args){
    long now=1700000000000L;
    var ed=new WorkoutEditor(()->now);
    var parser=new RuleBasedVoiceParser(ExerciseCatalog.standard());
    var x=parser.parse("chest day bench press 15 reps 3 set 1set 20kg");
    eq(x.action(),VoiceCommand.Action.ADD_EXERCISE);eq(x.exercise(),"Bench Press");eq(x.sets(),3);eq(x.reps(),15);eq(x.weightKg(),20.0);
    var exec=new SetCommandExecutor(ed);var w=exec.execute(null,null,x,false);
    eq(w.exercises().get(0).sets().size(),3);eq(w.completedSets(),0);eq(w.volume(),0.0);
    var e=w.exercises().get(0);
    eq(e.sets().get(0).weightKg(),20.0);eq(e.sets().get(1).weightKg(),null);
    var y=parser.parse("first set complete 20 kg 15 reps");
    eq(y.setNumber(),1);yes(y.completion());
    w=exec.execute(w,e.id(),y,true);eq(w.completedSets(),1);eq(w.volume(),300.0);
    w=exec.execute(w,e.id(),parser.parse("second set 25kg 12 reps completed"),true);
    eq(w.completedSets(),2);eq(w.volume(),600.0);
    w=exec.execute(w,e.id(),parser.parse("same weight 10 reps completed"),true);eq(w.volume(),850.0);
    w=ed.finish(w);yes(w.finished());eq(w.startedAt(),now);
    var analytics=new LocalAnalytics(ZoneId.of("Asia/Kolkata"));
    var summary=analytics.summarize(List.of(w),now-1,now+1);eq(summary.sets(),3);eq(summary.reps(),37);eq(summary.volumeKg(),850.0);
    eq(summary.muscleSets().get("Chest"),3);eq(summary.exercises().get(0).maxWeight(),25.0);
    var repeat=ed.repeat(w);eq(repeat.completedSets(),0);eq(repeat.exercises().get(0).sets().get(2).weightKg(),25.0);
    eq(analytics.summarize(List.of(repeat),now-1,now+1).sets(),0);
    yes(new ReportService(new OfflineReportProvider(()->now)).analyze(summary).content().contains("850"));
    yes(ReportPrompt.compose(summary).contains("850.00"));
    eq(new ReportService(new AiProvider(){public String name(){return "Fake";} public AnalysisReport generateReport(WorkoutSummary s){return new AnalysisReport(name(),now,"contract test");}}).analyze(summary).provider(),"Fake");
    eq(parser.parse("start two-minute break").seconds(),120);eq(parser.parse("add 30 seconds").action(),VoiceCommand.Action.TIMER_EXTEND);
    eq(parser.parse("pause timer").action(),VoiceCommand.Action.TIMER_PAUSE);
    eq(parser.parse("show my progress").action(),VoiceCommand.Action.PROGRESS);
    eq(parser.parse("romanian deadlift 8 reps 3 sets").exercise(),"Romanian Deadlift");
    eq(parser.parse("first set 100 lbs 10 reps").weightKg(),45.36);
    var t=RestTimer.ready(90).start(now);eq(t.left(now+30000),60000L);t=t.pause(now+30000);eq(t.left(now+90000),60000L);
    t=t.extend(30,now+90000);eq(t.left(now+100000),90000L);t=t.start(now+100000);eq(t.left(now+190000),0L);
    reject(()->WorkoutSet.planned(1,10,-1.0,"MANUAL"));
    reject(()->ed.finish(ed.start("empty")));
    reject(()->analytics.summarize(List.of(),10,5));
    reject(()->new WorkoutSet("x",1,3,null,2,now,"VOICE","WORKING",null));
    System.out.println("PASS: "+checks+" Java domain checks");
  }
}
