package net.kaleidoscope.client;

import java.io.IOException;
import java.util.List;
import net.kaleidoscope.lib.api.client.EffectHudPacket;
import net.kaleidoscope.lib.api.client.EffectHudPacket.Effect;
import net.kaleidoscope.lib.api.client.TipsyMotion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EffectTimelineTest {
    private final EffectTimeline clock = new EffectTimeline();

    private static EffectHudPacket packet(Integer tick, int ticks, int amplifier) {
        return new EffectHudPacket("tavern", List.of(new Effect(TipsyMotion.EFFECT, ticks, amplifier)), tick);
    }

    @Test void lavaPredictionRequiresALiveChineseFoodTimerAndClearsOnDisconnect() {
        var list = List.of(new Effect("kaleidoscope_chinesefood:lava_swim", 2, 0));
        clock.update(new EffectHudPacket("kaleidoscope_end", list, 1));
        assertFalse(clock.lavaSwimming());
        clock.update(new EffectHudPacket("kaleidoscope_chinesefood", list, 1));
        assertTrue(clock.lavaSwimming());
        assertFalse(clock.dreaming());
        advance(2);
        assertFalse(clock.lavaSwimming());
        clock.update(new EffectHudPacket("kaleidoscope_chinesefood", list, 4));
        assertTrue(clock.lavaSwimming());
        clock.clear();
        assertFalse(clock.lavaSwimming());
    }

    @Test void dreamPredictionFollowsOnlyLiveEffects() {
        var active = new EffectHudPacket("kaleidoscope_end", List.of(new Effect("kaleidoscope_end:dream", 400, 0)), 10);
        clock.update(packet(10, 400, 0));
        assertFalse(clock.dreaming());
        clock.update(active);
        assertTrue(clock.dreaming());
        clock.update(new EffectHudPacket("kaleidoscope_end", List.of(), 11));
        assertFalse(clock.dreaming());
        clock.update(active);
        advance(300);
        assertFalse(clock.dreaming());
        clock.update(active);
        clock.clear();
        assertFalse(clock.dreaming());
        clock.update(new EffectHudPacket("kaleidoscope_end", List.of(new Effect("kaleidoscope_end:dream", 1, 0)), 20));
        advance(1);
        assertFalse(clock.dreaming());
    }

    private int remaining() {
        return clock.active().get(TipsyMotion.EFFECT).remaining();
    }

    @Test void motionSurvivesOneOfTwoSourcesExpiringAndForgetsDisconnectedEffects() {
        var shortEffects = List.of(new Effect("kaleidoscope_end:dream", 2, 0),
                new Effect(TipsyMotion.EFFECT, 2, 0));
        var longEffects = List.of(new Effect("kaleidoscope_end:dream", 450, 0),
                new Effect(TipsyMotion.EFFECT, 450, 0));
        clock.update(new EffectHudPacket("a", shortEffects, 0, 0f));
        assertTrue(clock.dreaming());
        assertEquals(0f, clock.tipsyStrength());
        clock.update(new EffectHudPacket("b", longEffects, 0, 2f));
        advance(2);
        assertTrue(clock.dreaming());
        assertEquals(2f, clock.tipsyStrength());
        advance(298);
        assertFalse(clock.dreaming());
        assertEquals(0f, clock.tipsyStrength());
        clock.update(new EffectHudPacket("b", longEffects, 300, 3f));
        assertEquals(3f, clock.tipsyStrength());
        clock.clear();
        assertFalse(clock.dreaming());
        assertEquals(0f, clock.tipsyStrength());
    }

    private void advance(int count) {
        for (int i = 0; i < count; i++) clock.advance();
    }

    @Test void wireFormatsAreDistinctAndLegacyBytesStayCompatible() throws IOException {
        var legacy = packet(null, 1000, 1);
        var timed = packet(120, 1000, 1);
        assertEquals(legacy, EffectHudPacket.decode(legacy.encode()));
        assertEquals(timed, EffectHudPacket.decode(timed.encode(), true));
        assertArrayEquals(legacy.encode(), java.util.Arrays.copyOfRange(timed.encode(), 4, timed.encode().length));
        assertThrows(IOException.class, () -> EffectHudPacket.decode(timed.encode()));
        assertThrows(IOException.class, () -> EffectHudPacket.decode(new byte[3], true));
    }

    @Test void cameraStrengthCanChangeWithoutResettingTheTimerOrRemovingTheIcon() throws IOException {
        clock.update(packet(1, 250, 2));
        assertEquals(1f, clock.tipsyStrength());
        advance(5);
        for (float strength : new float[] {0.5f, 5f, 0f}) {
            var updated = new EffectHudPacket("tavern", packet(6, 245, 2).effects(), 6, strength);
            var received = EffectHudPacket.decode(updated.encode(), EffectHudPacket.CAMERA_CHANNEL);
            assertEquals(updated, received);
            clock.update(received);
            assertEquals(strength, clock.tipsyStrength());
            assertEquals(245, remaining());
            assertEquals(2, clock.active().get(TipsyMotion.EFFECT).amplifier);
        }
        for (float bad : new float[] {-1, 6, Float.NaN, Float.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> new EffectHudPacket("tavern", List.of(), 0, bad));
    }

    @Test void jitterDoesNotRewindOrJumpTheCountdown() {
        clock.update(packet(0, 1200, 0));
        int server = 0;
        for (int elapsed : new int[]{105, 93, 111, 96, 95, 120, 80}) {
            for (int i = 0; i < elapsed; i++) {
                int before = remaining();
                clock.advance();
                assertTrue(before >= remaining() && before - remaining() <= 2);
            }
            int before = remaining();
            server += 100;
            clock.update(packet(server, 1200 - server, 0));
            assertEquals(before, remaining());
        }
        advance(100);
        assertEquals(400, remaining());
    }

    @Test void realRefreshSpendAndLayerChangesApplyImmediately() {
        clock.update(packet(50, 100, 0));
        advance(15);
        clock.update(packet(65, 300, 0));
        assertEquals(300, remaining());
        clock.update(packet(65, 210, 0));
        assertEquals(210, remaining());
        clock.update(packet(65, 35, 2));
        assertEquals(2, clock.active().get(TipsyMotion.EFFECT).amplifier);
        assertEquals(35, remaining());
        clock.update(packet(100, 175, 0));
        assertEquals(175, remaining());
    }

    @Test void delayedFinalHeartbeatDoesNotResurrectAnExpiredIcon() {
        clock.update(packet(0, 103, 0));
        advance(103);
        assertEquals(0f, clock.tipsyStrength());
        clock.update(packet(100, 3, 0));
        assertTrue(clock.active().isEmpty());
        clock.update(packet(101, 12, 0));
        assertEquals(12, remaining());
    }

    @Test void resettingEntityAgeAndWrappingTicksAreHandled() {
        clock.update(packet(5000, 300, 0));
        clock.update(packet(1, 80, 0));
        assertEquals(80, remaining());
        clock.update(packet(Integer.MAX_VALUE - 5, 200, 0));
        advance(13);
        clock.update(packet(Integer.MIN_VALUE + 4, 190, 0));
        assertEquals(187, remaining());
    }

    @Test void clearExpireAndDisconnectAreIndependent() {
        clock.update(packet(0, 3000, 0));
        var other = new EffectHudPacket("grilling", List.of(new Effect("grilling:strong", 500, 0)), 4);
        clock.update(other);
        clock.update(new EffectHudPacket("tavern", List.of(), 5));
        assertEquals(0f, clock.tipsyStrength());
        assertTrue(clock.active().containsKey("grilling:strong"));
        advance(300);
        assertTrue(clock.active().isEmpty());
        clock.update(other);
        clock.clear();
        assertTrue(clock.active().isEmpty());
    }

    @Test void smallLegacyJitterIsSmoothedButARefreshIsVisible() {
        clock.update(packet(null, 100, 0));
        advance(22);
        clock.update(packet(null, 80, 0));
        assertEquals(78, remaining());
        advance(10);
        assertEquals(70, remaining());
        clock.update(packet(null, 200, 0));
        assertEquals(200, remaining());
    }

    @Test void cameraUsesTheOriginalThreeWavesAtFractionalTicks() {
        for (double t = 0; t < 1800; t += 0.25) {
            double wave = .6 * Math.sin(t / 19) + .3 * Math.cos(t / 13) + .1 * Math.sin(t / 9);
            assertEquals(wave, TipsyMotion.degrees(t), 1e-6);
            assertTrue(Math.abs(TipsyMotion.degrees(t)) <= 1);
        }
    }
}
