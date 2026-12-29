package io.liftlog.backend;
import io.liftlog.core.Workout;
import java.util.List;
import java.util.Optional;
public interface WorkoutSyncPort {
    record Snapshot(String id,long version,boolean deleted,Workout workout){}
    record Mutation(Workout workout,long expectedVersion,boolean deleted,String operationId){}
    List<Snapshot> list(String owner);
    Optional<Snapshot> apply(String owner,Mutation command);
}
