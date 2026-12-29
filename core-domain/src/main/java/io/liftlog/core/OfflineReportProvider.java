package io.liftlog.core;
import java.util.Locale;
import java.util.Objects;
public final class OfflineReportProvider implements AiProvider {
    private final TimeProvider clock;
    public OfflineReportProvider(TimeProvider clock){this.clock=Objects.requireNonNull(clock);}
    @Override public String name(){return "Offline analytics";}
    @Override public AnalysisReport generateReport(WorkoutSummary s){
        var b=new StringBuilder("Workout summary\n");
        if(s.sets()==0)b.append("No completed sets in the selected period. Log a workout to see insights.\n");
        else {
            b.append(String.format(Locale.ROOT,"%d sessions · %d completed sets · %d reps\n%,.1f kg-reps external volume · %d min finished-session training time\n\n",s.workouts(),s.sets(),s.reps(),s.volumeKg(),s.durationMinutes()));
            b.append("Training distribution\n");
            s.muscleSets().forEach((m,n)->b.append(m).append(": ").append(n).append(" sets\n"));
            b.append("\nExercise progression\n");
            for(var e:s.exercises()) {
                b.append(e.name()).append(": ");
                if(e.points().isEmpty()) b.append("no non-warmup load recorded.");
                else if(e.points().size()==1)b.append(String.format(Locale.ROOT,"%.1f kg × %d (one session; trend not established).", e.maxWeight(),e.bestRepsAtMax()));
                else {
                    var first=e.points().get(0);var last=e.points().get(e.points().size()-1);
                    b.append(String.format(Locale.ROOT,"first %.1f kg × %d → latest %.1f kg × %d.",first.weight(),first.reps(),last.weight(),last.reps()));
                    if(first.reps()!=last.reps())b.append(" Reps differ; compare equivalent efforts before judging strength.");
                }
                if(e.previousBestWeight()!=null&&e.maxWeight()>e.previousBestWeight()) b.append(" New highest recorded external load in this comparison.");
                b.append("\n");
            }
            b.append(InsightsText.render(s.insights()));
            b.append("\nNext: review training distribution against your goals and compare like-for-like sets over multiple sessions.");
        }
        return new AnalysisReport(name(),clock.epochMillis(),b.toString());
    }
}
