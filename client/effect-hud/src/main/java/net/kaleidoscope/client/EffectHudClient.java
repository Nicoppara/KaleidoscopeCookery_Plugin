package net.kaleidoscope.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.kaleidoscope.lib.api.client.EffectHudPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;

public final class EffectHudClient implements ClientModInitializer {
    private record Update(Type<Update> type, EffectHudPacket packet) implements CustomPacketPayload {
        static void register(String channel) {
            register(channel, channel);
        }

        static void register(String channel, String format) {
            Type<Update> type = new Type<>(Identifier.parse(channel));
            StreamCodec<RegistryFriendlyByteBuf, Update> codec = StreamCodec.of(
                (buffer, update) -> {
                    try { buffer.writeBytes(update.packet.encode()); }
                    catch (IOException failure) { throw new IllegalArgumentException(failure); }
                },
                buffer -> {
                    int size = buffer.readableBytes();
                    if (size > EffectHudPacket.MAX_BYTES) throw new IllegalArgumentException("Oversized Kaleidoscope HUD payload");
                    byte[] bytes = new byte[size];
                    buffer.readBytes(bytes);
                    try { return new Update(type, EffectHudPacket.decode(bytes, format)); }
                    catch (IOException failure) { throw new IllegalArgumentException(failure); }
                });
            PayloadTypeRegistry.clientboundPlay().register(type, codec);
            ClientPlayNetworking.registerGlobalReceiver(type, (update, context) -> receive(update.packet()));
        }
    }

    private static final EffectTimeline TIMELINE = new EffectTimeline();
    private static final Map<String, Holder<MobEffect>> HOLDERS = new HashMap<>();
    private static List<MobEffectInstance> effects = List.of();
    private static boolean dirty;

    @Override public void onInitializeClient() {
        FastBlockRenderClient.register();
        BinderScreen.register();
        KitchenPreviewHud.register();
        FriendsDrinkClient.register();
        Visuals.register();
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.parse("kaleidoscope:hud"),
                (ResourceManagerReloadListener) resources -> {
                    for (var holder : HOLDERS.values()) {
                        if (holder.value() instanceof DisplayEffect display) display.invalidateSprite();
                    }
                    KitchenPreviewHud.invalidateResources();
                });
        // Advertise local prediction separately so older HUD clients still get server assistance.
        Update.register("kaleidoscope:dream_motion_v1", EffectHudPacket.CAMERA_CHANNEL);
        Update.register(EffectHudPacket.CAMERA_CHANNEL);
        Update.register(EffectHudPacket.TIMED_CHANNEL);
        Update.register(EffectHudPacket.CHANNEL);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null && !client.isPaused() && client.level.tickRateManager().runsNormally()) {
                FriendsDrinkClient.tick(client, TIMELINE.friendsDrink());
                tickEffects();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            FriendsDrinkClient.clear(client);
            TIMELINE.clear();
            HOLDERS.clear();
            effects = List.of();
            dirty = false;
        });
    }

    private static void receive(EffectHudPacket packet) {
        TIMELINE.update(packet);
        dirty = true;
    }

    private static void tickEffects() {
        dirty |= TIMELINE.advance();
        if (!dirty) {
            for (var effect : effects) effect.tickClient();
        }
    }

    public static Collection<MobEffectInstance> withServerEffects(Collection<MobEffectInstance> vanilla) {
        if (dirty) {
            rebuildEffects();
            dirty = false;
        }
        if (effects.isEmpty()) return vanilla;
        if (vanilla.isEmpty()) return effects;
        var combined = new ArrayList<MobEffectInstance>(vanilla.size() + effects.size());
        combined.addAll(vanilla);
        combined.addAll(effects);
        return combined;
    }

    public static boolean lavaVision(Object actor) {
        return actor instanceof net.minecraft.client.player.LocalPlayer player
                && player == Minecraft.getInstance().player && TIMELINE.lavaSwimming();
    }

    public static boolean lavaSwimming(Object actor) {
        return actor instanceof net.minecraft.client.player.LocalPlayer player && player.isInLava()
                && lavaVision(player) && !player.isPassenger() && !player.isSpectator() && !player.getAbilities().flying;
    }

    public static boolean airSwimming(Object actor) {
        if (!(actor instanceof net.minecraft.client.player.LocalPlayer player)
                || player != Minecraft.getInstance().player || !TIMELINE.dreaming()) return false;
        return !player.getAbilities().flying && !player.isFallFlying() && !player.isPassenger()
                && !player.isInWater() && !player.isInLava() && !player.isSpectator();
    }

    public static float tipsyStrength() {
        return TIMELINE.tipsyStrength();
    }

    private static void rebuildEffects() {
        var active = TIMELINE.active();
        HOLDERS.keySet().retainAll(active.keySet());
        effects = active.entrySet().stream().map(entry -> new MobEffectInstance(
                HOLDERS.computeIfAbsent(entry.getKey(), id -> Holder.direct(new DisplayEffect(Identifier.parse(id)))),
                entry.getValue().remaining(), entry.getValue().amplifier)).toList();
    }

    public static Identifier displaySprite(Holder<MobEffect> effect) {
        return effect.value() instanceof DisplayEffect display
                ? display.sprite(Minecraft.getInstance().getResourceManager()) : null;
    }

    static final class DisplayEffect extends MobEffect {
        private static final Identifier FALLBACK = Identifier.withDefaultNamespace("mob_effect/luck");
        private final Identifier texture, icon;
        private final String descriptionId, fallbackName;
        private Identifier resolved;

        DisplayEffect(Identifier id) {
            super(MobEffectCategory.NEUTRAL, 0);
            texture = id.withPath("textures/mob_effect/" + id.getPath() + ".png");
            icon = id.withPrefix("mob_effect/");
            descriptionId = "effect." + id.getNamespace() + "." + id.getPath();
            fallbackName = id.getPath().replace('_', ' ');
        }

        Identifier sprite(ResourceProvider resources) {
            if (resolved == null) resolved = resources.getResource(texture).isPresent() ? icon : FALLBACK;
            return resolved;
        }

        void invalidateSprite() {
            resolved = null;
        }

        @Override public String getDescriptionId() {
            return descriptionId;
        }

        @Override public Component getDisplayName() {
            return Component.translatableWithFallback(descriptionId, fallbackName);
        }
    }
}
