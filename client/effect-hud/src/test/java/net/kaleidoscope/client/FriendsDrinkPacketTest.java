package net.kaleidoscope.client;

import java.util.ArrayList;
import java.util.List;
import net.kaleidoscope.lib.api.client.EffectHudPacket;
import net.kaleidoscope.lib.api.client.FriendsDrinkPacket;
import net.kaleidoscope.lib.api.client.FriendsDrinkPacket.Target;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class FriendsDrinkPacketTest {
    @Test void snapshotHasNoStaleTailAndCannotBeEditedAfterPublish() {
        var source = new ArrayList<>(List.of(new Target(3, 2), new Target(11, Integer.MAX_VALUE)));
        var packet = new FriendsDrinkPacket(source);
        source.clear();
        assertEquals(packet, FriendsDrinkPacket.decode(packet.encode()));
        assertEquals(2, packet.targets().size());
        assertEquals(List.of(), FriendsDrinkPacket.decode(new byte[0]).targets());
    }

    @Test void rejectsPartialNegativeAndOversizedRecords() {
        assertThrows(IllegalArgumentException.class, () -> FriendsDrinkPacket.decode(new byte[7]));
        assertThrows(IllegalArgumentException.class, () -> FriendsDrinkPacket.decode(new byte[8]));
        assertThrows(IllegalArgumentException.class, () -> new Target(100,-1));
        assertThrows(IllegalArgumentException.class, () -> FriendsDrinkPacket.decode(new byte[FriendsDrinkPacket.LIMIT + 8]));
    }

    @Test void localTimerIsSeparateFromOtherModules() {
        var timer = new EffectTimeline();
        var effects = List.of(new EffectHudPacket.Effect("smc:ohh_ye_ye", 2, 0));
        timer.update(new EffectHudPacket("kaleidoscope_tavern", effects, 0));
        assertEquals(0, timer.friendsDrink());
        timer.update(new EffectHudPacket("kaleidoscope_world_liquor", effects, 0));
        assertEquals(2, timer.friendsDrink());
        timer.advance();
        assertEquals(1, timer.friendsDrink());
        timer.advance();
        assertEquals(0, timer.friendsDrink());
    }
}
