package com.dirges.kaleidoscope.runtime.effect;

import java.util.Set;
import net.kaleidoscope.lib.api.client.*;
import org.junit.jupiter.api.Test;
import static net.kaleidoscope.lib.api.client.ClientProtocol.*;
import static org.junit.jupiter.api.Assertions.*;

class ClientProtocolTest {
    @Test void oneSubscriptionRoutesEverySupportedType() {
        String[] types = {EffectHudPacket.CAMERA_CHANNEL, MOTION, FriendsDrinkPacket.CHANNEL,
                PreviewPacket.CHANNEL, BINDER, VISUAL+"numb_crosshair/self_v1", VISUAL+"painting_shapes/v1",
                VISUAL+"oil_press_strike/v2", VISUAL+"skewer_eating/v1", OIL};
        for (int i = 0; i < types.length; i++) {
            byte[] frame = encode(types[i], new byte[0]);
            assertArrayEquals(new byte[]{(byte)i}, frame);
            assertEquals(types[i], type(frame));
            assertEquals(FULL, transport(Set.of(FULL), types[i]));
            assertEquals(types[i].equals(OIL) ? null : BASIC, transport(Set.of(BASIC), types[i]));
            assertFalse(supports(Set.of(types[i]), types[i]));
        }
        assertFalse(supports(Set.of(FULL), "minecraft:register"));
    }

    @Test void onlyExactKitchenRequestsReachTheirOwnListener() {
        for (String wire : Set.of(BASIC, FULL)) {
            for (String name : Set.of(BINDER, PreviewPacket.CHANNEL)) {
                int length = name.equals(BINDER) ? 9 : 20;
                byte[] body = new byte[length];
                body[length - 1] = 42;
                var frame = encode(name, body);
                assertArrayEquals(body, request(wire, name, frame));
                assertNull(request(name, name, frame));
                assertNull(request(wire, name, encode(MOTION, body)));
                assertNull(request(wire, name, encode(name, new byte[length - 1])));
                assertNull(request(wire, name, encode(name, new byte[length + 1])));
                assertNull(request(wire, name.equals(BINDER) ? PreviewPacket.CHANNEL : BINDER, frame));
            }
        }
        assertNull(type(new byte[0]));
        assertNull(type(new byte[]{-1}));
        assertNull(type(new byte[32767]));
        assertThrows(IllegalArgumentException.class, () -> encode("minecraft:register", new byte[0]));
    }
}
