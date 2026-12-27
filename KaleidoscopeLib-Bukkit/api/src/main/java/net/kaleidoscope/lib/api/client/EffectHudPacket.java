package net.kaleidoscope.lib.api.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Full replacement snapshot for one module, shared with the client. */
public record EffectHudPacket(String source, List<Effect> effects, Integer serverTick, Float tipsyStrength) {
    public static final String CHANNEL = "kaleidoscope:effect_hud_v1";
    public static final String TIMED_CHANNEL = "kaleidoscope:effect_hud_v2";
    public static final String CAMERA_CHANNEL = "kaleidoscope:effect_hud_v3";
    public static final int MAX_BYTES = 8192;
    private static final int MAX_EFFECTS = 32;

    public record Effect(String id, int ticks, int amplifier) {
        public Effect {
            if (!id.matches("[a-z0-9_.-]{1,48}:[a-z0-9/._-]{1,80}") || ticks <= 0 || amplifier < 0 || amplifier > 255)
                throw new IllegalArgumentException("Invalid HUD effect");
        }
    }

    public EffectHudPacket(String source, List<Effect> effects) {
        this(source, effects, null);
    }

    public EffectHudPacket(String source, List<Effect> effects, Integer serverTick) {
        this(source, effects, serverTick, null);
    }

    public EffectHudPacket {
        effects = List.copyOf(effects);
        if (tipsyStrength != null && (serverTick == null || !TipsyMotion.validStrength(tipsyStrength)))
            throw new IllegalArgumentException("Invalid camera strength");
        if (!source.matches("[a-z0-9_.-]{1,48}") || effects.size() > MAX_EFFECTS)
            throw new IllegalArgumentException("Invalid HUD snapshot");
    }

    public byte[] encode() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            if (serverTick != null) out.writeInt(serverTick);
            if (tipsyStrength != null) out.writeFloat(tipsyStrength);
            out.writeUTF(source);
            out.writeByte(effects.size());
            for (Effect effect : effects) {
                out.writeUTF(effect.id());
                out.writeInt(effect.ticks());
                out.writeByte(effect.amplifier());
            }
        }
        return bytes.toByteArray();
    }

    public static EffectHudPacket decode(byte[] bytes) throws IOException {
        return decode(bytes, false);
    }

    public static EffectHudPacket decode(byte[] bytes, boolean timed) throws IOException {
        return decode(bytes, timed ? TIMED_CHANNEL : CHANNEL);
    }

    public static EffectHudPacket decode(byte[] bytes, String channel) throws IOException {
        boolean camera = CAMERA_CHANNEL.equals(channel);
        boolean timed = camera || TIMED_CHANNEL.equals(channel);
        if (!timed && !CHANNEL.equals(channel)) throw new IOException("Unknown HUD channel");
        if (bytes.length > MAX_BYTES) throw new IOException("Oversized HUD payload");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            Integer serverTick = timed ? in.readInt() : null;
            Float strength = camera ? in.readFloat() : null;
            String source = in.readUTF();
            int count = in.readUnsignedByte();
            if (count > MAX_EFFECTS) throw new IOException("Too many HUD effects");
            List<Effect> effects = new ArrayList<>(count);
            for (int i = 0; i < count; i++)
                effects.add(new Effect(in.readUTF(), in.readInt(), in.readUnsignedByte()));
            if (in.read() != -1) throw new IOException("Unexpected HUD payload data");
            return new EffectHudPacket(source, effects, serverTick, strength);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid HUD payload", invalid);
        }
    }
}
