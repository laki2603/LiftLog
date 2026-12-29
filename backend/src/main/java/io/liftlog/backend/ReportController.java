package io.liftlog.backend;
import io.liftlog.core.*;
import java.security.Principal;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/reports")
class ReportController {
    private final ReportService reports;
    private final JdbcTemplate db;
    private final String provider;
    private final int limit;
    ReportController(ReportService reports,JdbcTemplate db,@Value("${app.ai.provider}")String provider,@Value("${app.ai.daily-limit}")int limit){this.reports=reports;this.db=db;this.provider=provider;this.limit=Math.max(0,Math.min(limit,100));}
    @PostMapping AnalysisReport report(Principal p,@RequestBody WorkoutSummary s){
        if(s.fromInclusive()>=s.toExclusive()||s.sets()<0||s.reps()<0||s.workouts()<0||!Double.isFinite(s.volumeKg())||s.volumeKg()<0||s.exercises()==null||s.muscleSets()==null||s.days()==null||s.exercises().size()>500||s.days().size()>3660)throw new IllegalArgumentException("Invalid summary");
        var a=s.insights();
        if(a!=null){
            if(a.previousFromInclusive()>=s.fromInclusive()||a.current()==null||a.previous()==null||
               a.weeks().size()>531||a.trends().size()>500||
               a.nonWarmupMuscleSets().size()>500||a.previousNonWarmupMuscleSets().size()>500)
                throw new IllegalArgumentException("Invalid advanced summary");
            for(var pz:java.util.List.of(a.current(),a.previous())){
                if(pz.sessions()<0||pz.activeDays()<0||pz.completedSets()<0||pz.nonWarmupSets()<0||pz.warmupSets()<0||
                   pz.rirSamples()<0||!Double.isFinite(pz.externalVolume())||pz.externalVolume()<0||
                   (pz.averageRir()!=null&&(!Double.isFinite(pz.averageRir())||pz.averageRir()<0||pz.averageRir()>10)))
                    throw new IllegalArgumentException("Invalid period statistics");
            }
        }
        if(ReportPrompt.compose(s).length()>100_000)throw new IllegalArgumentException("Report input too large");
        if(!"offline".equals(provider)){
            if(limit==0)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"External reports disabled");
            // Reserve before calling the provider; failures count to prevent repeated spend.
            int used=db.update("INSERT INTO ai_usage(owner_id,usage_day,request_count) VALUES (?,?,1) ON CONFLICT(owner_id,usage_day) DO UPDATE SET request_count=ai_usage.request_count+1 WHERE ai_usage.request_count<?",p.getName(),LocalDate.now(ZoneOffset.UTC),limit);
            if(used==0)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Daily external-report limit reached");
        }
        return reports.analyze(s);
    }
}
