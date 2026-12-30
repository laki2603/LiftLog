package io.liftlog.core;
/** Data only; recognition and command execution are separate adapters/use cases. */
public record VoiceCommand(Action action,String muscle,String exercise,Integer sets,Integer setNumber,
                           Integer reps,Double weightKg,boolean completion,Integer seconds,String transcript,String sessionTitle) {
    public enum Action { START, ADD_EXERCISE, RECORD_SET, ADD_SET, FINISH, NEXT, TIMER_START, TIMER_PAUSE, TIMER_RESUME, TIMER_EXTEND, TIMER_RESET, HISTORY, PROGRESS, REPORT, UNKNOWN }
}
