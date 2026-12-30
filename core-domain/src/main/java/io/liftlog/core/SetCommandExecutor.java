package io.liftlog.core;

import java.util.Objects;

/** Resolves a stable, reviewable destination before editing a workout. */
public final class SetCommandExecutor {
    private final WorkoutEditor editor;
    public SetCommandExecutor(WorkoutEditor editor) {this.editor=Objects.requireNonNull(editor);}

    public record Plan(VoiceCommand.Action action,String workoutTitle,String exerciseId,String exerciseName,
                       Integer setNumber,Integer plannedSets,WorkoutSet previousSet) {}

    public Plan prepare(Workout w,String selectedExerciseId,VoiceCommand cmd) {
        var action=cmd.action();
        if(w!=null&&w.finished())throw new IllegalArgumentException("Open an active workout before voice logging");
        String title=w==null?(cmd.muscle()==null?"Workout":cmd.muscle()+" day"):w.title();
        if(action==VoiceCommand.Action.START){
            if(w!=null)throw new IllegalArgumentException("A workout is already active. Finish or resume it; use Add exercise to add an exercise.");
            return new Plan(action,cmd.sessionTitle()==null?title:cmd.sessionTitle(),null,null,null,null,null);
        }
        if(action==VoiceCommand.Action.FINISH){
            if(w==null||w.completedSets()==0)throw new IllegalArgumentException("Complete at least one set in an active workout before finishing");
            return new Plan(action,title,null,null,null,null,null);
        }
        if(action==VoiceCommand.Action.ADD_EXERCISE)return newExercise(title,cmd);
        if(action!=VoiceCommand.Action.ADD_SET&&action!=VoiceCommand.Action.RECORD_SET)throw new IllegalArgumentException("Not a workout command");
        // Named commands NEVER fall back to the selected exercise.
        WorkoutExercise target=null;
        if(w!=null){
            if(cmd.exercise()!=null){
                var matches=w.exercises().stream().filter(e->e.name().equalsIgnoreCase(cmd.exercise())).collect(java.util.stream.Collectors.toList());
                if(matches.size()>1){
                    target=matches.stream().filter(e->e.id().equals(selectedExerciseId)).findFirst()
                        .orElseThrow(()->new IllegalArgumentException("Several exercises have this name. Tap the intended exercise first."));
                }else if(matches.size()==1)target=matches.get(0);
            }else target=w.exercises().stream().filter(e->e.id().equals(selectedExerciseId)).findFirst().orElse(null);
        }
        if(target==null&&cmd.exercise()!=null&&action==VoiceCommand.Action.RECORD_SET)return newExercise(title,cmd);
        if(target==null)throw new IllegalArgumentException("Select or add the intended exercise first");
        if(action==VoiceCommand.Action.ADD_SET){
            if(target.sets().size()>=100)throw new IllegalArgumentException("Maximum 100 sets");
            return new Plan(action,title,target.id(),target.name(),target.sets().size()+1,null,null);
        }
        // Skip completed AND already-populated draft sets. Explicit numbered edits remain possible.
        int n=cmd.setNumber()!=null?cmd.setNumber():target.sets().stream()
            .filter(s->!s.completed()&&s.weightKg()==null&&s.actualReps()==null)
            .mapToInt(WorkoutSet::number).findFirst().orElseThrow(()->new IllegalArgumentException("No empty sets. Say 'add set' or specify the draft set number."));
        if(n<1||n>target.sets().size())throw new IllegalArgumentException("Set not found. Add a set first.");
        var old=target.sets().get(n-1);
        if(old.completed())throw new IllegalArgumentException("Set "+n+" is already completed. Edit it manually or log a different set.");
        if(cmd.weightKg()==null&&cmd.reps()==null&&!cmd.completion()&&!cmd.transcript().toLowerCase(java.util.Locale.ROOT).contains("same weight"))
            throw new IllegalArgumentException("Specify weight, repetitions or completion");
        return new Plan(action,title,target.id(),target.name(),n,null,old);
    }
    private static Plan newExercise(String title,VoiceCommand cmd){
        String name=Objects.requireNonNull(cmd.exercise(),"Exercise required");
        int count=cmd.sets()==null?3:cmd.sets();
        if(count<1||count>100)throw new IllegalArgumentException("Sets must be 1–100");
        int n=cmd.setNumber()==null?1:cmd.setNumber();
        if(n<1||n>count)throw new IllegalArgumentException("Set number exceeds planned sets");
        return new Plan(VoiceCommand.Action.ADD_EXERCISE,title,null,name,n,count,null);
    }
    public Workout execute(Workout w,String selectedExerciseId,VoiceCommand cmd,boolean confirmCompletion){
        return execute(w,selectedExerciseId,cmd,confirmCompletion,90);
    }
    public Workout execute(Workout w,String selectedExerciseId,VoiceCommand cmd,boolean confirmCompletion,int defaultRest) {
        Plan plan=prepare(w,selectedExerciseId,cmd);
        if(plan.action()==VoiceCommand.Action.START)return editor.start(plan.workoutTitle());
        if(plan.action()==VoiceCommand.Action.FINISH)return editor.finish(w);
        if(w==null)w=editor.start(plan.workoutTitle());
        if(plan.action()==VoiceCommand.Action.ADD_EXERCISE) {
            var next=editor.addExercise(w,cmd.muscle()==null?"Other":cmd.muscle(),plan.exerciseName(),plan.plannedSets(),cmd.reps(),null,defaultRest,"VOICE");
            var e=next.exercises().get(next.exercises().size()-1);
            if(cmd.weightKg()!=null||confirmCompletion)
                return editor.updateSet(next,e.id(),plan.setNumber(),cmd.weightKg(),cmd.reps(),confirmCompletion,"VOICE","WORKING",null);
            return next;
        }
        if(plan.action()==VoiceCommand.Action.ADD_SET)return editor.addSet(w,plan.exerciseId(),false);
        var target=w.exercises().stream().filter(e->e.id().equals(plan.exerciseId())).findFirst().orElseThrow();
        int n=plan.setNumber();
        var old=plan.previousSet();
        Double weight=cmd.weightKg()==null?old.weightKg():cmd.weightKg();
        if(weight==null&&cmd.transcript().toLowerCase(java.util.Locale.ROOT).contains("same weight")&&n>1)weight=target.sets().get(n-2).weightKg();
        // A target rep count is a plan, not observed repetitions.
        Integer reps=cmd.reps()==null?old.actualReps():cmd.reps();
        return editor.updateSet(w,target.id(),n,weight,reps,confirmCompletion,"VOICE",old.type(),old.rir());
    }
}
