package io.liftlog.core;

import java.util.*;

/** Observed statistics only. A flat matched-rep load is not a diagnosis of a plateau. */
public record TrainingInsights(long previousFromInclusive, PeriodStats current, PeriodStats previous,
                               List<WeekStats> weeks, Map<String,Integer> nonWarmupMuscleSets,
                               Map<String,Integer> previousNonWarmupMuscleSets, List<ExerciseTrend> trends) {
    public TrainingInsights {
        weeks=Collections.unmodifiableList(new ArrayList<>(weeks));
        nonWarmupMuscleSets=Collections.unmodifiableMap(new TreeMap<>(nonWarmupMuscleSets));
        previousNonWarmupMuscleSets=Collections.unmodifiableMap(new TreeMap<>(previousNonWarmupMuscleSets));
        trends=Collections.unmodifiableList(new ArrayList<>(trends));
    }
    public record PeriodStats(int sessions,int activeDays,int completedSets,int nonWarmupSets,int warmupSets,
                              double externalVolume,int rirSamples,Double averageRir) {}
    public record WeekStats(long monday,int sessions,int nonWarmupSets,double externalVolume,boolean partial) {}
    public record ExerciseTrend(String name,String muscle,int matchedReps,int sessions,long firstDate,long latestDate,
                                double firstLoad,double latestLoad, Double lastThreeAverage,Double priorThreeAverage,
                                boolean flatRecentLoad) {}
}
