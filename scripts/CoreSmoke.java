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
    yes(w.canDiscardDraft());
    eq(w.exercises().get(0).sets().size(),3);eq(w.completedSets(),0);eq(w.volume(),0.0);
    var e=w.exercises().get(0);
    eq(e.sets().get(0).weightKg(),20.0);eq(e.sets().get(1).weightKg(),null);
    var y=parser.parse("first set complete 20 kg 15 reps");
    eq(y.setNumber(),1);yes(y.completion());
    w=exec.execute(w,e.id(),y,true);yes(!w.canDiscardDraft());eq(w.completedSets(),1);eq(w.volume(),300.0);
    w=exec.execute(w,e.id(),parser.parse("second set 25kg 12 reps completed"),true);
    eq(w.completedSets(),2);eq(w.volume(),600.0);
    w=exec.execute(w,e.id(),parser.parse("same weight 10 reps completed"),true);eq(w.volume(),850.0);
    w=ed.finish(w);yes(w.finished());yes(!w.canDiscardDraft());eq(w.startedAt(),now);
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
    long day=86400000L;
    long from=java.time.LocalDate.of(2026,1,5).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli();
    var data=new ArrayList<Workout>();
    data.add(fixture(from-2*day,10,8));
    int[] offsets={0,3,7,14,18,21};
    double[] loads={15,18,20,20,20,20};
    for(int i=0;i<offsets.length;i++)data.add(fixture(from+offsets[i]*day,loads[i],8));
    var a=analytics.summarize(data,from,from+28*day).insights();
    eq(a.previousFromInclusive(),from-28*day);
    eq(a.previous().sessions(),1);eq(a.current().sessions(),6);eq(a.current().activeDays(),6);
    eq(a.current().completedSets(),18);eq(a.current().nonWarmupSets(),12);eq(a.current().warmupSets(),6);
    eq(a.current().rirSamples(),6);eq(a.current().averageRir(),2.0);
    eq(a.nonWarmupMuscleSets().get("Chest"),12);eq(a.previousNonWarmupMuscleSets().get("Chest"),2);
    eq(a.weeks().size(),4);eq(a.weeks().get(0).sessions(),2);yes(!a.weeks().get(0).partial());
    var trend=a.trends().get(0);eq(trend.matchedReps(),8);eq(trend.sessions(),6);
    eq(trend.firstLoad(),15.0);eq(trend.latestLoad(),20.0);eq(trend.lastThreeAverage(),20.0);yes(Math.abs(trend.priorThreeAverage()-53.0/3)<0.00001);yes(trend.flatRecentLoad());
    var gap=analytics.summarize(List.of(fixture(from,10,8),fixture(from+21*day,30,6)),from,from+28*day).insights();
    eq(gap.weeks().get(1).externalVolume(),0.0);yes(gap.trends().isEmpty());
    eq(analytics.summarize(data,from+day,from+28*day).insights().weeks().get(0).partial(),true);
    System.out.println("PASS: "+checks+" Java domain checks");
  }
  static Workout fixture(long date,double load,int reps){
    var ed=new WorkoutEditor(()->date);
    var w=ed.addExercise(ed.start("Chest"),"Chest","Bench Press",4,reps,load,90,"MANUAL");
    var id=w.exercises().get(0).id();
    w=ed.updateSet(w,id,1,load,reps,true,"MANUAL","WORKING",2);
    w=ed.updateSet(w,id,2,50.0,reps,true,"MANUAL","WARMUP",0);
    w=ed.updateSet(w,id,3,35.0,reps,true,"MANUAL","DROP",null);
    return w;
  }
}
