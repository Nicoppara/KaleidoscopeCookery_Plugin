package com.dirges.kaleidoscope.runtime.hook;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Single-class registry injected into the server classloader so ByteBuddy @Advice hooks
 * dispatch directly to addon callbacks with zero reflection and zero $*.class inner classes.
 */
public final class ServerCallbackRegistry {
    public static final int SLOT_POWDER_SNOW = 0;
    public static final int SLOT_WALKER_LAVA = 1;
    public static final int SLOT_WALKER_VOID = 2;
    public static final int SLOT_DOLL = 3;
    public static final int SLOT_DAMAGE_ARMOR = 4;
    public static final int SLOT_DAMAGE_MAGIC = 5;
    public static final int SLOT_CONSUMPTION = 6;
    public static final int SLOT_EFFECT_PARTICLES = 7;
    public static final int SLOT_KNIFE = 8;
    public static final int SLOT_SHAPE_UNLOAD = 9;
    public static final int SLOT_FEATURE_WEAVE = 10;
    public static final int SLOT_DOLL_TICK = 11;
    public static final int SLOT_DOLL_POSE = 12;
    public static final int SLOT_DOLL_ATTACHMENT = 13;
    public static final int SLOT_DOLL_HURT = 14;
    public static final int SLOT_DOLL_PICK = 15;

    private static final int FIRST_DYNAMIC_SLOT = 16;
    private static final int MAX_SLOTS = 64;

    private static final ConcurrentHashMap<String, Object> HOOKS = new ConcurrentHashMap<>();
    // Slot allocation is serialized by allocateSlot. Reads during dispatch use SLOTS.
    private static final java.util.Map<String, Integer> ALLOCATED_SLOTS = new java.util.HashMap<>();
    private static final AtomicReferenceArray<Object> SLOTS = new AtomicReferenceArray<>(MAX_SLOTS);
    private static int nextDynamicSlot = FIRST_DYNAMIC_SLOT;

    public static volatile long activeMask;

    private ServerCallbackRegistry() { }

    public static void bind(String key, Object callback) {
        if (key == null) {
            throw new IllegalArgumentException("Hook key must not be null");
        }
        if (callback == null) {
            HOOKS.remove(key);
        } else {
            HOOKS.put(key, callback);
        }
    }

    public static void unbind(String key, Object callback) {
        if (key != null && callback != null) {
            HOOKS.remove(key, callback);
        }
    }

    public static void unbind(String key) {
        if (key != null) {
            HOOKS.remove(key);
        }
    }

    public static Object get(String key) {
        return key == null ? null : HOOKS.get(key);
    }

    public static synchronized int allocateSlot(String key) {
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException("Hook slot key must not be empty");
        }
        Integer existing = ALLOCATED_SLOTS.get(key);
        if (existing != null) {
            return existing.intValue();
        }
        if (nextDynamicSlot >= MAX_SLOTS) {
            throw new IllegalStateException("ServerCallbackRegistry dynamic slot capacity (64) exhausted");
        }
        int slot = nextDynamicSlot++;
        ALLOCATED_SLOTS.put(key, Integer.valueOf(slot));
        return slot;
    }

    public static synchronized void bindSlot(int slot, Object callback) {
        checkSlot(slot);
        if (callback == null) {
            activeMask &= ~(1L << slot);
            SLOTS.set(slot, null);
        } else {
            SLOTS.set(slot, callback);
            activeMask |= (1L << slot);
        }
    }

    public static synchronized void unbindSlot(int slot, Object expected) {
        checkSlot(slot);
        if (expected == null || SLOTS.get(slot) == expected) {
            activeMask &= ~(1L << slot);
            SLOTS.set(slot, null);
        }
    }

    public static synchronized void unbindSlot(int slot) {
        unbindSlot(slot, null);
    }

    public static synchronized void setSlotActive(int slot, boolean active) {
        checkSlot(slot);
        long mask = activeMask;
        long bit = 1L << slot;
        long next = active ? mask | bit : mask & ~bit;
        if (next != mask) activeMask = next;
    }

    public static Object getSlot(int slot) {
        return SLOTS.get(slot);
    }

    public static boolean isSlotActive(int slot) {
        return (activeMask & (1L << slot)) != 0L;
    }

    private static void checkSlot(int slot) {
        if (slot < 0 || slot >= MAX_SLOTS) {
            throw new IllegalArgumentException("Hook slot out of range [0, 63]: " + slot);
        }
    }
}
