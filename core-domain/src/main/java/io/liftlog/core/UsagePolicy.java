package io.liftlog.core;
public interface UsagePolicy {
    enum Feature { WORKOUTS, CHARTS, OFFLINE_REPORT, EXTERNAL_REPORT, CLOUD_SYNC }
    boolean allows(Feature feature);
    static UsagePolicy personalFree() {return feature->true;}
}
