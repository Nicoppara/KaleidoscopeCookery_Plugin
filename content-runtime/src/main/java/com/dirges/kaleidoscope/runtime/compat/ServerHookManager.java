package com.dirges.kaleidoscope.runtime.compat;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;
import java.util.function.UnaryOperator;
import com.dirges.kaleidoscope.runtime.util.BridgeBytecode;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import org.bukkit.Bukkit;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.AgentBuilder;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.ResettableClassFileTransformer;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.scaffold.TypeValidation;
import net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatcher;
import net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule;

/**
 * Injects single-class bridge classes (including ServerCallbackRegistry) into the server ClassLoader
 * and provides shared ByteBuddy Instrumentation, retransformation, and slotted hook lifecycle helpers.
 */
public final class ServerHookManager {
    // Publish the owner and its handles together, including when switching server loaders.
    private static volatile RegistryHandles cachedRegistry;

    private record RegistryHandles(ClassLoader loader, Class<?> type,
                                   MethodHandle bindHandle,
                                   MethodHandle unbindPairHandle,
                                   MethodHandle unbindKeyHandle,
                                   MethodHandle allocateSlotHandle,
                                   MethodHandle bindSlotHandle,
                                   MethodHandle unbindSlotPairHandle,
                                   MethodHandle unbindSlotHandle,
                                   MethodHandle setSlotActiveHandle) {}

