package com.dirges.kaleidoscope.nether.platform;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;

class NetherHookLifecycleTest {
    @ParameterizedTest
    @ValueSource(strings = {"v1_21_R1", "v1_21_R2", "v1_21_R3", "v1_21_R4", "v1_21_R5",
            "v1_21_R6", "v1_21_R7", "v26_1_R1", "v26_2_R1", "v26_3", "26.4", "26.4.1"})
    void blazeAdviceReachesAllThreeMethods(String revision) throws Exception {
        var jar = (revision.startsWith("26.4")
                ? new File(System.getProperty("kaleidoscope.projectRoot"), ".tmp/addon-deps/paper-server-" + revision + ".jar")
                : new File(System.getProperty("kaleidoscope.nmsInputs"), revision + ".jar"));
        try (var locator = new ClassFileLocator.Compound(ClassFileLocator.ForJarFile.of(jar),
                ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()))) {
            var pool = TypePool.Default.of(locator);
            String path = "net.minecraft.world.entity.projectile.";
            String modern = path + "throwableitemprojectile.Snowball";
            String ball = locator.locate(modern).isResolved() ? modern : path + "Snowball";
            String ballBase = path + "throwableitemprojectile.ThrowableBallProjectile";
            if (locator.locate(ballBase).isResolved()) ball = ballBase;
            Set<String> hooked = new HashSet<>();
            for (String name : List.of(path + "ThrowableProjectile", ball)) {
                var builder = new ByteBuddy().redefine(pool.describe(name).resolve(), locator);
                var bytes = BlazeHeartCompat.visitor(builder, 20).make(pool).getBytes();
                new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override public MethodVisitor visitMethod(int access, String method, String desc, String sig, String[] exceptions) {
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override public void visitMethodInsn(int opcode, String owner, String call, String descriptor, boolean itf) {
                                if (owner.endsWith("/ServerCallbackRegistry") && call.equals("getSlot")) hooked.add(method);
                            }
                        };
                    }
                }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            assertEquals(Set.of("tick", "onHit", "onHitEntity"), hooked);
        }
    }

    @Test void blazeCallbacksUseOneActivationGate() {
        int slot = ServerCallbackRegistry.allocateSlot("test:blaze");
        var ticks = new AtomicInteger();
        Object[] callbacks = {
                (Consumer<Object>) raw -> ticks.incrementAndGet(),
                (BiPredicate<Object, Object>) (raw, hit) -> raw == hit,
                (Predicate<Object>) raw -> raw == ticks
        };
        ServerCallbackRegistry.bindSlot(slot, callbacks);
        try {
            for (boolean active : new boolean[]{false, true, false}) {
                ServerCallbackRegistry.setSlotActive(slot, active);
                BlazeHeartCompat.Tick.exit(ticks, slot);
                assertEquals(active, BlazeHeartCompat.Hit.enter(ticks, ticks, slot));
                assertEquals(active, BlazeHeartCompat.EntityHit.enter(ticks, slot));
                assertFalse(BlazeHeartCompat.Hit.enter(ticks, new Object(), slot));
            }
            assertEquals(1, ticks.get());
        } finally {
            ServerCallbackRegistry.unbindSlot(slot, callbacks);
        }
        assertNull(ServerCallbackRegistry.getSlot(slot));
    }

    @Test void poisonRespectsVanillaEffectsAndVictimCooldown() {
        Object cloud = new Object(), victim = new Object();
        var applied = new AtomicInteger();
        var route = new PoisonCloudBridge(raw -> raw == cloud, (c, v) -> v == victim,
                args -> args[1] == victim, (c, v) -> applied.incrementAndGet());
        assertTrue(PoisonCloudBridge.route.compareAndSet(null, route));
        try {
            assertTrue(PoisonCloudBridge.hasEffects(false, cloud));
            assertTrue(PoisonCloudBridge.hasEffects(true, new Object()));
            assertFalse(PoisonCloudBridge.noEligibleEffect(true, cloud, victim));
            assertFalse(PoisonCloudBridge.accept(cloud, victim, List.of(), Map.of(victim, 1)));
            assertTrue(PoisonCloudBridge.accept(cloud, victim, List.of(), Map.of()));
            PoisonCloudBridge.apply(cloud, victim);
        } finally {
            PoisonCloudBridge.route.compareAndSet(route, null);
        }
        PoisonCloudBridge.apply(cloud, victim);
        assertEquals(1, applied.get());
        assertFalse(PoisonCloudBridge.hasEffects(false, cloud));
    }
}
