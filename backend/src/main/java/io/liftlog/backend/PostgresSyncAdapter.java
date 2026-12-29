package io.liftlog.backend;
import io.liftlog.core.Workout;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** One transaction per aggregate. Atomic insert or compare-and-set update. */
@Repository
class PostgresSyncAdapter implements WorkoutSyncPort {
    private final JdbcTemplate jdbc;private final JsonMapper json;
    PostgresSyncAdapter(JdbcTemplate jdbc,JsonMapper json){this.jdbc=jdbc;this.json=json;}
    private record Stored(Snapshot snapshot,String operation){}
    private List<Stored> query(String sql,Object...args){
        return jdbc.query(sql,(rs,n)->new Stored(new Snapshot(rs.getString("workout_id"),rs.getLong("version"),rs.getBoolean("deleted"),json.readValue(rs.getString("payload"),Workout.class)),rs.getString("operation_id")),args);
    }
    @Override public List<Snapshot> list(String owner){
        return query("SELECT * FROM workout_snapshot WHERE owner_id=? ORDER BY started_at DESC LIMIT 10000",owner).stream().map(Stored::snapshot).toList();
    }
    @Override @Transactional public Optional<Snapshot> apply(String owner,Mutation m){
        var w=Objects.requireNonNull(m.workout());
        if(w.id().length()>128||w.id().isBlank()||m.operationId()==null||m.operationId().length()>128||m.operationId().isBlank()||m.expectedVersion()<0)throw new IllegalArgumentException("Invalid mutation");
        var payload=json.writeValueAsString(w);
        if(payload.length()>2_000_000)throw new IllegalArgumentException("Workout exceeds size limit");
        int changed;
        if(m.expectedVersion()==0)changed=jdbc.update("INSERT INTO workout_snapshot(owner_id,workout_id,version,operation_id,deleted,payload,started_at) VALUES (?,?,1,?,?,CAST(? AS jsonb),?) ON CONFLICT DO NOTHING",owner,w.id(),m.operationId(),m.deleted(),payload,w.startedAt());
        else changed=jdbc.update("UPDATE workout_snapshot SET version=version+1,operation_id=?,deleted=?,payload=CAST(? AS jsonb),started_at=?,updated_at=now() WHERE owner_id=? AND workout_id=? AND version=?",m.operationId(),m.deleted(),payload,w.startedAt(),owner,w.id(),m.expectedVersion());
        var stored=query("SELECT * FROM workout_snapshot WHERE owner_id=? AND workout_id=?",owner,w.id()).stream().findFirst();
        if(stored.isEmpty())return Optional.empty();
        if(changed==1||stored.get().operation().equals(m.operationId()))return stored.map(Stored::snapshot);
        return Optional.empty();
    }
}
