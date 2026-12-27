package net.kaleidoscope.lib.api.client;

import java.nio.ByteBuffer;
import java.util.Map;

/** One complete 16³ section. An empty section removes an earlier snapshot. */
public record OilSection(int x, int y, int z, byte[] cells) {
    // The original fast_block_render_v1 probe is also sent by clients with no renderer.
    public static final String CHANNEL = "kaleidoscope:oil_sections_v1";
    public static final int MAX_BYTES = 12 + 4096 * 3;

    public static int index(int x, int y, int z) {
        return (x & 15) | (z & 15) << 4 | (y & 15) << 8;
    }

    public static byte[] encode(int x, int y, int z, Map<Integer, Byte> values) {
        ByteBuffer out = ByteBuffer.allocate(12 + values.size() * 3);
        out.putInt(x).putInt(y).putInt(z);
        values.forEach((index, code) -> {
            if (index < 0 || index >= 4096 || code < 1 || code > 48) throw new IllegalArgumentException();
            out.putShort(index.shortValue()).put(code);
        });
        return out.array();
    }

    public static OilSection decode(byte[] data) {
        if (data.length < 12 || data.length > MAX_BYTES || data.length % 3 != 0) return null;
        ByteBuffer in = ByteBuffer.wrap(data);
        int x = in.getInt(), y = in.getInt(), z = in.getInt();
        if (Math.abs((long)x) > 1875000 || Math.abs((long)z) > 1875000 || y < -128 || y >= 128) return null;
        byte[] cells = new byte[in.hasRemaining() ? 4096 : 0];
        while (in.hasRemaining()) {
            int index = in.getShort();
            byte code = in.get();
            if (index < 0 || index >= 4096 || code < 1 || code > 48 || cells[index] != 0) return null;
            cells[index] = code;
        }
        return new OilSection(x, y, z, cells);
    }
}
