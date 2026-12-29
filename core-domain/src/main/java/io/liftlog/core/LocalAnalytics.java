package io.liftlog.core;
import java.time.*;
import java.util.*;

/** Deterministic analysis. No invented estimates. Epley estimate only for working sets <=10 reps. */
public final class LocalAnalytics implements AnalyticsEngine {
    private final ZoneId zone;
    public LocalAnalytics(ZoneId zone) { this.zone=Objects.requireNonNull(zone); }
    @Override public WorkoutSummary summarize(List<Workout> workouts,long from,long to) {
        if(from>=to)throw new IllegalArgumentException("Invalid dates");
        var sorted=new ArrayList<>(workouts); sorted.sort(Comparator.comparingLong(Workout::startedAt));
        Map<String,Integer> muscles=new TreeMap<>();
        Map<String,MutableExercise> history=new LinkedHashMap<>();
        Map<Long,Double> volumes=new TreeMap<>();
        int sessions=0,sets=0,reps=0; double volume=0; long duration=0;
        for(var w:sorted) {
            if(w.startedAt()>=to)continue;
            boolean in=w.startedAt()>=from;
            if(in&&w.completedSets()>0) {
                sessions++;
                if(w.endedAt()!=null)duration+=Math.max(0,w.endedAt()-w.startedAt());
            }
            for(var e:w.exercises()) {
                String key=e.muscle().toLowerCase(Locale.ROOT)+"|"+e.name().toLowerCase(Locale.ROOT);
                var x=history.computeIfAbsent(key,k->new MutableExercise(e.name(),e.muscle()));
                WorkoutSet best=null;
                for(var s:e.sets()) {
                    if(!s.completed())continue;
                    if(!in){if(!"WARMUP".equals(s.type()))x.previous=x.previous==null?s.weightKg():Math.max(x.previous,s.weightKg());continue;}
                    sets++; reps+=s.actualReps(); volume+=s.volume();
                    muscles.merge(e.muscle(),1,Integer::sum);
                    long day=Instant.ofEpochMilli(w.startedAt()).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli();
                    volumes.merge(day,s.volume(),Double::sum);
                    x.sets++;x.reps+=s.actualReps();x.volume+=s.volume();
                    if(!"WARMUP".equals(s.type())) {
                        if(x.max< s.weightKg() || (x.max==s.weightKg()&&x.bestReps<s.actualReps())) {x.max=s.weightKg();x.bestReps=s.actualReps();}
                        if(s.weightKg()>0&&s.actualReps()<=10) {
                            double estimate=s.actualReps()==1?s.weightKg():s.weightKg()*(1+s.actualReps()/30.0);
                            x.est=x.est==null?estimate:Math.max(x.est,estimate);
                        }
                        if(best==null||s.weightKg()>best.weightKg()||(s.weightKg().equals(best.weightKg())&&s.actualReps()>best.actualReps()))best=s;
                    }
                }
                if(in&&best!=null)x.points.add(new WorkoutSummary.StrengthPoint(w.startedAt(),best.weightKg(),best.actualReps()));
            }
        }
        var rows=history.values().stream().filter(x->x.sets>0).map(x->new WorkoutSummary.ExerciseProgress(x.name,x.muscle,x.sets,x.reps,x.volume,x.max,x.bestReps,x.est,x.previous,java.util.Collections.unmodifiableList(new java.util.ArrayList<>(x.points)))).collect(java.util.stream.Collectors.toList());
        var days=volumes.entrySet().stream().map(e->new WorkoutSummary.DayVolume(e.getKey(),e.getValue())).collect(java.util.stream.Collectors.toList());
        return new WorkoutSummary(from,to,sessions,sets,reps,volume,duration/60000,Collections.unmodifiableMap(muscles),rows,days,new AdvancedAnalytics(zone).analyze(sorted,from,to));
    }
    private static final class MutableExercise {
        final String name,muscle; int sets,reps,bestReps;double volume,max;Double est,previous;
        final List<WorkoutSummary.StrengthPoint> points=new ArrayList<>();
        MutableExercise(String n,String m){name=n;muscle=m;}
    }
}
