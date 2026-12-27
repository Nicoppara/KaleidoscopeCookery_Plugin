package net.kaleidoscope.lib.ce;

import net.momirealms.craftengine.core.block.BlockSounds;
import net.momirealms.craftengine.core.sound.SoundData;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlaceSoundTest {
    @Test void readsTheLegacyPlacementSlot() {
        var adapter = new TypedAdapterFactory().create(null, null);
        var glass = SoundData.of(Key.of("minecraft:block.glass.place"));
        var silent = SoundData.EMPTY;
        var sounds = new BlockSounds(silent, silent, glass, silent, silent);
        assertSame(glass, adapter.blockPlaceSound(sounds).orElseThrow());
    }
}
