package io.liftlog.core;
import java.time.Instant;
import java.util.Locale;
public final class ReportPrompt {
    private ReportPrompt(){}
    /** No personal identifiers, photos, notes, or credentials are included. */
    public static String compose(WorkoutSummary s) {
        var b=new StringBuilder("Analyze the following recorded workout statistics. Use only supplied observations. Separate measured volume, strength proxies, consistency and muscle distribution. Compare like-for-like reps and weights; do not infer recovery, injury or causality. Identify uncertainty, avoid medical advice, and propose practical optional next steps. Return short sections with factual numbers.\n");
        b.append("Period UTC: ").append(Instant.ofEpochMilli(s.fromInclusive())).append(" to ").append(Instant.ofEpochMilli(s.toExclusive())).append(" (exclusive)\n");
        b.append(String.format(Locale.ROOT,"Sessions with completed sets: %d; completed sets: %d; reps: %d; lifting volume (kg x reps): %.2f; finished-session minutes: %d.\n",s.workouts(),s.sets(),s.reps(),s.volumeKg(),s.durationMinutes()));
        b.append("Completed sets by primary muscle: ").append(s.muscleSets()).append("\n");
        for(var e:s.exercises()) {
            b.append(String.format(Locale.ROOT,"%s (%s): %d sets, %.2f kg-reps, heaviest non-warmup recorded %.2f kg at %d reps; earlier recorded maximum %s. Best working/drop set per session (epoch,kg,reps): ",e.name(),e.muscle(),e.sets(),e.volumeKg(),e.maxWeight(),e.bestRepsAtMax(),e.previousBestWeight()==null?"not recorded":e.previousBestWeight().toString()));
            for(var p:e.points())b.append(String.format(Locale.ROOT,"(%d,%.2f,%d) ",p.date(),p.weight(),p.reps()));
            b.append("\n");
        }
        b.append(InsightsText.render(s.insights()));
        b.append("Note: bodyweight-only sets recorded at zero external kg do not contribute to lifting volume. Heaviest-load changes are not necessarily strength changes.");
        return b.toString();
    }
}
