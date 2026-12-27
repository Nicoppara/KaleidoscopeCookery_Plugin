package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.util.ArrayList;
import java.util.UUID;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TipsyCameraTest {
    @Test void lateRotationEchoesDoNotAccumulateAndRemovingRestoresTheView() {
        var bridge = mock(GameplayNativeBridge.class);
        var player = mock(Player.class);
        var camera = new TipsyCamera();
        var sent = new ArrayList<Float>();
        var deltas = new ArrayList<Float>();
        var pitches = new ArrayList<Float>();
        var pitchDeltas = new ArrayList<Float>();
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getYaw()).thenAnswer(call -> sent.size() < 3 ? 60f : sent.get(sent.size() - 3));
        when(player.getPitch()).thenAnswer(call -> pitches.size() < 3 ? 10f : pitches.get(pitches.size() - 3));
        doAnswer(call -> {
            sent.add(call.getArgument(1));
            pitches.add(call.getArgument(2));
            deltas.add(call.getArgument(3));
            pitchDeltas.add(call.getArgument(4));
            return null;
        }).when(bridge).sendViewRotation(eq(player), anyFloat(), anyFloat(), anyFloat(), anyFloat());
        try (var gameplay = mockStatic(NativeGameplay.class)) {
            gameplay.when(NativeGameplay::bridge).thenReturn(bridge);
            for (int tick = 1; tick <= 200; tick++) {
                when(bridge.entityTicks(player)).thenReturn(tick);
                camera.tick(player, 300 - tick, 1f);
            }
            assertTrue(sent.size() > 20 && sent.size() <= 100);
            assertTrue(sent.stream().anyMatch(angle -> angle < 59.8f));
            assertTrue(sent.stream().anyMatch(angle -> angle > 60.2f));
            assertTrue(pitches.stream().anyMatch(angle -> angle < 9.9f));
            assertTrue(pitches.stream().anyMatch(angle -> angle > 10.1f));
            camera.reset(player);
            double relative = 0;
            double vertical = 0;
            for (int i = 0; i < sent.size(); i++) {
                relative += deltas.get(i);
                vertical += pitchDeltas.get(i);
                assertEquals(60 + relative, sent.get(i), 0.00001);
                assertEquals(10 + vertical, pitches.get(i), 0.00001);
            }
            assertEquals(0, relative, 0.00001);
            assertEquals(60f, sent.getLast());
            assertEquals(10f, pitches.getLast());
            assertEquals(0, vertical, 0.00001);
            camera.tick(player, 50, 1f);
            camera.tick(player, 49, 1f);
            int count = sent.size();
            camera.forget(player);
            camera.reset(player);
            assertEquals(count, sent.size(), "Do not send a stale correction after teleport");
        }
    }

    @Test void zeroStrengthReversesTheOffsetOnceAndStopsSending() {
        var bridge = mock(GameplayNativeBridge.class);
        var player = mock(Player.class);
        var camera = new TipsyCamera();
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        try (var gameplay = mockStatic(NativeGameplay.class)) {
            gameplay.when(NativeGameplay::bridge).thenReturn(bridge);
            camera.tick(player, 100, 2f);
            camera.tick(player, 99, 2f);
            verify(bridge).sendViewRotation(player, .15f, .16f, .15f, .16f);
            camera.tick(player, 98, 0f);
            camera.tick(player, 97, 0f);
            verify(bridge).sendViewRotation(player, 0f, 0f, -.15f, -.16f);
            verify(bridge, times(2)).sendViewRotation(eq(player), anyFloat(), anyFloat(), anyFloat(), anyFloat());
        }
    }

    @Test void verticalLimitsOnlyUndoAppliedRotation() {
        var bridge = mock(GameplayNativeBridge.class);
        var player = mock(Player.class);
        var camera = new TipsyCamera();
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        try (var gameplay = mockStatic(NativeGameplay.class)) {
            gameplay.when(NativeGameplay::bridge).thenReturn(bridge);
            for (int direction : new int[] {-1, 1}) {
                float initial = 89.95f * direction;
                when(player.getPitch()).thenReturn(initial);
                when(bridge.entityTicks(player)).thenReturn(direction > 0 ? 0 : 72);
                camera.tick(player, 100, 5f);
                camera.tick(player, 99, 5f);
                float end = 90f * direction;
                verify(bridge).sendViewRotation(eq(player), anyFloat(), eq(end), anyFloat(), eq(end - initial));
                when(player.getPitch()).thenReturn(end);
                camera.reset(player);
                verify(bridge).sendViewRotation(eq(player), anyFloat(), eq(initial), anyFloat(), eq(initial - end));
            }
        }
    }
}
