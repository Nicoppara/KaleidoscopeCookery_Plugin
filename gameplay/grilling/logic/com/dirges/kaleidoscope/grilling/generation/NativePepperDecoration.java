package com.dirges.kaleidoscope.grilling.generation;

import com.dirges.kaleidoscope.runtime.world.compat.WorldDecorationHooks;
import java.util.function.Consumer;

/** Pepper uses the same vanilla generation pass and CE capture as Nether and End. */
public final class NativePepperDecoration implements AutoCloseable {
    private final AutoCloseable registration;

    public NativePepperDecoration(ClassLoader pluginLoader, int stage, Consumer<Object[]> callback) {
        this.registration = WorldDecorationHooks.registerStageCallback(stage, callback);
    }

    @Override
    public void close() {
        try {
            registration.close();
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot detach pepper decoration callback", failure);
        }
    }
}
