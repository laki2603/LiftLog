package io.liftlog.core;

import java.util.*;
import java.util.regex.*;
import static io.liftlog.core.VoiceCommand.Action.*;

/** Deliberately conservative parser; every mutation is previewed before execution. */
public final class RuleBasedVoiceParser implements VoiceCommandParser {
    private final ExerciseCatalog catalog;
    public RuleBasedVoiceParser(ExerciseCatalog catalog) { this.catalog=Objects.requireNonNull(catalog); }
    static String normalize(String s) {
        String v=s.toLowerCase(Locale.ROOT).replaceAll("[,;!?:]"," ").replaceAll("\\s+"," ").trim();
        String[][] nums={{"one","1"},{"two","2"},{"three","3"},{"four","4"},{"five","5"},{"six","6"},{"seven","7"},{"eight","8"},{"nine","9"},{"ten","10"},{"twenty","20"},{"thirty","30"},{"sixty","60"},{"ninety","90"}};
        for(var e:nums) v=v.replaceAll("\\b"+e[0]+"\\b",e[1]);
        return v;
    }
    private static Integer intGroup(String regex,String v) {
        var m=Pattern.compile(regex).matcher(v);
        if(!m.find()) return null;
        try {return Integer.valueOf(m.group(1));} catch(NumberFormatException e){return null;}
    }
    private static Integer seconds(String v) {
        Integer m=intGroup("(\\d+)\\s*[- ]?\\s*(?:minutes?|mins?)\\b",v), s=intGroup("(\\d+)\\s*[- ]?\\s*(?:seconds?|secs?)\\b",v);
        if(m==null&&s==null)return null;
        long total=(m==null?0L:60L*m)+(s==null?0:s);
        return total>3600||total<1?null:(int)total;
    }
    @Override public VoiceCommand parse(String transcript) {
        Objects.requireNonNull(transcript);
        String v=normalize(transcript);
        String muscle=java.util.Arrays.asList("chest","back","legs","shoulders","biceps","triceps","core").stream().filter(m->v.matches(".*\\b"+m+"\\b.*")).map(m->m.substring(0,1).toUpperCase(Locale.ROOT)+m.substring(1)).findFirst().orElse(null);
        ExerciseCatalog.Entry entry=catalog.entries().stream().filter(e->e.aliases().stream().anyMatch(v::contains)).max(Comparator.comparingInt(e->e.aliases().stream().filter(v::contains).mapToInt(String::length).max().orElse(0))).orElse(null);
        String exercise=entry==null?null:entry.name();
        if(entry!=null&&muscle==null)muscle=entry.muscle();
        Integer count=intGroup("(\\d+)\\s*sets\\b",v);
        // Accept “15 reps 3 set 1set 20kg”, a common singular-set transcription.
        if(count==null) count=intGroup("(?:reps?|repetitions?)\\s+(\\d+)\\s*set\\b",v);
        Integer n=intGroup("\\bset\\s*(\\d+)\\b",v);
        if(v.matches(".*\\bfirst set\\b.*"))n=1;
        else if(v.matches(".*\\bsecond set\\b.*"))n=2;
        else if(v.matches(".*\\bthird set\\b.*"))n=3;
        else if(v.matches(".*\\bfourth set\\b.*"))n=4;
        else {Integer before=intGroup("\\b(\\d+)(?:st|nd|rd|th)\\s*set\\b",v); if(before!=null)n=before;}
        if(count!=null&&exercise!=null&&n==null) n=intGroup("(\\d+)set\\b",v);
        Integer reps=intGroup("(\\d+)\\s*(?:reps?|repetitions?)\\b",v);
        var wm=Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(kg|kgs|kilograms?|lbs?|pounds?)\\b").matcher(v);
        Double weight=null;
        if(wm.find()) {try {weight=Double.valueOf(wm.group(1)); if(wm.group(2).startsWith("lb")||wm.group(2).startsWith("pound"))weight=Math.round(weight*0.45359237*100.0)/100.0;}catch(NumberFormatException ignored){}}
        boolean done=v.matches(".*\\b(?:complete|completed|done|finished)\\b.*");
        Integer secs=seconds(v);
        VoiceCommand.Action action=UNKNOWN;
        if(v.startsWith("finish workout")||v.startsWith("end workout"))action=FINISH;
        else if(v.contains("pause timer")||v.contains("pause break"))action=TIMER_PAUSE;
        else if(v.contains("resume timer")||v.contains("resume break"))action=TIMER_RESUME;
        else if(v.contains("reset timer")||v.contains("skip break"))action=TIMER_RESET;
        else if(v.startsWith("add")&&secs!=null)action=TIMER_EXTEND;
        else if((v.contains("break")||v.contains("timer")||v.contains("rest"))&&(v.contains("start")||secs!=null))action=TIMER_START;
        else if(v.startsWith("next exercise"))action=NEXT;
        else if(v.contains("show")&&v.contains("progress"))action=PROGRESS;
        else if(v.contains("show")&&(v.contains("history")||v.contains("last workout")))action=HISTORY;
        else if(v.contains("analyze")||v.contains("analyse")||v.contains("report"))action=REPORT;
        else if(v.matches(".*\\badd (?:1 |another )?(?:more )?set\\b.*"))action=ADD_SET;
        else if(exercise!=null&&(count!=null||v.startsWith("add")|| (muscle!=null&&v.contains("day"))))action=ADD_EXERCISE;
        else if(reps!=null||weight!=null||n!=null)action=RECORD_SET;
        else if(exercise!=null)action=ADD_EXERCISE;
        else if(v.contains("workout")||v.contains("day"))action=START;
        return new VoiceCommand(action,muscle,exercise,count,n,reps,weight,done,secs,transcript);
    }
}
