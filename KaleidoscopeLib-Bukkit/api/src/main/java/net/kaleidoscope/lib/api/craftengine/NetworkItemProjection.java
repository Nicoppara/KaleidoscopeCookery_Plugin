package net.kaleidoscope.lib.api.craftengine;

/** Runs only on CE's copied network item. CE context remains opaque outside the matching runtime. */
@FunctionalInterface
public interface NetworkItemProjection {
    boolean apply(Object context, Snapshot snapshot);
    interface Snapshot {
        Object source();
        void saveComponent(String key);
        void saveComponentPatch(String key);
    }
}
