package io.liftlog.core;

import java.util.*;
import java.util.regex.*;
import static io.liftlog.core.VoiceCommand.Action.*;

/** Conservative grammar: an unrecognized exercise name must never become a selected-exercise edit. */
public final class RuleBasedVoiceParser implements VoiceCommandParser {
    private final ExerciseCatalog catalog;
    private static final String MUSCLES="chest|back|legs|shoulders|biceps|triceps|core|other";
    private static final Pattern ADD_NAMED=Pattern.compile("^(?:please )?(?:add|had|ad)\\s+(?:(?:a|an|new)\\s+)*(?:(?:workout|exercise)\\s*(?:called|named)?\\s+)?(.+)$");
    private static final Pattern START_NAMED=Pattern.compile("^(?:please )?(?:start|begin|create)\\s+(?:(?:a|an|new)\\s+)*(?:workout|session)\\s*(?:(?:called|named)\\s+)?(.*)$");
    private static final Pattern WEIGHT=Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(kg|kgs|kilograms?|kilos?|lbs?|pounds?)\\b");
    private static final Pattern REPS=Pattern.compile("(\\d+)\\s*(?:reps?|repetitions?)\\b");
    private static final Pattern COUNT=Pattern.compile("(\\d+)\\s*sets\\b");
    public RuleBasedVoiceParser(ExerciseCatalog catalog) { this.catalog=Objects.requireNonNull(catalog); }
    static String normalize(String s) {
        String v=s.toLowerCase(Locale.ROOT).replaceAll("[,;!?:]"," ").replaceAll("[.]$","").replaceAll("\\s+"," ").trim();
        v=v.replaceAll("\\b(?:dumble|dumbel|dumbel[l]?|dumb bell|dumbell|dumb bells|dumbbells)\\b","dumbbell");
        String[][] nums={{"one","1"},{"two","2"},{"three","3"},{"four","4"},{"five","5"},{"six","6"},{"seven","7"},{"eight","8"},{"nine","9"},{"ten","10"},{"eleven","11"},{"twelve","12"},{"fifteen","15"},{"twenty five","25"},{"twenty","20"},{"thirty","30"},{"forty","40"},{"fifty","50"},{"sixty","60"},{"ninety","90"}};
        for(var e:nums) v=v.replaceAll("\\b"+e[0]+"\\b",e[1]);
        return v;
    }
    private static boolean multiple(Pattern p,String v){var m=p.matcher(v);return m.find()&&m.find();}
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
    private static boolean phrase(String v,String alias) {return Pattern.compile("(?<![\\p{L}\\p{N}])"+Pattern.quote(alias)+"(?![\\p{L}\\p{N}])").matcher(v).find();}
    private record Match(ExerciseCatalog.Entry entry,String alias){}
    private Match match(String v){
        Match best=null;
        for(var e:catalog.entries()){
            var names=new ArrayList<>(e.aliases());names.add(e.name());
            for(String a:names){
                String alias=normalize(a);
                if(!alias.isBlank()&&phrase(v,alias)&&(best==null||alias.length()>best.alias().length()))best=new Match(e,alias);
            }
        }
        return best;
    }
    private static String removePhrase(String v,String alias){return v.replaceFirst("(?<![\\p{L}\\p{N}])"+Pattern.quote(alias)+"(?![\\p{L}\\p{N}])"," ");}
    private static String title(String v){
        v=v.trim().replaceAll("\\s+"," ");
        return v.isEmpty()?v:v.substring(0,1).toUpperCase(Locale.ROOT)+v.substring(1);
    }
    // Metrics and known control words are the only things permitted after removing an exercise name.
    private static boolean setOnly(String v){
        return v.replaceAll("\\b(?:"+MUSCLES+")\\s+day\\b"," ")
            .replaceAll("\\b(?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|\\d+(?:st|nd|rd|th))\\s*set\\b"," ")
            .replaceAll("\\bset\\s*\\d+\\b"," ")
            .replaceAll("(?<!\\w)\\d+\\s*sets?\\b"," ")
            .replaceAll(WEIGHT.pattern()," ").replaceAll(REPS.pattern()," ")
            .replaceAll("\\b(?:please|log|record|complete|completed|done|finished|update|change|edit|set|next|same|weight|reps|repetitions|at|with|for|of|to|and|the|my|i|did|a|an)\\b"," ")
            .trim().isEmpty();
    }
    private static String extractName(String phrase){
        // Explicit add commands permit a new custom name even if it is not in the catalog.
        String n=phrase.replaceFirst("^(?:exercise|workout)\\s*","").replaceFirst("^(?:called|named)\\s+","");
        n=n.replaceFirst("\\s+(?:(?:with|for|at)\\s+)?(?:-?\\d+(?:\\.\\d+)?\\s*(?:kg|kgs|kilos?|kilograms?|lbs?|pounds?|reps?|repetitions?|sets?)\\b|(?:first|second|third|fourth)\\s+set\\b|set\\s+\\d+\\b).*","").trim();
        return n.replaceFirst("\\s+(?:completed|complete|done|finished)$","").trim();
    }
    @Override public VoiceCommand parse(String transcript) {
        Objects.requireNonNull(transcript);
        String v=normalize(transcript);
        String muscle=Arrays.stream(MUSCLES.split("\\|")).filter(m->phrase(v,m)).map(RuleBasedVoiceParser::title).findFirst().orElse(null);
        Match match=match(v);
        String exercise=match==null?null:match.entry().name();
        if(match!=null)muscle=match.entry().muscle();
        Integer count=intGroup(COUNT.pattern(),v);
        String setText=v;
        // Remove the set *count* before looking for an individual set number.
        if(count!=null)setText=COUNT.matcher(setText).replaceFirst(" ");
        else {
            var singular=Pattern.compile("(?:reps?|repetitions?)\\s+(\\d+)\\s*set\\b").matcher(v);
            if(singular.find()){count=intGroup("(\\d+)",singular.group(1));setText=v.substring(0,singular.start(1))+v.substring(singular.end());}
        }
        Integer n=intGroup("\\bset\\s*(\\d+)\\b",setText);
        String[] ord={"first","second","third","fourth","fifth","sixth","seventh","eighth","ninth","tenth"};
        for(int i=0;i<ord.length;i++)if(phrase(setText,ord[i]+" set"))n=i+1;
        Integer before=intGroup("\\b(\\d+)(?:st|nd|rd|th)\\s*set\\b",setText);
        if(before!=null)n=before;
        if(n==null)n=intGroup("\\b(\\d+)\\s*set\\b",setText);
        Integer reps=intGroup(REPS.pattern(),v);
        var wm=WEIGHT.matcher(v);
        Double weight=null;
        if(wm.find()) {try {weight=Double.valueOf(wm.group(1)); if(wm.group(2).startsWith("lb")||wm.group(2).startsWith("pound"))weight=Math.round(weight*0.45359237*100.0)/100.0;}catch(NumberFormatException ignored){}}
        boolean done=v.matches(".*\\b(?:complete|completed|done|finished)\\b.*");
        Integer secs=seconds(v);
        VoiceCommand.Action action=UNKNOWN;
        String sessionTitle=null;
        var start=START_NAMED.matcher(v);
        var add=ADD_NAMED.matcher(v);
        String remaining=match==null?v:removePhrase(v,match.alias());
        if(v.matches("^(?:please )?(?:finish|end) (?:my |the )?workout$"))action=FINISH;
        else if(v.contains("pause timer")||v.contains("pause break"))action=TIMER_PAUSE;
        else if(v.contains("resume timer")||v.contains("resume break"))action=TIMER_RESUME;
        else if(v.contains("reset timer")||v.contains("skip break"))action=TIMER_RESET;
        else if(v.startsWith("add")&&secs!=null&&v.matches("^add \\d+\\s*(?:seconds?|secs?|minutes?|mins?)$"))action=TIMER_EXTEND;
        else if((phrase(v,"break")||phrase(v,"timer")||phrase(v,"rest"))&&(v.startsWith("start")||secs!=null)&&exercise==null)action=TIMER_START;
        else if(v.startsWith("next exercise"))action=NEXT;
        else if(v.contains("show")&&v.contains("progress"))action=PROGRESS;
        else if(v.contains("show")&&(v.contains("history")||v.contains("last workout")))action=HISTORY;
        else if(v.matches("^(?:please )?(?:analyze|analyse|generate|show)\\b.*(?:report|progress|workout).*")||v.equals("report"))action=REPORT;
        else if(v.matches("^(?:please )?add (?:1 |another |a )?(?:more )?set(?: (?:to|for) .+)?$")) {
            if(exercise!=null||v.matches("^(?:please )?add (?:1 |another |a )?(?:more )?set$"))action=ADD_SET;
        }
        else if(start.matches()){
            action=START;sessionTitle=title(start.group(1));if(sessionTitle.isBlank())sessionTitle="Workout";
        }
        else if(add.matches()&&(v.startsWith("add ")||v.startsWith("please add ")||v.matches("^(?:had|ad)\\s+(?:(?:a|an|new)\\s+)*(?:workout|exercise)\\s+(?:called|named)\\s+.*"))){
            String name=extractName(add.group(1));
            if(!name.isBlank()&&Character.isLetter(name.charAt(0))&&!name.matches("(?:"+MUSCLES+"|workout|exercise|set|sets|called|named)")){
                Match named=match(name);
                if(named!=null&&normalize(name).equals(named.alias())){
                    exercise=named.entry().name();muscle=named.entry().muscle();
                }else {
                    exercise=title(name);
                    if(muscle==null)muscle="Other";
                }
                action=ADD_EXERCISE;
            }
        }
        else if(exercise!=null&&setOnly(remaining)){
            action=count!=null||v.matches(".*\\b(?:"+MUSCLES+") day\\b.*")||weight==null&&reps==null&&n==null&&!done?ADD_EXERCISE:RECORD_SET;
        }
        else if(exercise==null&&(weight!=null||reps!=null||n!=null||done)&&setOnly(v))action=RECORD_SET;
        else if(v.matches("^(?:start |begin )?(?:"+MUSCLES+"|push|pull|upper|full body) day$")){
            action=START;sessionTitle=title(v.replaceFirst("^(?:start|begin) ",""));
        }
        // A malformed or unrecognized name is never downgraded to a selected-exercise command.
        // Do not silently reduce a multi-set instruction to its first weight or rep value.
        if(multiple(WEIGHT,v)||multiple(REPS,v)
            ||v.matches(".*(?<![\\w])-\\d+\\s*(?:reps?|sets?)\\b.*"))action=UNKNOWN;
        if(action==UNKNOWN)exercise=null;
        return new VoiceCommand(action,muscle,exercise,count,n,reps,weight,done,secs,transcript,sessionTitle);
    }
}
