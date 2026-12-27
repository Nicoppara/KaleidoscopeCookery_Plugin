package net.kaleidoscope.lib.api.scheduler;

public interface TaskHandle extends AutoCloseable {
    void cancel();
    boolean cancelled();
    @Override default void close() { cancel(); }
}