    /**
     * Transform-time parameter annotation for binding an allocated {@link ServerCallbackRegistry} slot
     * index into ByteBuddy {@link Advice} methods via {@link #adviceForSlot(Class, int)}.
     */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.PARAMETER)
    public @interface HookSlot { }

    /**
     * Handle for a ByteBuddy retransformation hook with atomic rollback on incomplete transformation
     * and idempotent {@link #close()}.
     */
    public static final class InstalledHook implements AutoCloseable {
        private final Instrumentation instrumentation;
        private final ResettableClassFileTransformer transformer;
        private boolean closed;

        private InstalledHook(Instrumentation instrumentation, ResettableClassFileTransformer transformer) {
            this.instrumentation = instrumentation;
            this.transformer = transformer;
        }

        @Override
        public synchronized void close() {
            if (this.closed) {
                return;
            }
            if (!this.transformer.reset(this.instrumentation, AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)) {
                throw new IllegalStateException("Native hook transformer reset was rejected: " + this.transformer);
            }
            this.closed = true;
        }
    }

    /**
     * Handle for a {@link ServerCallbackRegistry}-backed slotted retransformation hook.
     * Owns slot allocation, activation toggling, binding, retransformation, and atomic rollback/cleanup.
     */
    public static final class SlottedHook implements AutoCloseable {
        private final ClassLoader serverLoader;
        private final int slot;
        private final Object callback;
        private final InstalledHook hook;
        private boolean closed;

        private boolean active;

        private SlottedHook(ClassLoader serverLoader, int slot, Object callback, InstalledHook hook, boolean active) {
            this.active = active;
            this.serverLoader = serverLoader;
            this.slot = slot;
            this.callback = callback;
            this.hook = hook;
        }

        public int slot() {
            return this.slot;
        }

        public synchronized void setActive(boolean active) {
            if (!this.closed && this.active != active) {
                setSlotActive(this.serverLoader, this.slot, active);
                this.active = active;
            }
        }

        @Override
        public synchronized void close() {
            if (this.closed) {
                return;
            }
            this.closed = true;
            setSlotActive(this.serverLoader, this.slot, false);
            try {
                this.hook.close();
            } finally {
                unbindSlot(this.serverLoader, this.slot, this.callback);
            }
        }
    }

    private ServerHookManager() { }

    public static Instrumentation instrumentation() {
        return net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);
    }

    private static AgentBuilder.RedefinitionStrategy.Listener redefinitionErrorListener(AtomicReference<Throwable> failure) {
        return new AgentBuilder.RedefinitionStrategy.Listener.Adapter() {
            @Override
            public Iterable<? extends List<Class<?>>> onError(int index,
                                                              List<Class<?>> batch,
                                                              Throwable throwable,
                                                              List<Class<?>> types) {
                failure.compareAndSet(null, throwable);
                return super.onError(index, batch, throwable, types);
            }
        };
    }

    private static List<Class<?>> findLoadedMissingTypes(Instrumentation instrumentation,
                                                         Set<String> expectedTypes,
                                                         Set<String> applied) {
        Set<String> missingNames = new LinkedHashSet<>();
        for (String expected : expectedTypes) {
            if (!applied.contains(expected)) {
                missingNames.add(expected);
            }
        }
        if (missingNames.isEmpty()) {
            return List.of();
        }
        Set<Class<?>> found = new LinkedHashSet<>();
        Set<String> foundNames = new LinkedHashSet<>();
        Class<?>[] loadedClasses = instrumentation.getAllLoadedClasses();
        if (loadedClasses != null) {
            for (Class<?> candidate : loadedClasses) {
                if (candidate != null
                        && missingNames.contains(candidate.getName())
                        && instrumentation.isModifiableClass(candidate)) {
                    found.add(candidate);
                    foundNames.add(candidate.getName());
                }
            }
        }
        if (foundNames.size() < missingNames.size()) {
            List<ClassLoader> fallbackLoaders = collectFallbackLoaders();
            for (String missingName : missingNames) {
                if (foundNames.contains(missingName)) {
                    continue;
                }
                for (ClassLoader loader : fallbackLoaders) {
                    try {
                        Class<?> loaded = Class.forName(missingName, false, loader);
                        if (instrumentation.isModifiableClass(loaded)) {
                            found.add(loaded);
                            foundNames.add(missingName);
                            break;
                        }
                    } catch (ClassNotFoundException | LinkageError | SecurityException ignored) {
                        // Try next ClassLoader.
                    }
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static List<ClassLoader> collectFallbackLoaders() {
        Set<ClassLoader> loaders = new LinkedHashSet<>();
        addLoader(loaders, ServerHookManager.class.getClassLoader());
        try {
            addLoader(loaders, Bukkit.class.getClassLoader());
        } catch (LinkageError ignored) {
            // Bukkit unavailable in isolated offline test environment.
        }
        addLoader(loaders, Thread.currentThread().getContextClassLoader());
        addLoader(loaders, ClassLoader.getSystemClassLoader());
        return new ArrayList<>(loaders);
    }

    private static void addLoader(Set<ClassLoader> loaders, ClassLoader loader) {
        if (loader != null) {
            loaders.add(loader);
        }
    }

    private static void safeReset(ResettableClassFileTransformer installed,
                                  Instrumentation instrumentation,
                                  AtomicReference<Throwable> failure) {
        try {
            installed.reset(instrumentation, AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);
        } catch (Throwable resetError) {
            Throwable primary = failure.get();
            if (primary != null && primary != resetError) {
                primary.addSuppressed(resetError);
            } else if (primary == null) {
                failure.compareAndSet(null, resetError);
            }
        }
    }

    private static String describeInstrumentation(Instrumentation instrumentation) {
        return instrumentation == null ? "null" : instrumentation.getClass().getName();
    }

    public static Advice adviceForSlot(Class<?> adviceClass, int slot) {
        return Advice.withCustomMapping().bind(HookSlot.class, slot).to(adviceClass);
    }

    public static InstalledHook retransform(String description,
                                            ElementMatcher<? super TypeDescription> typeMatcher,
                                            int expectedCount,
                                            AgentBuilder.Transformer transformer) {
        return retransform(description, typeMatcher, expectedCount, false, null, transformer);
    }

    public static InstalledHook retransform(String description,
                                            ElementMatcher<? super TypeDescription> typeMatcher,
                                            int expectedCount,
                                            boolean disableTypeValidation,
                                            AgentBuilder.Transformer transformer) {
        return retransform(description, typeMatcher, expectedCount, disableTypeValidation, null, transformer);
    }

    public static InstalledHook retransform(String description,
                                            ElementMatcher<? super TypeDescription> typeMatcher,
                                            int expectedCount,
                                            boolean disableTypeValidation,
                                            UnaryOperator<AgentBuilder> customizer,
                                            AgentBuilder.Transformer transformer) {
        return retransform(instrumentation(), description, typeMatcher, expectedCount, disableTypeValidation, customizer, transformer);
    }

    // Both validation modes use the same agent configuration and error reporting.
    private static ResettableClassFileTransformer install(
            Instrumentation instrumentation, ElementMatcher<? super TypeDescription> typeMatcher,
            boolean disableTypeValidation, UnaryOperator<AgentBuilder> customizer,
            AgentBuilder.Transformer transformer, AtomicReference<Throwable> failure,
            Set<String> ignored, java.util.function.Consumer<TypeDescription> transformed) {
        AgentBuilder builder = disableTypeValidation
                ? new AgentBuilder.Default(new ByteBuddy().with(TypeValidation.DISABLED))
                : new AgentBuilder.Default();
        builder = builder
                .disableClassFormatChanges()
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);
        if (customizer != null) {
            builder = Objects.requireNonNull(customizer.apply(builder), "customizer returned null AgentBuilder");
        }
        return builder
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(redefinitionErrorListener(failure))
                .with(new AgentBuilder.Listener.Adapter() {
                    @Override
                    public void onError(String typeName, ClassLoader loader, JavaModule module, boolean loaded, Throwable error) {
                        failure.compareAndSet(null, error);
                    }

                    @Override
                    public void onTransformation(TypeDescription type, ClassLoader loader, JavaModule module, boolean loaded, DynamicType dynamic) {
                        transformed.accept(type);
                    }

                    @Override
                    public void onIgnored(TypeDescription type, ClassLoader loader, JavaModule module, boolean loaded) {
                        if (typeMatcher.matches(type)) {
                            ignored.add(type.getName());
                        }
                    }
                })
                .type(typeMatcher)
                .transform(transformer)
                .installOn(instrumentation);
    }

    static InstalledHook retransform(Instrumentation instrumentation,
                                     String description,
                                     ElementMatcher<? super TypeDescription> typeMatcher,
                                     int expectedCount,
                                     boolean disableTypeValidation,
                                     UnaryOperator<AgentBuilder> customizer,
                                     AgentBuilder.Transformer transformer) {
        Objects.requireNonNull(instrumentation, "instrumentation");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(typeMatcher, "typeMatcher");
        Objects.requireNonNull(transformer, "transformer");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicInteger changed = new AtomicInteger();
        Set<String> ignored = ConcurrentHashMap.newKeySet();
        ResettableClassFileTransformer installed = install(instrumentation, typeMatcher, disableTypeValidation,
                customizer, transformer, failure, ignored, type -> changed.incrementAndGet());
        if (failure.get() != null || changed.get() != expectedCount) {
            safeReset(installed, instrumentation, failure);
            throw new IllegalStateException(
                    description + " hook incomplete (transformed=" + changed.get()
                            + ", expected=" + expectedCount
                            + ", ignored=" + ignored
                            + ", inst=" + describeInstrumentation(instrumentation)
                            + ", retransformSupported=" + instrumentation.isRetransformClassesSupported() + ")",
                    failure.get());
        }
        return new InstalledHook(instrumentation, installed);
    }

    public static InstalledHook retransform(String description,
                                            Set<String> expectedTypes,
                                            AgentBuilder.Transformer transformer) {
        return retransform(description, expectedTypes, false, null, transformer);
    }

    public static InstalledHook retransform(String description,
                                            Set<String> expectedTypes,
                                            boolean disableTypeValidation,
                                            AgentBuilder.Transformer transformer) {
        return retransform(description, expectedTypes, disableTypeValidation, null, transformer);
    }

    public static InstalledHook retransform(String description,
                                            Set<String> expectedTypes,
                                            boolean disableTypeValidation,
                                            UnaryOperator<AgentBuilder> customizer,
                                            AgentBuilder.Transformer transformer) {
        return retransform(instrumentation(), description, expectedTypes, disableTypeValidation, customizer, transformer);
    }

    public static InstalledHook retransform(Instrumentation instrumentation,
                                            String description,
                                            Set<String> expectedTypes,
                                            AgentBuilder.Transformer transformer) {
        return retransform(instrumentation, description, expectedTypes, false, null, transformer);
    }

    public static InstalledHook retransform(Instrumentation instrumentation,
                                            String description,
                                            Set<String> expectedTypes,
                                            boolean disableTypeValidation,
                                            UnaryOperator<AgentBuilder> customizer,
                                            AgentBuilder.Transformer transformer) {
        Objects.requireNonNull(instrumentation, "instrumentation");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(expectedTypes, "expectedTypes");
        Objects.requireNonNull(transformer, "transformer");
        if (expectedTypes.isEmpty()) {
            throw new IllegalArgumentException("expectedTypes cannot be empty");
        }
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Set<String> applied = ConcurrentHashMap.newKeySet();
        Set<String> ignored = ConcurrentHashMap.newKeySet();
        ResettableClassFileTransformer installed = install(instrumentation,
                ElementMatchers.namedOneOf(expectedTypes.toArray(String[]::new)), disableTypeValidation,
                customizer, transformer, failure, ignored, type -> applied.add(type.getName()));
        if (failure.get() == null && !applied.containsAll(expectedTypes)) {
            List<Class<?>> missing = findLoadedMissingTypes(instrumentation, expectedTypes, applied);
            if (!missing.isEmpty()) {
                try {
                    instrumentation.retransformClasses(missing.toArray(Class<?>[]::new));
                } catch (Throwable error) {
                    failure.compareAndSet(null, error);
                }
            }
        }
        if (failure.get() != null || !applied.containsAll(expectedTypes)) {
            safeReset(installed, instrumentation, failure);
            throw new IllegalStateException(
                    description + " hook incomplete (transformed=" + applied
                            + ", expected=" + expectedTypes
                            + ", ignored=" + ignored
                            + ", inst=" + describeInstrumentation(instrumentation)
                            + ", retransformSupported=" + instrumentation.isRetransformClassesSupported() + ")",
                    failure.get());
        }
        return new InstalledHook(instrumentation, installed);
    }

    public static SlottedHook installSlotted(ClassLoader serverLoader,
                                             String key,
                                             Object callback,
                                             ElementMatcher<? super TypeDescription> typeMatcher,
                                             int expectedCount,
                                             IntFunction<AgentBuilder.Transformer> transformerFactory) {
        return installSlotted(serverLoader, key, callback, typeMatcher, expectedCount, false, true, transformerFactory);
    }

    public static SlottedHook installSlotted(ClassLoader serverLoader,
                                             String key,
                                             Object callback,
                                             ElementMatcher<? super TypeDescription> typeMatcher,
                                             int expectedCount,
                                             boolean disableTypeValidation,
                                             boolean initiallyActive,
                                             IntFunction<AgentBuilder.Transformer> transformerFactory) {
        Objects.requireNonNull(serverLoader, "serverLoader");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(callback, "callback");
        Objects.requireNonNull(transformerFactory, "transformerFactory");
        int slot = allocateSlot(serverLoader, key);
        bindSlot(serverLoader, slot, callback);
        try {
            if (!initiallyActive) setSlotActive(serverLoader, slot, false);
            InstalledHook installed = retransform(
                    key, typeMatcher, expectedCount, disableTypeValidation, transformerFactory.apply(slot));
            return new SlottedHook(serverLoader, slot, callback, installed, initiallyActive);
        } catch (Throwable error) {
            setSlotActive(serverLoader, slot, false);
            unbindSlot(serverLoader, slot, callback);
            throw error;
        }
    }

    /** A server-loader bridge owns the reference. Publish only after transformation succeeds. */
    public static final class CallbackHook<T> implements AutoCloseable {
        private final AtomicReference<T> slot;
        private final T handler;
        private final InstalledHook hook;

        public CallbackHook(Class<?> bridge, T handler, String description, Set<String> targets,
                            AgentBuilder.Transformer transformer) throws ReflectiveOperationException {
            this.handler = Objects.requireNonNull(handler);
            @SuppressWarnings("unchecked")
            var reference = (AtomicReference<T>) bridge.getField("handler").get(null);
            slot = reference;
            synchronized (slot) {
                if (slot.get() != null) throw new IllegalStateException(description + " already bound");
                hook = retransform(description, targets, transformer);
                slot.set(handler);
            }
        }

        @Override public void close() {
            synchronized (slot) {
                slot.compareAndSet(handler, null);
                hook.close();
            }
        }
    }

    public static Class<?> injectClass(ClassLoader serverLoader, Class<?> sourceClass, Class<?>... companions) {
        String name = sourceClass.getName();
        synchronized (serverLoader) {
            try {
                return Class.forName(name, false, serverLoader);
            } catch (ClassNotFoundException absent) {
                net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator locator = BridgeBytecode.locator(sourceClass.getClassLoader());
                TypePool pool = TypePool.Default.of(locator);
                net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType.Unloaded<?> main =
                        new ByteBuddy().redefine(pool.describe(name).resolve(), locator).make();
                for (Class<?> companion : companions) {
                    net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType.Unloaded<?> extra =
                            new ByteBuddy().redefine(pool.describe(companion.getName()).resolve(), locator).make();
                    main = main.include(extra);
                }
                return main.load(serverLoader, BridgeBytecode.SERVER).getLoaded();
            }
        }
    }

    public static Class<?> ensureRegistryInjected(ClassLoader serverLoader) {
        return registry(serverLoader).type();
    }

    private static RegistryHandles registry(ClassLoader serverLoader) {
        RegistryHandles cached = cachedRegistry;
        if (cached != null && cached.loader() == serverLoader) return cached;

        Class<?> loaded = injectClass(serverLoader, ServerCallbackRegistry.class);
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            RegistryHandles handles = new RegistryHandles(serverLoader, loaded,
                    lookup.unreflect(loaded.getMethod("bind", String.class, Object.class)),
                    lookup.unreflect(loaded.getMethod("unbind", String.class, Object.class)),
                    lookup.unreflect(loaded.getMethod("unbind", String.class)),
                    lookup.unreflect(loaded.getMethod("allocateSlot", String.class)),
                    lookup.unreflect(loaded.getMethod("bindSlot", int.class, Object.class)),
                    lookup.unreflect(loaded.getMethod("unbindSlot", int.class, Object.class)),
                    lookup.unreflect(loaded.getMethod("unbindSlot", int.class)),
                    lookup.unreflect(loaded.getMethod("setSlotActive", int.class, boolean.class)));
            cachedRegistry = handles;
            return handles;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Injected ServerCallbackRegistry missing expected methods", error);
        }
    }

    public static void bind(ClassLoader serverLoader, String key, Object callback) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.bindHandle().invokeExact(key, callback);
        } catch (Throwable error) {
            throw propagate("Cannot bind server hook " + key, error);
        }
    }

    public static void unbind(ClassLoader serverLoader, String key, Object callback) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.unbindPairHandle().invokeExact(key, callback);
        } catch (Throwable error) {
            throw propagate("Cannot unbind server hook " + key, error);
        }
    }

    public static void unbind(ClassLoader serverLoader, String key) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.unbindKeyHandle().invokeExact(key);
        } catch (Throwable error) {
            throw propagate("Cannot unbind server hook " + key, error);
        }
    }

    public static int allocateSlot(ClassLoader serverLoader, String key) {
        RegistryHandles handles = registry(serverLoader);
        try {
            return (int) handles.allocateSlotHandle().invokeExact(key);
        } catch (Throwable error) {
            throw propagate("Cannot allocate server hook slot " + key, error);
        }
    }

    public static void bindSlot(ClassLoader serverLoader, int slot, Object callback) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.bindSlotHandle().invokeExact(slot, callback);
        } catch (Throwable error) {
            throw propagate("Cannot bind server hook slot " + slot, error);
        }
    }

    public static void unbindSlot(ClassLoader serverLoader, int slot, Object expected) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.unbindSlotPairHandle().invokeExact(slot, expected);
        } catch (Throwable error) {
            throw propagate("Cannot unbind server hook slot " + slot, error);
        }
    }

    public static void unbindSlot(ClassLoader serverLoader, int slot) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.unbindSlotHandle().invokeExact(slot);
        } catch (Throwable error) {
            throw propagate("Cannot unbind server hook slot " + slot, error);
        }
    }

    public static void setSlotActive(ClassLoader serverLoader, int slot, boolean active) {
        RegistryHandles handles = registry(serverLoader);
        try {
            handles.setSlotActiveHandle().invokeExact(slot, active);
        } catch (Throwable error) {
            throw propagate("Cannot toggle server hook slot " + slot, error);
        }
    }

    private static RuntimeException propagate(String message, Throwable error) {
        if (error instanceof Error err) {
            throw err;
        }
        if (error instanceof RuntimeException runtime) {
            return runtime;
        }
        return new IllegalStateException(message, error);
    }
}
