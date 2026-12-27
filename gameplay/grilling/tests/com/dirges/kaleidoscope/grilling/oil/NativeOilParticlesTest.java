package com.dirges.kaleidoscope.grilling.oil;

import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeOilParticlesTest {
    @Test void sparseAndDenseSearchSkipDistantOrUnsentSections() {
        var particles = new NativeOilParticles(null);
        var world = UUID.randomUUID();
        var owner = new Object();
        var at = new BlockPos(-17, -16, 16);
        var random = new Random(12);
        var calls = new AtomicInteger();
        particles.update(world, at, owner, true);
        particles.update(world, new BlockPos(-17, 128, 16), owner, true);
        particles.update(world, new BlockPos(720, -16, 16), owner, true);
        for (int pass = 0; pass < 2; pass++) {
            calls.set(0);
            particles.visit(world, -17, -16, 16, chunk -> {
                assertEquals(ChunkPos.asLong(-2, 1), chunk);
                calls.incrementAndGet();
                return false;
            }, random, burst -> fail("Unsent chunk"));
            assertEquals(1, calls.get());
            var bursts = new AtomicInteger();
            for (int i = 0; i < 500; i++)
                particles.visit(world, -17, -16, 16, key -> true, random, burst -> {
                    assertEquals(-17, (int) Math.floor(burst.x()));
                    assertEquals(-16, (int) Math.floor(burst.y()));
                    assertEquals(16, (int) Math.floor(burst.z()));
                    bursts.incrementAndGet();
                });
            assertTrue(bursts.get() > 0);
            for (int i = 0; i < 24; i++)
                particles.update(world, new BlockPos(1024 + 16 * i, 4, 4), owner, true);
        }
        particles.update(world, at, owner, false);
        particles.visit(world, -17, -16, 16, key -> fail("No local oil"), random, burst -> fail());
        particles.close();
    }
}
