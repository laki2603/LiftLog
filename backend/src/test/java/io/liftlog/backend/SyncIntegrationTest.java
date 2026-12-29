package io.liftlog.backend;
import io.liftlog.core.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest
@EnabledIfEnvironmentVariable(named="LIFTLOG_RUN_DATABASE_TESTS",matches="true")
class SyncIntegrationTest {
    @Autowired WorkoutSyncPort port;
    @Test void optimisticVersionAndRetryAndIsolation(){
        var owner="test-"+UUID.randomUUID();
        var w=new WorkoutEditor(TimeProvider.system()).start("Test");
        var mutation=new WorkoutSyncPort.Mutation(w,0,false,UUID.randomUUID().toString());
        var initial=port.apply(owner,mutation).orElseThrow();
        assertEquals(1L,initial.version());
        assertEquals(1L,port.apply(owner,mutation).orElseThrow().version());
        assertTrue(port.apply(owner,new WorkoutSyncPort.Mutation(w,0,false,"different")).isEmpty());
        assertEquals(2L,port.apply(owner,new WorkoutSyncPort.Mutation(w,1,true,"delete")).orElseThrow().version());
        assertTrue(port.list(owner).getFirst().deleted());
        assertTrue(port.list("other-"+UUID.randomUUID()).isEmpty());
    }
}
