package com.dirges.kaleidoscope.runtime.compat;

import java.util.function.Consumer;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.Plugin;

/** Input snapshots for motion controllers. The 1.21.2 fallback uses the sneak toggle event. */
public final class InputCompat {
    public static final int FLAG_JUMP = 1;
    public static final int FLAG_FORWARD = 2;
    public static final int FLAG_BACKWARD = 4;
    public static final int FLAG_LEFT = 8;
    public static final int FLAG_RIGHT = 16;
    public static final int FLAG_SNEAK = 32;
    public static final int FLAG_SPRINT = 64;

    public record PlayerInputState(
            boolean forward,
            boolean backward,
            boolean left,
            boolean right,
            boolean jump,
            boolean sneak,
            boolean sprint) {
        public static final PlayerInputState EMPTY = new PlayerInputState(false, false, false, false, false, false, false);

        public int flags() {
            int mask = 0;
            if (this.jump) mask |= FLAG_JUMP;
            if (this.forward) mask |= FLAG_FORWARD;
            if (this.backward) mask |= FLAG_BACKWARD;
            if (this.left) mask |= FLAG_LEFT;
            if (this.right) mask |= FLAG_RIGHT;
            if (this.sneak) mask |= FLAG_SNEAK;
            if (this.sprint) mask |= FLAG_SPRINT;
            return mask;
        }
    }

    private InputCompat() { }

    public static boolean supportsCurrentInput() {
        return VersionHelper.isOrAbove1_21_3;
    }

    public static PlayerInputState currentInput(Player player) {
        if (player == null || !supportsCurrentInput()) return PlayerInputState.EMPTY;
        var input = player.getCurrentInput();
        if (input == null) return PlayerInputState.EMPTY;
        return new PlayerInputState(input.isForward(), input.isBackward(), input.isLeft(), input.isRight(),
                input.isJump(), input.isSneak(), input.isSprint());
    }

    public static int jumpForwardFlags(Player player) {
        if (player == null || !supportsCurrentInput()) return 0;
        var input = player.getCurrentInput();
        if (input == null) return 0;
        return (input.isJump() ? FLAG_JUMP : 0) | (input.isForward() ? FLAG_FORWARD : 0);
    }

    public static AutoCloseable onSneakPress(Plugin plugin, Consumer<Player> callback) {
        if (supportsCurrentInput()) return listenToInput(plugin, callback);
        Listener legacy = new Listener() { };
        Bukkit.getPluginManager().registerEvent(PlayerToggleSneakEvent.class, legacy, EventPriority.MONITOR, (listener, event) -> {
            if (event instanceof PlayerToggleSneakEvent sneak && sneak.isSneaking()) {
                callback.accept(sneak.getPlayer());
            }
        }, plugin);
        return () -> HandlerList.unregisterAll(legacy);
    }

    private static AutoCloseable listenToInput(Plugin plugin, Consumer<Player> callback) {
        Listener listener = new Listener() { };
        Bukkit.getPluginManager().registerEvent(PlayerInputEvent.class, listener, EventPriority.MONITOR, (owner, event) -> {
            if (!(event instanceof PlayerInputEvent input) || !input.getInput().isSneak()) return;
            var previous = input.getPlayer().getCurrentInput();
            if (previous == null || !previous.isSneak()) callback.accept(input.getPlayer());
        }, plugin);
        return () -> HandlerList.unregisterAll(listener);
    }
}
