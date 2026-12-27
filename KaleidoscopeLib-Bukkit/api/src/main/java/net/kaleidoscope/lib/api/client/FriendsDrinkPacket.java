package net.kaleidoscope.lib.api.client;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.ArrayList;

/** A full snapshot of nearby, affected non-player entities. Empty clears the previous view. */
public record FriendsDrinkPacket(List<Target> targets) {
    public static final String CHANNEL = "kaleidoscope:friends_drink_v1";
    public static final int RANGE = 64;
    public static final int INTERVAL = 20;
    public static final int MAX_TARGETS = 2048;
    public static final int LIMIT = MAX_TARGETS * 8;

    public record Target(int entityId, int ticks) {
        public Target {
            if (ticks <= 0) throw new IllegalArgumentException("Invalid drink duration");
        }
    }

    public FriendsDrinkPacket {
        if (targets.size() > MAX_TARGETS) throw new IllegalArgumentException("Too many drink targets");
        targets = List.copyOf(targets);
    }

    public byte[] encode() {
        var bytes = ByteBuffer.allocate(targets.size() * 8);
        for (var target : targets) bytes.putInt(target.entityId).putInt(target.ticks);
        return bytes.array();
    }

    public static FriendsDrinkPacket decode(byte[] bytes) {
        if (bytes.length > LIMIT || bytes.length % 8 != 0) throw new IllegalArgumentException("Invalid drink packet");
        var data = ByteBuffer.wrap(bytes);
        var targets = new ArrayList<Target>(bytes.length / 8);
        while (data.hasRemaining()) targets.add(new Target(data.getInt(), data.getInt()));
        return new FriendsDrinkPacket(targets);
    }
}
