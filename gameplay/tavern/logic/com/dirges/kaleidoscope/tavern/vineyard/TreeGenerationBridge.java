package com.dirges.kaleidoscope.tavern.vineyard;

import java.util.ArrayDeque;
import java.util.function.BiFunction;
import java.util.concurrent.atomic.AtomicReference;

/** Injected into the server loader; only JDK types cross into the plugin callback. */
public final class TreeGenerationBridge {
    public static final AtomicReference<BiFunction<String, Object[], Object>> handler = new AtomicReference<>();
    private static final ThreadLocal<ArrayDeque<Object[]>> FRAMES = new ThreadLocal<>();
    private TreeGenerationBridge() { }
    public static void begin(Object feature, Object[] args) {
        var stack = FRAMES.get();
        if (stack == null) { stack = new ArrayDeque<>(); FRAMES.set(stack); }
        var callback = handler.get();
        Object[] frame = {callback, null, null};
        stack.addLast(frame);
        try { if (callback != null) frame[1] = callback.apply("begin", new Object[]{feature, args}); }
        catch (Throwable error) { end(); throw error; }
    }
    private static Object[] current() {
        var stack = FRAMES.get(); return stack == null ? null : stack.peekLast();
    }
    public static boolean empty(boolean original) {
        Object[] frame = current();
        return original && (frame == null || frame[1] == null);
    }
    public static void context(Object context) {
        Object[] frame = current();
        if (frame != null && frame[1] != null && frame[2] == null) frame[2] = context;
    }
    @SuppressWarnings("unchecked")
    public static void decorate() {
        Object[] frame = current();
        if (frame != null && frame[1] != null && frame[2] != null)
            ((BiFunction<String, Object[], Object>) frame[0]).apply("decorate", new Object[]{frame[1], frame[2]});
    }
    public static void end() {
        var stack = FRAMES.get();
        if (stack == null) return;
        stack.pollLast(); if (stack.isEmpty()) FRAMES.remove();
    }
}
