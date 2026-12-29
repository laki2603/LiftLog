package io.liftlog.core;
import java.util.Objects;
public final class ReportService {
    private final AiProvider provider;
    public ReportService(AiProvider provider){this.provider=Objects.requireNonNull(provider);}
    public AnalysisReport analyze(WorkoutSummary summary){return provider.generateReport(Objects.requireNonNull(summary));}
}
