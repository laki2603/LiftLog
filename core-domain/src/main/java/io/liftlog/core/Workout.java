package io.liftlog.core;

import java.util.List;
import java.util.Objects;

public record Workout(String id, String title, long startedAt, Long endedAt, long updatedAt, String notes, List<WorkoutExercise> exercises) {
    public Workout {
        Objects.requireNonNull(id);
        title = WorkoutExercise.clean(title,"workout title",100);
        if (startedAt < 0 || updatedAt < 0 || (endedAt != null && endedAt < startedAt)) throw new IllegalArgumentException("Invalid session dates");
        notes = notes == null ? "" : notes;
        if(notes.length()>4000) throw new IllegalArgumentException("Session notes too long");
        exercises = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        if(exercises.size()>100 || exercises.stream().map(WorkoutExercise::id).distinct().count()!=exercises.size()) throw new IllegalArgumentException("Invalid exercises");
        long setCount=exercises.stream().mapToLong(e->e.sets().size()).sum();
        if(exercises.stream().flatMap(e->e.sets().stream()).map(WorkoutSet::id).distinct().count()!=setCount) throw new IllegalArgumentException("Duplicate set id");
    }
    public boolean finished() { return endedAt!=null; }
    public int completedSets() { return exercises.stream().mapToInt(e->(int)e.sets().stream().filter(WorkoutSet::completed).count()).sum(); }
    /** Safe discard affordance: never drop completed training through Back. */
    public boolean canDiscardDraft() { return !finished() && completedSets()==0; }
    public double volume() { return exercises.stream().flatMap(e->e.sets().stream()).mapToDouble(WorkoutSet::volume).sum(); }
    public Workout withExercises(List<WorkoutExercise> values,long now) { return new Workout(id,title,startedAt,endedAt,now,notes,values); }
}
