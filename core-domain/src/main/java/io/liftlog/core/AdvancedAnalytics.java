package io.liftlog.core;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Independent, deterministic trend/period calculator for the report strategy and native charts. */
final class AdvancedAnalytics {
    private final ZoneId zone;
    AdvancedAnalytics(ZoneId zone){this.zone=zone;}

    TrainingInsights analyze(List<Workout> sorted,long from,long to){
        long previousFrom=previousStart(from,to);
        var current=new Tally();var previous=new Tally();
        var weeks=new TreeMap<LocalDate,Tally>();
        var histories=new LinkedHashMap<String,History>();
        LocalDate firstDay=day(from),lastDay=day(to-1);
        LocalDate firstMonday=monday(firstDay),lastMonday=monday(lastDay);
        // Empty weeks are real zero logged volume, not inferred training. Bound large imported ranges.
        if(ChronoUnit.WEEKS.between(firstMonday,lastMonday)<=530){
            for(LocalDate d=firstMonday;!d.isAfter(lastMonday);d=d.plusWeeks(1))weeks.put(d,new Tally());
        }
        for(var w:sorted){
            if(w.startedAt()<previousFrom||w.startedAt()>=to||w.completedSets()==0)continue;
            boolean in=w.startedAt()>=from;
            LocalDate d=day(w.startedAt());
            Tally t=in?current:previous;
            t.session(w,d);
            if(in){
                weeks.computeIfAbsent(monday(d),k->new Tally()).session(w,d);
                for(var e:w.exercises()){
                    // Match exact repetitions using working sets only, positive external load, and one point per session.
                    String key=e.muscle().toLowerCase(Locale.ROOT)+"|"+e.name().toLowerCase(Locale.ROOT);
                    var h=histories.computeIfAbsent(key,k->new History(e.name(),e.muscle()));
                    for(var s:e.sets())if(s.completed()&&"WORKING".equals(s.type())&&s.weightKg()>0)
                        h.add(w.id(),w.startedAt(),s.actualReps(),s.weightKg());
                }
            }
        }
        var weekRows=new ArrayList<TrainingInsights.WeekStats>();
        for(var e:weeks.entrySet()){
            var d=e.getKey();var t=e.getValue();
            boolean partial=d.atStartOfDay(zone).toInstant().toEpochMilli()<from
                ||d.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()>to;
            weekRows.add(new TrainingInsights.WeekStats(d.atStartOfDay(zone).toInstant().toEpochMilli(),t.sessions,t.nonWarmup,t.volume,partial));
        }
        var trends=new ArrayList<TrainingInsights.ExerciseTrend>();
        for(var h:histories.values()){var trend=h.trend();if(trend!=null)trends.add(trend);}
        return new TrainingInsights(previousFrom,current.stats(),previous.stats(),weekRows,current.muscles,previous.muscles,trends);
    }
    private LocalDate day(long t){return Instant.ofEpochMilli(t).atZone(zone).toLocalDate();}
    private static LocalDate monday(LocalDate d){return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));}
    private long previousStart(long from,long to){
        // Use the same count of local calendar days for midnight-aligned periods, including DST changes.
        LocalDate a=day(from),b=day(to);
        if(a.atStartOfDay(zone).toInstant().toEpochMilli()==from&&b.atStartOfDay(zone).toInstant().toEpochMilli()==to){
            long days=ChronoUnit.DAYS.between(a,b);
            return a.minusDays(days).atStartOfDay(zone).toInstant().toEpochMilli();
        }
        try{return Math.subtractExact(from,Math.subtractExact(to,from));}
        catch(ArithmeticException e){return Long.MIN_VALUE;}
    }
    private static final class Tally {
        int sessions,sets,nonWarmup,warmup,rirCount;
        long rirTotal;
        double volume;
        final Set<LocalDate> days=new HashSet<>();
        final Map<String,Integer> muscles=new TreeMap<>();
        void session(Workout w,LocalDate day){
            sessions++;days.add(day);
            for(var e:w.exercises())for(var s:e.sets())if(s.completed()){
                sets++;volume+=s.volume();
                if("WARMUP".equals(s.type())){warmup++;continue;}
                nonWarmup++;muscles.merge(e.muscle(),1,Integer::sum);
                if(s.rir()!=null){rirCount++;rirTotal+=s.rir();}
            }
        }
        TrainingInsights.PeriodStats stats(){return new TrainingInsights.PeriodStats(sessions,days.size(),sets,nonWarmup,warmup,volume,rirCount,rirCount==0?null:(double)rirTotal/rirCount);}
    }
    private record Point(long date,double load){}
    private static final class History {
        final String name,muscle;
        final Map<Integer,Map<String,Point>> byReps=new TreeMap<>();
        History(String n,String m){name=n;muscle=m;}
        void add(String session,long date,int reps,double load){
            byReps.computeIfAbsent(reps,k->new LinkedHashMap<>()).merge(session,new Point(date,load),(x,y)->x.load()>=y.load()?x:y);
        }
        TrainingInsights.ExerciseTrend trend(){
            int matched=0;List<Point> best=List.of();
            for(var e:byReps.entrySet()){
                var points=new ArrayList<>(e.getValue().values());
                points.sort(Comparator.comparingLong(Point::date));
                if(points.size()<2)continue;
                if(points.size()>best.size()||(points.size()==best.size()&&points.get(points.size()-1).date()>best.get(best.size()-1).date())){
                    matched=e.getKey();best=points;
                }
            }
            if(best.size()<2)return null;
            int n=best.size();Point first=best.get(0),last=best.get(n-1);
            Double lastAvg=n>=3?best.subList(n-3,n).stream().mapToDouble(Point::load).average().orElse(0.0):null;
            Double priorAvg=n>=6?best.subList(n-6,n-3).stream().mapToDouble(Point::load).average().orElse(0.0):null;
            boolean flat=false;
            if(n>=4){
                var recent=best.subList(n-4,n);double min=recent.stream().mapToDouble(Point::load).min().orElse(0.0);
                double max=recent.stream().mapToDouble(Point::load).max().orElse(0.0);
                flat=last.date()-recent.get(0).date()>=14L*86400000L&&max-min<=max*.01;
            }
            return new TrainingInsights.ExerciseTrend(name,muscle,matched,n,first.date(),last.date(),first.load(),last.load(),lastAvg,priorAvg,flat);
        }
    }
}
