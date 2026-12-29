package io.liftlog.core;
@FunctionalInterface
public interface TimeProvider {
    long epochMillis();
    static TimeProvider system() { return System::currentTimeMillis; }
}
