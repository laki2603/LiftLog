package io.liftlog.core;

import java.util.Objects;

/** Shared use case: no UI or speech dependency. Unknown values stay unknown. */
public final class SetCommandExecutor {
    private final WorkoutEditor editor;
    public SetCommandExecutor(WorkoutEditor editor) {this.editor=Objects.requireNonNull(editor);}
    public Workout execute(Workout w,String selectedExerciseId,VoiceCommand cmd, boolean confirmCompletion) {
        if(cmd.action()==VoiceCommand.Action.START) return w==null?editor.start(cmd.muscle()==null?"Workout":cmd.muscle()+" day"):w;
        if(w==null)w=editor.start(cmd.muscle()==null?"Workout":cmd.muscle()+" day");
        if(cmd.action()==VoiceCommand.Action.ADD_EXERCISE) {
            var next=editor.addExercise(w,cmd.muscle()==null?"Other":cmd.muscle(),Objects.requireNonNull(cmd.exercise(),"Exercise required"),cmd.sets()==null?3:cmd.sets(),cmd.reps(),null,90,"VOICE");
            var e=next.exercises().get(next.exercises().size()-1);
            if(cmd.weightKg()!=null||confirmCompletion) {
                int i=cmd.setNumber()==null?1:cmd.setNumber();
                return editor.updateSet(next,e.id(),i,cmd.weightKg(),cmd.reps(),confirmCompletion,"VOICE","WORKING",null);
            }
            return next;
        }
        if(cmd.action()==VoiceCommand.Action.FINISH)return editor.finish(w);
        if(cmd.action()!=VoiceCommand.Action.ADD_SET && cmd.action()!=VoiceCommand.Action.RECORD_SET)throw new IllegalArgumentException("Not a workout command");
        var target=w.exercises().stream().filter(e->cmd.exercise()!=null?e.name().equalsIgnoreCase(cmd.exercise()):e.id().equals(selectedExerciseId)).reduce((a,b)->b)
            .orElseThrow(()->new IllegalArgumentException("Select or add an exercise first"));
        if(cmd.action()==VoiceCommand.Action.ADD_SET)return editor.addSet(w,target.id());
        int n=cmd.setNumber()!=null?cmd.setNumber():target.sets().stream().filter(s->!s.completed()).mapToInt(WorkoutSet::number).findFirst().orElseThrow(()->new IllegalArgumentException("All sets completed. Add another set."));
        if(n<1||n>target.sets().size())throw new IllegalArgumentException("Set not found");
        var old=target.sets().get(n-1);
        Double weight=cmd.weightKg()==null?old.weightKg():cmd.weightKg();
        if(weight==null&&cmd.transcript().toLowerCase(java.util.Locale.ROOT).contains("same weight")&&n>1)weight=target.sets().get(n-2).weightKg();
        Integer reps=cmd.reps()==null?(old.actualReps()==null?old.targetReps():old.actualReps()):cmd.reps();
        return editor.updateSet(w,target.id(),n,weight,reps,confirmCompletion||old.completed(),"VOICE",old.type(),old.rir());
    }
}
