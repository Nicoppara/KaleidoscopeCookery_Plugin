package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.api.client.TipsyMotion;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import org.bukkit.entity.Player;

/** Vanilla rotation packets have no roll axis. Approximate the sway with yaw and pitch. */
final class TipsyCamera {
    private final Map<UUID, View> views = new ConcurrentHashMap<>();

    private static final class Axis {
        float offset;
        float base;
        float observed;
        final float[] recent = new float[8];
        int sent;

        Axis(float angle) {
            observed = base = angle;
            java.util.Arrays.fill(recent, angle);
        }

        void observe(float angle) {
            if (observed == angle) return;
            observed = angle;
            // Delayed echoes of absolute rotation packets must not become new mouse input.
            for (float previous : recent) if (previous == angle) return;
            base = angle - offset;
        }

        void record(float next) {
            recent[sent] = base + next;
            sent = (sent + 1) % recent.length;
            offset = next;
        }
    }

    private static final class View {
        final Player player;
        final GameplayNativeBridge bridge;
        final Axis yaw, pitch;
        int age;

        View(Player player) {
            this.player = player;
            bridge = NativeGameplay.bridge();
            yaw = new Axis(player.getYaw());
            pitch = new Axis(player.getPitch());
        }

        void move(float nextYaw, float nextPitch) {
            yaw.observe(player.getYaw());
            pitch.observe(player.getPitch());
            pitch.base = Math.clamp(pitch.base, -90f, 90f);
            // Only undo the pitch that the client could actually apply near straight up/down.
            nextPitch = Math.clamp(nextPitch, -90f - pitch.base, 90f - pitch.base);
            float dy = nextYaw - yaw.offset;
            float dp = nextPitch - pitch.offset;
            if ((nextYaw != 0 || nextPitch != 0) && Math.abs(dy) < .01f && Math.abs(dp) < .01f) return;
            bridge.sendViewRotation(player, yaw.base + nextYaw, pitch.base + nextPitch, dy, dp);
            yaw.record(nextYaw);
            pitch.record(nextPitch);
        }
    }

    void tick(Player player, int remaining, float strength) {
        if (strength == 0 || remaining <= 1 || player.isDead() || player.isSleeping()) {
            reset(player);
            return;
        }
        UUID id = player.getUniqueId();
        View view = views.get(id);
        if (view == null || view.player != player) {
            view = new View(player);
            views.put(id, view);
        }
        if (++view.age % 2 != 0) return;
        float fade = Math.min(1f, Math.min(view.age, remaining) / 8f);
        double tick = view.bridge.entityTicks(player);
        float amplitude = fade * strength;
        // A slower, phase-shifted vertical component avoids a fixed diagonal movement.
        float pitch = (float) (Math.cos(tick / 23.0) * .32 + Math.sin(tick / 14.0) * .13);
        view.move(TipsyMotion.degrees(tick) * amplitude, pitch * amplitude);
    }

    void reset(Player player) {
        if (views.isEmpty()) return;
        View view = detach(player);
        if (view != null && (view.yaw.offset != 0 || view.pitch.offset != 0)
                && player.isOnline() && !player.isDead()) view.move(0, 0);
    }

    void forget(Player player) {
        detach(player);
    }

    private View detach(Player player) {
        var id = player.getUniqueId();
        var view = views.get(id);
        return view != null && view.player == player && views.remove(id, view) ? view : null;
    }
}
