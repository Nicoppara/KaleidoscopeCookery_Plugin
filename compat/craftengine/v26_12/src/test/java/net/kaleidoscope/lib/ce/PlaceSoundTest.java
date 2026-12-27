package net.kaleidoscope.lib.ce;

import java.util.Optional;
import net.momirealms.craftengine.core.block.BlockSounds;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlaceSoundTest {
    @Test void unwrapsOnlyThePlacementSoundAndRespectsSilentBlocks() {
        var adapter = new TypedAdapterFactory().create(null, null);
        var glass = SoundData.of(Key.of("minecraft:block.glass.place"));
        var silent = Optional.<SoundData>empty();
        var sounds = new BlockSounds(silent, silent, Optional.of(glass), silent, silent);
        assertSame(glass, adapter.blockPlaceSound(sounds).orElseThrow());
        assertTrue(adapter.blockPlaceSound(BlockSounds.EMPTY).isEmpty());
    }
}
