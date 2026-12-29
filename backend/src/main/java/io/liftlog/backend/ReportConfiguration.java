package io.liftlog.backend;
import io.liftlog.core.*;
import java.time.ZoneOffset;
import java.time.LocalDate;
import java.util.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
/** Provider selection is restricted to explicitly configured adapters. */
@Configuration
class ReportConfiguration {
    @Bean("offline") AiProvider offline(){return new OfflineReportProvider(TimeProvider.system());}
    @Bean("gemini")
    @ConditionalOnProperty(name="app.ai.provider",havingValue="gemini")
    AiProvider gemini(ChatModel model){return new SpringAiProvider(ChatClient.create(model));}
    @Bean ReportService reportService(Map<String,AiProvider> providers,@Value("${app.ai.provider}")String key,@Value("${app.ai.external-enabled}")boolean enabled){
        if(!"offline".equals(key)&&!enabled)throw new IllegalStateException("External AI is disabled; select offline or explicitly enable a configured provider");
        return new ReportService(Optional.ofNullable(providers.get(key)).orElseThrow(()->new IllegalStateException("Unknown AI provider: "+key)));
    }
}
final class SpringAiProvider implements AiProvider {
    private final ChatClient client;
    SpringAiProvider(ChatClient client){this.client=client;}
    public String name(){return "Gemini via Spring AI";}
    public AnalysisReport generateReport(WorkoutSummary summary){
        String answer=client.prompt().user(ReportPrompt.compose(summary)).call().content();
        if(answer==null||answer.isBlank())throw new IllegalStateException("AI returned no text");
        return new AnalysisReport(name(),System.currentTimeMillis(),answer);
    }
}
