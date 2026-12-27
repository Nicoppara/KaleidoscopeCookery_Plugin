package com.dirges.kaleidoscope.nether.platform;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Server-loader boundary for AreaEffectCloud's native effect traversal (pure JDK, zero inner classes). */
public final class PoisonCloudBridge {
    // One snapshot per invocation so callbacks never come from different installations.
    public static final AtomicReference<PoisonCloudBridge> route = new AtomicReference<>();
    private final Predicate<Object> marked;
    private final BiPredicate<Object, Object> target;
    private final Predicate<Object[]> validate;
    private final BiConsumer<Object, Object> effect;

    public PoisonCloudBridge(Predicate<Object> marked, BiPredicate<Object, Object> target,
                             Predicate<Object[]> validate, BiConsumer<Object, Object> effect) {
        this.marked = marked;
        this.target = target;
        this.validate = validate;
        this.effect = effect;
    }

    public static boolean hasEffects(boolean nativeEffects, Object cloud) {
        if (nativeEffects) return true;
        var current = route.get();
        return current != null && current.marked.test(cloud);
    }

    public static boolean noEligibleEffect(boolean noNativeEffect, Object cloud, Object entity) {
        if (!noNativeEffect) return false;
        var current = route.get();
        return current == null || !current.marked.test(cloud) || !current.target.test(cloud, entity);
    }

    public static boolean accept(Object cloud, Object entity, List<?> effects, Map<?, ?> victims) {
        var current = route.get();
        if (current == null || !current.marked.test(cloud)) return true;
        return !victims.containsKey(entity) && current.validate.test(new Object[]{cloud, entity, effects});
    }

    public static void apply(Object cloud, Object entity) {
        var current = route.get();
        if (current != null && current.marked.test(cloud)) current.effect.accept(cloud, entity);
    }
}
