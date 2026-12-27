package com.dirges.kaleidoscope.tavern.interior;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;

class TableEndsTest {
    @Test void onlySubscribeToChunksTouchedByTheChosenAxis() {
        for (int i = -32; i <= 32; i++) {
            var pos = new BlockPos(i, 5, i);
            for (var axis : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z}) {
                var ends = TableBehavior.Ends.of(pos, axis);
                long[] chunks = ends.chunks(pos);
                assertEquals((i & 15) == 0 || (i & 15) == 15 ? 2 : 1, chunks.length);
                for (var block : java.util.List.of(pos, ends.positive(), ends.negative())) {
                    long expected = ChunkPos.asLong(block.x() >> 4, block.z() >> 4);
                    assertTrue(java.util.Arrays.stream(chunks).anyMatch(key -> key == expected));
                }
            }
        }
    }
}
