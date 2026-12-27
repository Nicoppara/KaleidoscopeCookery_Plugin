package net.kaleidoscope.lib.api.client;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** One channel per connection. Only the native renderer advertises FULL.
 * The byte index is part of the v1 wire format. Append entries only. */
public final class ClientProtocol {
    public static final String BASIC = "kaleidoscope:play_v1";
    public static final String FULL = "kaleidoscope:play_full_v1";
    public static final String BINDER = "kaleidoscope:binder";
    public static final String MOTION = "kaleidoscope:dream_motion_v1";
    public static final String VISUAL = "dirges_kaleidoscope:";
    public static final String OIL = "kaleidoscope:oil_sections_v1";
    private static final List<String> TYPES = List.of(
            EffectHudPacket.CAMERA_CHANNEL, MOTION, FriendsDrinkPacket.CHANNEL, PreviewPacket.CHANNEL,
            BINDER, VISUAL+"numb_crosshair/self_v1", VISUAL+"painting_shapes/v1",
            VISUAL+"oil_press_strike/v2", VISUAL+"skewer_eating/v1", OIL);
    private ClientProtocol() {}

    public static boolean multiplexed(String channel) {
        return BASIC.equals(channel) || FULL.equals(channel);
    }

    public static String transport(Set<String> listening, String type) {
        if (!TYPES.contains(type)) return null;
        if (listening.contains(FULL)) return FULL;
        return !OIL.equals(type) && listening.contains(BASIC) ? BASIC : null;
    }

    public static boolean supports(Set<String> listening, String type) {
        return transport(listening, type) != null;
    }

    public static byte[] encode(String type, byte[] body) {
        int id = TYPES.indexOf(type);
        if (id < 0 || body.length > 32765) throw new IllegalArgumentException("Invalid play payload");
        byte[] frame = new byte[body.length + 1];
        frame[0] = (byte)id;
        System.arraycopy(body, 0, frame, 1, body.length);
        return frame;
    }

    public static String type(byte[] frame) {
        if (frame.length == 0 || frame.length > 32766) return null;
        int id = Byte.toUnsignedInt(frame[0]);
        return id < TYPES.size() ? TYPES.get(id) : null;
    }

    public static byte[] request(String channel, String expected, byte[] frame) {
        int length = BINDER.equals(expected) ? 9 : PreviewPacket.CHANNEL.equals(expected) ? 20 : -1;
        if (length < 0) return null;
        if (!multiplexed(channel) || frame.length != length + 1 || !expected.equals(type(frame))) return null;
        return Arrays.copyOfRange(frame, 1, frame.length);
    }
}
