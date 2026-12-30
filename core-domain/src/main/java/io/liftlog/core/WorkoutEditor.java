package io.liftlog.core;

import java.util.*;
import java.util.function.UnaryOperator;

/** Pure immutable domain operations shared by the mobile UI and voice command executor. */
public final class WorkoutEditor {
    private final TimeProvider clock;
    public WorkoutEditor(TimeProvider clock) { this.clock=Objects.requireNonNull(clock); }
    public Workout start(String title) {
        long now=clock.epochMillis();
        return new Workout(UUID.randomUUID().toString(),title,now,null,now,"",java.util.Arrays.asList());
    }
    public Workout finish(Workout w) {
        long now=clock.epochMillis();
        if(w.completedSets()==0) throw new IllegalStateException("Complete at least one set before finishing");
        if(w.finished()) return w;
        return new Workout(w.id(),w.title(),w.startedAt(),Math.max(now,w.startedAt()),now,w.notes(),w.exercises());
    }
    public Workout metadata(Workout w,String title,long date,String notes) {
        Long end=w.endedAt()==null?null:date+Math.max(0,w.endedAt()-w.startedAt());
        long shift=date-w.startedAt();
        var moved=w.exercises().stream().map(e->e.withSets(e.sets().stream().map(s->new WorkoutSet(s.id(),s.number(),s.targetReps(),s.weightKg(),s.actualReps(),s.completedAt()==null?null:Math.max(0,s.completedAt()+shift),s.source(),s.type(),s.rir())).collect(java.util.stream.Collectors.toList()))).collect(java.util.stream.Collectors.toList());
        return new Workout(w.id(),title,date,end,clock.epochMillis(),notes,moved);
    }
    public Workout addExercise(Workout w,String muscle,String name,int count,Integer target,Double firstWeight,int rest,String source) {
        if(count<1||count>100) throw new IllegalArgumentException("Sets must be 1–100");
        var sets=new ArrayList<WorkoutSet>();
        for(int i=1;i<=count;i++) sets.add(WorkoutSet.planned(i,target,i==1?firstWeight:null,source));
        var all=new ArrayList<>(w.exercises());
        all.add(new WorkoutExercise(UUID.randomUUID().toString(),muscle,name,rest,"",sets));
        return w.withExercises(all,clock.epochMillis());
    }
    public Workout repeat(Workout previous) {
        var w=start(previous.title());
        for(var e:previous.exercises()) {
            var created=addExercise(w,e.muscle(),e.name(),Math.max(1,e.sets().size()),null,null,e.restSeconds(),"TEMPLATE");
            var target=created.exercises().get(created.exercises().size()-1);
            var newSets=new ArrayList<WorkoutSet>();
            for(var old:e.sets()) newSets.add(WorkoutSet.planned(old.number(),old.actualReps()!=null?old.actualReps():old.targetReps(),old.weightKg(),"TEMPLATE"));
            w=editExercise(created,target.id(),x->x.withSets(newSets.isEmpty()?target.sets():newSets));
        }
        return w;
    }
    public Workout editExercise(Workout w,String exerciseId,UnaryOperator<WorkoutExercise> change) {
        var all=new ArrayList<WorkoutExercise>(); boolean found=false;
        for(var e:w.exercises()) {
            if(e.id().equals(exerciseId)) { all.add(change.apply(e));found=true; } else all.add(e);
        }
        if(!found) throw new IllegalArgumentException("Exercise not found");
        return w.withExercises(all,clock.epochMillis());
    }
    public Workout removeExercise(Workout w,String eId) {
        return w.withExercises(w.exercises().stream().filter(e->!e.id().equals(eId)).collect(java.util.stream.Collectors.toList()),clock.epochMillis());
    }
    public Workout addSet(Workout w,String eId) { return addSet(w,eId,true); }
    public Workout addSet(Workout w,String eId,boolean reusePreviousWeight) {
        return editExercise(w,eId,e->{
            var sets=new ArrayList<>(e.sets());
            var last=sets.isEmpty()?null:sets.get(sets.size()-1);
            sets.add(WorkoutSet.planned(sets.size()+1,last==null?null:(last.actualReps()!=null?last.actualReps():last.targetReps()),last==null||!reusePreviousWeight?null:last.weightKg(),reusePreviousWeight?"TEMPLATE":"VOICE"));
            return e.withSets(sets);
        });
    }
    public Workout updateSet(Workout w,String eId,int number,Double weight,Integer reps,boolean done,String source,String type,Integer rir) {
        return editExercise(w,eId,e->{
            if(number<1||number>e.sets().size()) throw new IllegalArgumentException("Set not found");
            var sets=new ArrayList<>(e.sets()); var old=sets.get(number-1);
            sets.set(number-1,old.withValues(weight,reps,done,clock.epochMillis(),source,type,rir));
            return e.withSets(sets);
        });
    }
    public Workout removeSet(Workout w,String eId,int n) {
        return editExercise(w,eId,e->{
            if(n<1||n>e.sets().size()) throw new IllegalArgumentException("Set not found");
            var a=new ArrayList<>(e.sets()); a.remove(n-1);
            for(int i=0;i<a.size();i++) a.set(i,a.get(i).renumber(i+1));
            return e.withSets(a);
        });
    }
}
