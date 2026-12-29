package io.liftlog.core;

import java.util.List;
import java.util.Objects;

public record WorkoutExercise(String id, String muscle, String name, int restSeconds, String notes, List<WorkoutSet> sets) {
    public WorkoutExercise {
        Objects.requireNonNull(id);
        muscle = clean(muscle, "muscle", 60);
        name = clean(name, "exercise", 120);
        if (restSeconds < 15 || restSeconds > 3600) throw new IllegalArgumentException("Rest must be 15–3600 seconds");
        notes = notes == null ? "" : notes;
        if (notes.length()>2000) throw new IllegalArgumentException("Exercise notes too long");
        sets = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
        if (sets.size()>100 || sets.stream().map(WorkoutSet::id).distinct().count()!=sets.size()) throw new IllegalArgumentException("Invalid sets");
        for(int i=0;i<sets.size();i++) if(sets.get(i).number()!=i+1) throw new IllegalArgumentException("Set numbers must be consecutive");
    }
    static String clean(String text,String label,int max) {
        if(text==null || text.trim().isEmpty() || text.trim().length()>max) throw new IllegalArgumentException("Invalid "+label);
        return text.trim();
    }
    public WorkoutExercise withSets(List<WorkoutSet> s) { return new WorkoutExercise(id,muscle,name,restSeconds,notes,s); }
}
