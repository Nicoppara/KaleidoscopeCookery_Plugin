package net.kaleidoscope.client;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import net.kaleidoscope.lib.api.client.EffectHudPacket;
import net.kaleidoscope.lib.api.client.TipsyMotion;

/** Per-source clocks run on the client game thread, independently of rendering. */
final class EffectTimeline {
    private static final int TIMEOUT = 300;
    private final Map<String, Source> sources = new HashMap<>();
    private long tick;
    private boolean dreaming;
    private float tipsyStrength;

    private record Source(long received, Integer serverTick, Map<String, Timer> timers, float strength) {}

    static final class Timer {
        final int amplifier;
        final int reported;
        private int remaining;
        private int correction;

        Timer(EffectHudPacket.Effect entry, Timer previous, Integer elapsed) {
            amplifier = entry.amplifier();
            reported = remaining = entry.ticks();
            if (previous == null || previous.amplifier != amplifier) return;
            if (elapsed != null) {
                // Snap on a new deadline. Allow one tick for scheduling either side of decay.
                if (Math.abs((long) previous.reported - elapsed - reported) > 1) return;
            } else if (reported > previous.reported || Math.abs(previous.remaining - reported) > 4) {
                // Legacy servers lack timestamps. Only smooth small differences.
                return;
            }
            // A delayed final heartbeat must not flash an expired icon back on screen.
            if (previous.remaining == 0 && reported >= 20) return;
            remaining = previous.remaining;
            correction = reported - remaining;
        }

        int remaining() { return remaining; }

        boolean advance(boolean adjust) {
            if (remaining <= 0) return false;
            int step = adjust ? Integer.signum(correction) : 0;
            remaining = Math.max(0, remaining - 1 + step);
            correction -= step;
            return step != 0 || remaining == 0;
        }
    }

    void update(EffectHudPacket packet) {
        if (packet.effects().isEmpty()) {
            if (sources.remove(packet.source()) != null) refreshMotion();
            return;
        }
        Source before = sources.get(packet.source());
        Integer elapsed = null;
        if (before != null && before.serverTick != null && packet.serverTick() != null) {
            elapsed = packet.serverTick() - before.serverTick;
            // Play packets are ordered. Respawns and server switches can reset entity age.
            if (elapsed < 0) before = null;
        } else if (packet.serverTick() != null || (before != null && before.serverTick != null)) {
            before = null;
        }
        var timers = new HashMap<String, Timer>();
        for (var entry : packet.effects()) {
            var previous = before == null ? null : before.timers.get(entry.id());
            timers.put(entry.id(), new Timer(entry, previous, elapsed));
        }
        float strength = packet.tipsyStrength() == null ? TipsyMotion.DEFAULT_STRENGTH : packet.tipsyStrength();
        sources.put(packet.source(), new Source(tick, packet.serverTick(), timers, strength));
        refreshMotion();
    }

    /** Returns true only when a normal vanilla tick would give a different display. */
    boolean advance() {
        if (sources.isEmpty()) return false;
        boolean changed = false;
        tick++;
        var iterator = sources.values().iterator();
        while (iterator.hasNext()) {
            Source source = iterator.next();
            if (tick - source.received >= TIMEOUT) {
                iterator.remove();
                changed = true;
                continue;
            }
            for (Timer timer : source.timers.values()) changed |= timer.advance(tick % 4 == 0);
        }
        if (changed) refreshMotion();
        return changed;
    }

    int friendsDrink() {
        var source = sources.get("kaleidoscope_world_liquor");
        if (source == null) return 0;
        var timer = source.timers.get("smc:ohh_ye_ye");
        return timer == null ? 0 : timer.remaining;
    }

    boolean lavaSwimming() {
        var source = sources.get("kaleidoscope_chinesefood");
        if (source == null) return false;
        var timer = source.timers.get("kaleidoscope_chinesefood:lava_swim");
        return timer != null && timer.remaining > 0;
    }

    boolean dreaming() { return dreaming; }
    float tipsyStrength() { return tipsyStrength; }

    // Camera, travel and pose hooks can all run several times between timer changes.
    private void refreshMotion() {
        dreaming = false;
        tipsyStrength = 0;
        boolean hasTipsy = false;
        for (var source : sources.values()) {
            var dream = source.timers.get("kaleidoscope_end:dream");
            if (dream != null && dream.remaining > 0) dreaming = true;
            var tipsy = source.timers.get(TipsyMotion.EFFECT);
            if (!hasTipsy && tipsy != null && tipsy.remaining > 0) {
                tipsyStrength = source.strength;
                hasTipsy = true; // A configured strength of zero also wins.
            }
            if (dreaming && hasTipsy) break;
        }
    }

    Map<String, Timer> active() {
        var combined = new TreeMap<String, Timer>();
        for (var source : sources.values()) {
            source.timers.forEach((id, timer) -> {
                if (timer.remaining > 0) combined.merge(id, timer, (a, b) -> a.remaining >= b.remaining ? a : b);
            });
        }
        return combined;
    }

    void clear() {
        sources.clear();
        refreshMotion();
        tick = 0;
    }
}
