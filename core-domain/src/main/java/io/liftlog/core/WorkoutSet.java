package io.liftlog.core;

import java.util.Objects;
import java.util.UUID;

/** Planned values are not treated as completed training. Weight is canonical kg. */
public record WorkoutSet(String id, int number, Integer targetReps, Double weightKg,
                         Integer actualReps, Long completedAt, String source,
                         String type, Integer rir) {
    public WorkoutSet {
        Objects.requireNonNull(id, "set id");
        if (id.trim().isEmpty() || number < 1 || number > 100) throw new IllegalArgumentException("Invalid set");
        checkReps(targetReps); checkReps(actualReps);
        if (weightKg != null && (!Double.isFinite(weightKg) || weightKg < 0 || weightKg > 2000))
            throw new IllegalArgumentException("Weight must be 0–2000 kg");
        if (completedAt != null && (weightKg == null || actualReps == null || completedAt < 0))
            throw new IllegalArgumentException("Completed sets require weight and actual reps");
        if (rir != null && (rir < 0 || rir > 10)) throw new IllegalArgumentException("RIR must be 0–10");
        source = source == null ? "MANUAL" : source;
        type = type == null ? "WORKING" : type;
        if (!java.util.Arrays.asList("MANUAL","VOICE","TEMPLATE","IMPORT").contains(source)) throw new IllegalArgumentException("Invalid input source");
        if (!java.util.Arrays.asList("WORKING","WARMUP","DROP").contains(type)) throw new IllegalArgumentException("Invalid set type");
    }
    private static void checkReps(Integer reps) {
        if (reps != null && (reps < 1 || reps > 1000)) throw new IllegalArgumentException("Reps must be 1–1000");
    }
    public static WorkoutSet planned(int number, Integer target, Double weight, String source) {
        return new WorkoutSet(UUID.randomUUID().toString(),number,target,weight,null,null,source,"WORKING",null);
    }
    public boolean completed() { return completedAt != null; }
    public double volume() { return completed() ? weightKg * actualReps : 0; }
    public WorkoutSet withValues(Double weight,Integer reps,boolean done,long now,String input,String setType,Integer effort) {
        return new WorkoutSet(id,number,targetReps,weight,reps,done?(completedAt==null?now:completedAt):null,input,setType,effort);
    }
    public WorkoutSet renumber(int n) { return new WorkoutSet(id,n,targetReps,weightKg,actualReps,completedAt,source,type,rir); }
}
