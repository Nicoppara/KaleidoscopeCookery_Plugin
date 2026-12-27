package com.dirges.kaleidoscope.worldliquor.consumption;

import java.util.LinkedHashSet;
import java.util.function.Predicate;

/** One mailbox per connection. Never call packet or scheduler code under the lock. */
final class GlowUpdates<T> {
    private final LinkedHashSet<T> dirty = new LinkedHashSet<>();
    private boolean scheduled;

    synchronized boolean offer(T value) {
        dirty.add(value);
        if (scheduled) return false;
        scheduled = true;
        return true;
    }

    synchronized void cancel() {
        dirty.clear();
        scheduled = false;
    }

    private synchronized T poll() {
        if (!dirty.isEmpty()) return dirty.removeFirst();
        scheduled = false;
        return null;
    }

    boolean drain(Predicate<T> send) {
        boolean changed = false;
        try {
            for (T next; (next = poll()) != null;) changed |= send.test(next);
            return changed;
        } catch (RuntimeException | Error failure) {
            cancel();
            throw failure;
        }
    }
}
