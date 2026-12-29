package io.liftlog.core;
import java.util.Objects;
public record AnalysisReport(String provider,long createdAt,String content) {
    public AnalysisReport {
        Objects.requireNonNull(provider); Objects.requireNonNull(content);
        if(content.trim().isEmpty()||content.length()>100000)throw new IllegalArgumentException("Invalid report");
    }
}
