package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import java.util.*;
import net.kaleidoscope.lib.api.client.*;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.mockito.ArgumentCaptor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EffectHudTest {
    @Test void allModulesShareOneBarAndCanRemoveTheirEffectsIndependently() {
        var owner = mock(Plugin.class);
        when(owner.getConfig()).thenReturn(new YamlConfiguration());
        when(owner.isEnabled()).thenReturn(true);
        var tavern = mock(AddonPlugin.class);
        var grill = mock(AddonPlugin.class);
        when(tavern.owner()).thenReturn(owner);
        when(grill.owner()).thenReturn(owner);
        when(tavern.namespace()).thenReturn("kaleidoscope_tavern");
        when(grill.namespace()).thenReturn("kaleidoscope_grilling");
        var player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getListeningPluginChannels()).thenReturn(Set.of());
        var drinks = mock(LivingEffects.class);
        var food = mock(LivingEffects.class);
        var shared = mock(LivingEffects.class);
        when(drinks.durations(player)).thenReturn(Map.of("kaleidoscope_tavern:xp_drain", 53940,
                "kaleidoscope_tavern:long_reach", 3500, "kaleidoscope_tavern:ardent_heat", 1780));
        when(food.durations(player)).thenReturn(Map.of());
        when(shared.durations(player)).thenReturn(Map.of("kaleidoscopecookery:vigor", 200));
        try (var bukkit = mockStatic(Bukkit.class);
             var bar1 = new EffectHud(tavern, EffectTooltipText::name);
             var bar2 = new EffectHud(grill, EffectTooltipText::name)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            bar1.update(player, drinks, null);
            bar2.update(player, food, shared);
            var capture = ArgumentCaptor.forClass(BossBar.class);
            verify(player, times(1)).showBossBar(capture.capture());
            var bar = capture.getValue();
            var json = GsonComponentSerializer.gson().serialize(bar.name());
            assertTrue(json.contains("0:10") && json.contains("44:57") && json.contains("2:55") && json.contains("1:29"), json);
            assertEquals("kaleidoscopecookery:status/kaleidoscopecookery/vigor",
                    EffectHud.imageKey("kaleidoscopecookery:vigor").asString());
            when(food.durations(player)).thenReturn(Map.of("kaleidoscopecookery:vigor", 100));
            bar2.update(player, food, null);
            assertTrue(GsonComponentSerializer.gson().serialize(bar.name()).contains("0:05"));
            bar2.update(player, null, shared);
            verify(player, times(1)).showBossBar(any(BossBar.class));
            bar1.close();
            verify(player, never()).hideBossBar(any(BossBar.class));
            json = GsonComponentSerializer.gson().serialize(bar.name());
            assertTrue(json.contains("0:10") && !json.contains("44:57"));
            bar2.remove(player);
            verify(player).hideBossBar(same(bar));
        }
    }

    @Test void changingToClientEffectsRetiresOneSharedBarAndLeavesNoGhosts() {
        var owner = mock(Plugin.class);
        when(owner.getConfig()).thenReturn(new YamlConfiguration());
        when(owner.isEnabled()).thenReturn(true);
        var first = mock(AddonPlugin.class);
        var second = mock(AddonPlugin.class);
        when(first.owner()).thenReturn(owner);
        when(second.owner()).thenReturn(owner);
        when(first.namespace()).thenReturn("kaleidoscope_tavern");
        when(second.namespace()).thenReturn("kaleidoscope_grilling");
        var player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var effects = mock(LivingEffects.class);
        when(effects.durations(player)).thenReturn(Map.of("kaleidoscopecookery:vigor", 200));
        try (var bukkit = mockStatic(Bukkit.class); var transport = mockStatic(ClientPayloads.class);
             var firstHud = new EffectHud(first, EffectTooltipText::name);
             var secondHud = new EffectHud(second, EffectTooltipText::name)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            when(player.getListeningPluginChannels()).thenReturn(Set.of());
            firstHud.update(player, effects, null);
            secondHud.update(player, effects, null);
            var capture = ArgumentCaptor.forClass(BossBar.class);
            verify(player).showBossBar(capture.capture());
            String json = GsonComponentSerializer.gson().serialize(capture.getValue().name());
            assertEquals(1, json.split("0:10", -1).length - 1);
            when(player.getListeningPluginChannels()).thenReturn(Set.of(EffectHudPacket.CAMERA_CHANNEL));
            firstHud.update(player, effects, null);
            secondHud.update(player, effects, null);
            verify(player).hideBossBar(same(capture.getValue()));
            assertTrue(firstHud.clientCamera(player) && secondHud.clientCamera(player));
        }
    }

    @Test void onlyTimedClientsSkipIntermediateHeartbeatsAndRenderTheirOwnCamera() throws Exception {
        var addon = mock(AddonPlugin.class);
        var owner = mock(Plugin.class);
        when(owner.isEnabled()).thenReturn(true);
        var config = new YamlConfiguration();
        when(owner.getConfig()).thenReturn(config);
        when(addon.owner()).thenReturn(owner);
        when(addon.namespace()).thenReturn("kaleidoscope_tavern");
        var player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var effects = mock(LivingEffects.class);
        when(effects.durations(player)).thenReturn(Map.of(TipsyMotion.EFFECT, 500));
        var channels = new HashSet<>(Set.of(EffectHudPacket.CHANNEL));
        when(player.getListeningPluginChannels()).thenReturn(channels);
        var packets = new ArrayList<ClientPayload>();
        try (var bukkit = mockStatic(Bukkit.class);
             var transport = mockStatic(ClientPayloads.class);
             var hud = new EffectHud(addon)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            transport.when(() -> ClientPayloads.send(eq(addon), eq(player), any())).thenAnswer(call -> {
                packets.add(call.getArgument(2));
                return null;
            });
            hud.update(player, effects, null);
            hud.heartbeat(player, effects, null);
            assertEquals(2, packets.size());
            assertEquals(EffectHudPacket.CHANNEL, packets.getFirst().channel());
            assertNull(EffectHudPacket.decode(packets.getFirst().bytes()).serverTick());
            assertFalse(hud.clientCamera(player));

            channels.add(EffectHudPacket.TIMED_CHANNEL);
            hud.update(player, effects, null);
            assertTrue(hud.clientCamera(player));
            for (int tick = 20; tick <= 100; tick += 20) {
                when(player.getTicksLived()).thenReturn(tick);
                hud.heartbeat(player, effects, null);
            }
            assertEquals(4, packets.size());
            assertEquals(EffectHudPacket.TIMED_CHANNEL, packets.getLast().channel());
            assertEquals(100, EffectHudPacket.decode(packets.getLast().bytes(), true).serverTick());

            when(effects.durations(player)).thenReturn(Map.of(TipsyMotion.EFFECT, 1200));
            hud.update(player, effects, null);
            assertEquals(1200, EffectHudPacket.decode(packets.getLast().bytes(), true).effects().getFirst().ticks());
            when(effects.durations(player)).thenReturn(Map.of());
            hud.update(player, effects, null);
            assertEquals(6, packets.size());
            assertTrue(EffectHudPacket.decode(packets.getLast().bytes(), true).effects().isEmpty());
            assertFalse(hud.clientCamera(player));
        }
    }

    @Test void disablingTheHostClearsCameraStateWithoutSendingPluginMessages() throws Exception {
        var addon = mock(AddonPlugin.class);
        var owner = mock(Plugin.class);
        when(owner.getConfig()).thenReturn(new YamlConfiguration());
        when(owner.isEnabled()).thenReturn(true);
        when(addon.owner()).thenReturn(owner);
        when(addon.namespace()).thenReturn("kaleidoscope_tavern");
        when(addon.tipsyStrength()).thenReturn(2.5f);
        var player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getListeningPluginChannels()).thenReturn(Set.of(EffectHudPacket.CHANNEL,
                EffectHudPacket.TIMED_CHANNEL, EffectHudPacket.CAMERA_CHANNEL));
        var effects = mock(LivingEffects.class);
        when(effects.durations(player)).thenReturn(Map.of(TipsyMotion.EFFECT, 300));
        var sent = new ArrayList<ClientPayload>();
        try (var bukkit = mockStatic(Bukkit.class); var transport = mockStatic(ClientPayloads.class)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            transport.when(() -> ClientPayloads.send(eq(addon), eq(player), any())).thenAnswer(call -> {
                sent.add(call.getArgument(2));
                return null;
            });
            var hud = new EffectHud(addon);
            hud.update(player, effects, null);
            assertTrue(hud.clientCamera(player));
            assertEquals(EffectHudPacket.CAMERA_CHANNEL, sent.getFirst().channel());
            assertEquals(2.5f, EffectHudPacket.decode(sent.getFirst().bytes(), sent.getFirst().channel()).tipsyStrength());
            when(owner.isEnabled()).thenReturn(false);
            hud.close();
            assertFalse(hud.clientCamera(player));
            assertEquals(1, sent.size());
        }
        ClientPayloads.send(addon, player, new ClientPayload(EffectHudPacket.CHANNEL, new byte[0]));
        verify(owner, never()).getServer();
    }
}
