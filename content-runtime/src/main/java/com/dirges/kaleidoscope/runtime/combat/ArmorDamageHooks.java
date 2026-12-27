package com.dirges.kaleidoscope.runtime.combat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Unified priority-ordered hook chain for LivingEntity.getDamageAfterArmorAbsorb and
 * LivingEntity.getDamageAfterMagicAbsorb across all Kaleidoscope plugins.
 */
public final class ArmorDamageHooks {
    public enum Stage {
        ARMOR,
        MAGIC
    }

    @FunctionalInterface
    public interface DamageModifier {
        /**
         * Return a non-null replacement damage value to override vanilla reduction (short-circuiting
         * lower-priority modifiers), or {@code null} to fall through.
         */
        Float modify(Object nativeLivingEntity, Object nativeDamageSource, float damage);
    }

    private static final class Entry {
        final Plugin owner;
        final Stage stage;
        final int priority;
        final DamageModifier modifier;
        volatile boolean active = true;

        Entry(Plugin owner, Stage stage, int priority, DamageModifier modifier) {
            this.owner = owner;
            this.stage = stage;
            this.priority = priority;
            this.modifier = modifier;
        }
    }

    private static final class NativeHolder {
        static final MethodHandle INSTALL;
        static final MethodHandle SET_ACTIVE;

        static {
            try {
                Class<?> compat = Class.forName("com.dirges.kaleidoscope.runtime.combat.compat.DamageArmorNativeHook");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                INSTALL = lookup.unreflect(compat.getMethod("install", MethodHandle.class, MethodHandle.class, boolean.class, boolean.class));
                SET_ACTIVE = lookup.unreflect(compat.getMethod("setActive", boolean.class, boolean.class))
                        .asType(MethodType.methodType(void.class, Object.class, boolean.class, boolean.class));
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }

    private static final ArmorDamageHooks INSTANCE = new ArmorDamageHooks();

    private final CopyOnWriteArrayList<Entry> armorEntries = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Entry> magicEntries = new CopyOnWriteArrayList<>();
    private AutoCloseable nativeHook;

    private ArmorDamageHooks() { }

    public static ArmorDamageHooks instance() {
        return INSTANCE;
    }

    public void register(Plugin owner, Stage stage, int priority, DamageModifier modifier) {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(modifier, "modifier");
        CopyOnWriteArrayList<Entry> list = stage == Stage.ARMOR ? this.armorEntries : this.magicEntries;
        list.add(new Entry(owner, stage, priority, modifier));
        list.sort(Comparator.comparingInt(entry -> entry.priority));
        installIfNeeded();
        syncNativeActive();
    }

    /**
     * Dynamically toggles whether modifiers registered by {@code owner} for {@code stage} are active.
     * When all owners in a stage report inactive, the native hook bit in {@code ServerCallbackRegistry.activeMask}
     * is cleared for a ~0.5ns idle fast path.
     */
    public void setActive(Plugin owner, Stage stage, boolean active) {
        Objects.requireNonNull(stage, "stage");
        CopyOnWriteArrayList<Entry> list = stage == Stage.ARMOR ? this.armorEntries : this.magicEntries;
        boolean changed = false;
        for (Entry entry : list) {
            if (entry.owner == owner && entry.active != active) {
                entry.active = active;
                changed = true;
            }
        }
        if (changed) {
            syncNativeActive();
        }
    }

    public void unregisterAll(Plugin owner) {
        if (owner == null) {
            return;
        }
        this.armorEntries.removeIf(entry -> entry.owner == owner);
        this.magicEntries.removeIf(entry -> entry.owner == owner);
        uninstallIfUnused();
        syncNativeActive();
    }

    /** Clears all entries (for isolated unit tests). */
    public void resetForTest() {
        this.armorEntries.clear();
        this.magicEntries.clear();
    }

    public Float evaluate(Stage stage, Object nativeLivingEntity, Object nativeDamageSource, float damage) {
        CopyOnWriteArrayList<Entry> list = stage == Stage.ARMOR ? this.armorEntries : this.magicEntries;
        for (Entry entry : list) {
            if (!entry.active || (entry.owner != null && !entry.owner.isEnabled())) {
                continue;
            }
            Float replacement = entry.modifier.modify(nativeLivingEntity, nativeDamageSource, damage);
            if (replacement != null) {
                return replacement;
            }
        }
        return null;
    }

    private Float dispatchArmor(Object target, Object source, float damage) {
        return evaluate(Stage.ARMOR, target, source, damage);
    }

    private Float dispatchMagic(Object target, Object source, float damage) {
        return evaluate(Stage.MAGIC, target, source, damage);
    }

    private boolean hasActive(CopyOnWriteArrayList<Entry> list) {
        for (Entry entry : list) {
            if (entry.active && (entry.owner == null || entry.owner.isEnabled())) {
                return true;
            }
        }
        return false;
    }

    private synchronized void syncNativeActive() {
        AutoCloseable active = this.nativeHook;
        if (active == null) {
            return;
        }
        try {
            NativeHolder.SET_ACTIVE.invokeExact((Object) active, hasActive(this.armorEntries), hasActive(this.magicEntries));
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot update DamageArmorNativeHook active state", error);
        }
    }

    private synchronized void installIfNeeded() {
        if (this.nativeHook != null || Bukkit.getServer() == null) {
            return;
        }
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            MethodType type = MethodType.methodType(Float.class, Object.class, Object.class, float.class);
            MethodHandle armorFn = lookup.findVirtual(ArmorDamageHooks.class, "dispatchArmor", type).bindTo(this);
            MethodHandle magicFn = lookup.findVirtual(ArmorDamageHooks.class, "dispatchMagic", type).bindTo(this);
            this.nativeHook = (AutoCloseable) NativeHolder.INSTALL.invokeExact(
                    armorFn, magicFn, hasActive(this.armorEntries), hasActive(this.magicEntries));
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot install DamageArmorNativeHook", error);
        }
    }

    private synchronized void uninstallIfUnused() {
        if (this.nativeHook == null || !this.armorEntries.isEmpty() || !this.magicEntries.isEmpty()) {
            return;
        }
        AutoCloseable active = this.nativeHook;
        this.nativeHook = null;
        try {
            active.close();
        } catch (Exception error) {
            throw new IllegalStateException("Cannot uninstall DamageArmorNativeHook", error);
        }
    }
}
