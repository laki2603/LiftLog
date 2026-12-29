package io.liftlog.backend;
import io.liftlog.core.*;
import java.security.Principal;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
@RestController
@RequestMapping("/api/v1")
class WorkoutController {
    private final WorkoutSyncPort store;
    WorkoutController(WorkoutSyncPort store){this.store=store;}
    @GetMapping("/sync") List<WorkoutSyncPort.Snapshot> snapshots(Principal p){return store.list(p.getName());}
    @PostMapping("/sync") WorkoutSyncPort.Snapshot sync(Principal p,@RequestBody WorkoutSyncPort.Mutation m){return store.apply(p.getName(),m).orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"Version conflict"));}
    @GetMapping("/workouts") List<Workout> workouts(Principal p){return store.list(p.getName()).stream().filter(s->!s.deleted()).map(WorkoutSyncPort.Snapshot::workout).toList();}
    @GetMapping("/workouts/{id}") Workout workout(Principal p,@PathVariable String id){return workouts(p).stream().filter(w->w.id().equals(id)).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
    @GetMapping("/progress") WorkoutSummary progress(Principal p,@RequestParam long from,@RequestParam long to,@RequestParam(defaultValue="UTC")String zone){return new LocalAnalytics(ZoneId.of(zone)).summarize(workouts(p),from,to);}
    @GetMapping("/exercises") List<ExerciseCatalog.Entry> exercises(@RequestParam(defaultValue="")String q){return ExerciseCatalog.standard().search(q);}
    @GetMapping("/entitlements") Map<String,Object> entitlements(){return Map.of("plan","personal-free","workoutLimit","unlimited","charts","unlimited","paidFallback",false);}
}
