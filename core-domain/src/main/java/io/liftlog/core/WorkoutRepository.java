package io.liftlog.core;
import java.util.List;
import java.util.Optional;
/** A synchronous port. Call from a worker thread; adapters own transaction boundaries. */
public interface WorkoutRepository {
    List<Workout> list();
    Optional<Workout> find(String id);
    void save(Workout workout);
    void delete(String id);
}
