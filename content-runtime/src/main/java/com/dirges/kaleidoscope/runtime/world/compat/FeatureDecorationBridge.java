package com.dirges.kaleidoscope.runtime.world.compat;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Server-loader single-class bridge (0 inner classes) pinning CraftEngine feature views and
 * provider plans per decoration pass, with guaranteed ThreadLocal cleanup on failure.
 */
public final class FeatureDecorationBridge {
    public static volatile Object[][] providers = new Object[0][];
    public static volatile Object[][] stageCallbacks = new Object[0][];
    public static volatile Method featuresMethod;
    public static Runnable restore;
    private static final Object UNPINNED = new Object();
    private static final ThreadLocal<ArrayDeque<Object[]>> CONTEXT = new ThreadLocal<>();

    private FeatureDecorationBridge() { }

    public static int depth() {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        return stack == null ? 0 : stack.size();
    }

    public static void begin(Object logic, Object save) {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            CONTEXT.set(stack);
        }
        // [0]=logic, [1]=tracked storage, [2]=pinned view (or UNPINNED), [3]=provider plans, [4]=skip current feature
        stack.addLast(new Object[] {logic, save instanceof Runnable, UNPINNED, null, Boolean.FALSE});
    }

    public static boolean ensurePinned(Object level) {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Object[] frame = stack.getLast();
        if (frame[2] != UNPINNED || !Boolean.TRUE.equals(frame[1]) || providers.length == 0) {
            return false;
        }
        Object logic = frame[0];
        Method method = featuresMethod;
        if (logic == null || method == null) {
            pin(frame, null);
            return true;
        }
        try {
            pin(frame, method.invoke(logic, level));
        } catch (ReflectiveOperationException error) {
            end();
            throw new IllegalStateException("Cannot fetch CE features for decoration", error);
        } catch (RuntimeException | Error failure) {
            end();
            throw failure;
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private static void pin(Object[] frame, Object view) {
        frame[2] = view;
        if (view == null) {
            return;
        }
        ArrayList<Object[]> plans = null;
        for (Object[] provider : providers) {
            Object[] resolved = ((Function<Object, Object[]>) provider[1]).apply(view);
            if (resolved == null) {
                continue;
            }
            if (plans == null) {
                plans = new ArrayList<>();
            }
            plans.add(new Object[] {provider[2], resolved});
        }
        frame[3] = plans;
    }

    public static boolean isPinned() {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        return stack != null && !stack.isEmpty() && stack.getLast()[2] != UNPINNED;
    }

    public static Object pinned() {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        return stack == null || stack.isEmpty() ? null : stack.getLast()[2];
    }

    @SuppressWarnings("unchecked")
    public static void markFeature(Object placed) {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        if (stack == null || stack.isEmpty()) {
            return;
        }
        Object[] frame = stack.getLast();
        List<Object[]> plans = (List<Object[]>) frame[3];
        boolean skip = false;
        if (plans != null) {
            outer:
            for (Object[] plan : plans) {
                for (Object entry : (Object[]) ((Object[]) plan[1])[0]) {
                    if (entry == placed) {
                        skip = true;
                        break outer;
                    }
                }
            }
        }
        frame[4] = skip;
    }

    public static boolean shouldSkip() {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Object[] frame = stack.getLast();
        boolean skip = Boolean.TRUE.equals(frame[4]);
        frame[4] = Boolean.FALSE;
        return skip;
    }

    public static void end() {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        if (stack != null && !stack.isEmpty()) {
            stack.removeLast();
            if (stack.isEmpty()) {
                CONTEXT.remove();
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static void decorate(Object level, Object origin, List<?> features, Object random, Object placer,
                                long seed, int stage, Set<?> biomes) {
        ArrayDeque<Object[]> stack = CONTEXT.get();
        Object[] frame = (stack == null || stack.isEmpty()) ? null : stack.getLast();
        boolean captured = frame != null && Boolean.TRUE.equals(frame[1]);
        Object[][] callbacks = stageCallbacks;
        if (callbacks.length > 0) {
            Object[] payload = null;
            for (Object[] entry : callbacks) {
                if (((Integer) entry[1]).intValue() == stage) {
                    if (payload == null) {
                        payload = new Object[] {level, origin, features, random, placer, seed, stage, captured};
                    }
                    ((Consumer<Object[]>) entry[2]).accept(payload);
                }
            }
        }
        if (frame == null || !captured) {
            return;
        }
        List<Object[]> plans = (List<Object[]>) frame[3];
        if (plans == null) {
            return;
        }
        for (Object[] plan : plans) {
            ((Consumer<Object[]>) plan[0]).accept(
                    new Object[] {level, origin, features, random, placer, seed, stage, biomes, plan[1]});
        }
    }
}
