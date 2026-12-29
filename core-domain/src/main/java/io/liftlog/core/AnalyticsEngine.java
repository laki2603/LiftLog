package io.liftlog.core;
import java.util.List;
/** fromInclusive/toExclusive use epoch milliseconds; only completed sets count. */
public interface AnalyticsEngine { WorkoutSummary summarize(List<Workout> workouts,long fromInclusive,long toExclusive); }
