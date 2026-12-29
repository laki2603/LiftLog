package io.liftlog.core;
import java.util.List;
import java.util.Map;
public record WorkoutSummary(long fromInclusive,long toExclusive,int workouts,int sets,int reps,double volumeKg,long durationMinutes,
                              Map<String,Integer> muscleSets,List<ExerciseProgress> exercises,List<DayVolume> days) {
    public record ExerciseProgress(String name,String muscle,int sets,int reps,double volumeKg,double maxWeight,
                                   int bestRepsAtMax,Double estimated1Rm,Double previousBestWeight,List<StrengthPoint> points) {}
    public record StrengthPoint(long date,double weight,int reps) {}
    public record DayVolume(long date,double volumeKg) {}
}
