package io.liftlog.core;
/** Implementation is selected at the composition root, never in the use case. */
public interface AiProvider {
    String name();
    AnalysisReport generateReport(WorkoutSummary summary);
}
