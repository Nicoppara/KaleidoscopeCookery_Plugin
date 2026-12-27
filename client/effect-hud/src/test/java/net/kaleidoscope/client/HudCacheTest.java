package net.kaleidoscope.client;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.kaleidoscope.lib.api.client.PreviewPacket;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudCacheTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createLookup())
                .forEach(components -> components.apply());
    }

    @Test void iconsLookUpPresentAndMissingTexturesOncePerResourceReload() {
        var effect = new EffectHudClient.DisplayEffect(Identifier.parse("test:sweet_tea"));
        var lookups = new AtomicInteger();
        ResourceProvider resources = id -> {
            assertEquals(Identifier.parse("test:textures/mob_effect/sweet_tea.png"), id);
            return lookups.incrementAndGet() == 2
                    ? Optional.of(new Resource(null, InputStream::nullInputStream)) : Optional.empty();
        };
        var fallback = Identifier.parse("minecraft:mob_effect/luck");
        var icon = Identifier.parse("test:mob_effect/sweet_tea");
        assertEquals("effect.test.sweet_tea", effect.getDescriptionId());
        assertEquals("sweet tea", effect.getDisplayName().getString());
        for (int i = 0; i < 600; i++) assertEquals(fallback, effect.sprite(resources));
        assertEquals(1, lookups.get());
        effect.invalidateSprite();
        for (int i = 0; i < 600; i++) assertEquals(icon, effect.sprite(resources));
        assertEquals(2, lookups.get());
        effect.invalidateSprite();
        assertEquals(fallback, effect.sprite(resources));
        assertEquals(3, lookups.get());
    }

    private static final class CountingFont extends Font {
        int calls;
        CountingFont() { super(null); }
        @Override public int width(String text) {
            calls++;
            return text.length() * 9;
        }
        @Override public String plainSubstrByWidth(String text, int width) {
            calls++;
            return text.substring(0, Math.min(width / 9, text.length()));
        }
    }

    private static byte[] preview(long token, int count, int progress) throws Exception {
        var row = new PreviewPacket.Row("minecraft:paper", "cook:tea", "很长的蒸笼物品名称用于测试", count, progress);
        return new PreviewPacket(token, "蒸笼", List.of(row)).encode();
    }

    @Test void duplicateRepliesAndProgressReuseIconsAndMeasurements() throws Exception {
        var view = new KitchenPreviewHud.Preview();
        var font = new CountingFont();
        assertTrue(view.accept(preview(7, 256, 10), 7));
        var slots = view.slots();
        var first = view.layout(font, 600);
        assertEquals(145, first.width());
        assertEquals("×256", slots.getFirst().amount());
        assertEquals("256", slots.getFirst().decoration());
        assertEquals(Identifier.parse("cook:tea"), slots.getFirst().icon().get(DataComponents.ITEM_MODEL));
        int initialCalls = font.calls;
        assertTrue(initialCalls > 0);
        for (int i = 0; i < 600; i++) {
            if (i % 20 == 0) assertTrue(view.accept(preview(7, 256, i < 300 ? 10 : 100), 7));
            assertSame(first, view.layout(font, 610));
            assertSame(slots, view.slots());
            assertEquals(i < 300 ? 10 : 100, view.progress(0));
        }
        assertEquals(initialCalls, font.calls);
        var smaller = view.layout(font, 210);
        assertEquals(86, smaller.width());
        assertTrue(smaller.lines()[0].name().length() < first.lines()[0].name().length());
        assertNotSame(smaller, view.layout(new CountingFont(), 210));
        assertFalse(view.accept(preview(6, 1, 0), 7));
        assertSame(slots, view.slots());
        assertEquals(100, view.progress(0));
        view.invalidateResources();
        assertNotSame(slots, view.slots());
        assertEquals(100, view.progress(0));
        assertTrue(view.accept(preview(7, 1, 50), 7));
        assertNull(view.slots().getFirst().decoration());
        assertEquals("", view.slots().getFirst().amount());
        view.clear();
        assertEquals("", view.title());
        assertFalse(view.accept(preview(7, 1, 50), 8));
        assertTrue(view.accept(new PreviewPacket(8, "厨架", List.of()).encode(), 8));
        assertTrue(view.slots().isEmpty());
    }
}
