package io.liftlog.core;

import java.time.Instant;
import java.util.Locale;

/** Exactly the same observed statistics feed local and external report providers. */
public final class InsightsText {
    private InsightsText(){}
    public static String render(TrainingInsights i){
        if(i==null)return "";
        StringBuilder b=new StringBuilder("\nPeriod comparison (previous equal-length period begins ")
            .append(Instant.ofEpochMilli(i.previousFromInclusive())).append(" UTC)\n");
        period(b,"Current",i.current());period(b,"Previous",i.previous());
        if(i.previous().externalVolume()>0)b.append(String.format(Locale.ROOT,"External volume change: %+.1f%%.\n",(i.current().externalVolume()/i.previous().externalVolume()-1)*100));
        else b.append("No nonzero previous recorded external volume; percentage change unavailable.\n");
        b.append("Current non-warm-up sets by primary recorded muscle: ").append(i.nonWarmupMuscleSets())
         .append("\nPrevious non-warm-up sets by primary recorded muscle: ").append(i.previousNonWarmupMuscleSets()).append("\n");
        b.append("Muscle counts describe logged distribution, not a diagnosis of imbalance. Warm-up volume is included in overall external volume. RIR is self-reported, when supplied.\n");
        b.append("Weekly logged volume (week start UTC timestamp; partial weeks marked):\n");
        for(var w:i.weeks())b.append(String.format(Locale.ROOT,"%s: %d sessions, %d non-warm-up sets, %.1f kg-reps%s\n",Instant.ofEpochMilli(w.monday()),w.sessions(),w.nonWarmupSets(),w.externalVolume(),w.partial()?" (partial)":""));
        b.append("Matched-repetition trends (positive external load, working sets only; effort/technique not controlled):\n");
        for(var t:i.trends()){
            b.append(String.format(Locale.ROOT,"%s (%s), %d reps, %d sessions: %.1f to %.1f kg.",t.name(),t.muscle(),t.matchedReps(),t.sessions(),t.firstLoad(),t.latestLoad()));
            if(t.lastThreeAverage()!=null)b.append(String.format(Locale.ROOT," Last 3 mean %.1f kg.",t.lastThreeAverage()));
            if(t.priorThreeAverage()!=null)b.append(String.format(Locale.ROOT," Prior 3 mean %.1f kg.",t.priorThreeAverage()));
            if(t.flatRecentLoad())b.append(" Recent four comparable loads within 1% over at least 14 days; review context, not proof of a physiological plateau.");
            b.append("\n");
        }
        if(i.trends().isEmpty())b.append("Not enough repeated, same-rep working sets for a comparable trend.\n");
        return b.toString();
    }
    private static void period(StringBuilder b,String name,TrainingInsights.PeriodStats p){
        b.append(String.format(Locale.ROOT,"%s: %d sessions on %d training days; %d completed sets (%d warm-up, %d non-warm-up); %.1f kg-reps; ",name,p.sessions(),p.activeDays(),p.completedSets(),p.warmupSets(),p.nonWarmupSets(),p.externalVolume()));
        if(p.averageRir()==null)b.append("RIR not recorded.\n");
        else b.append(String.format(Locale.ROOT,"mean RIR %.1f from %d non-warm-up sets (not all sets necessarily recorded).\n",p.averageRir(),p.rirSamples()));
    }
}
