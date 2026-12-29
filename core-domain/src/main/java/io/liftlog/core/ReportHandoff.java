package io.liftlog.core;
/** Manual sharing is deliberately separate from automated AiProvider inference. */
public interface ReportHandoff {
    String label();
    String destination();
    default String prompt(WorkoutSummary summary){return ReportPrompt.compose(summary);}
}
