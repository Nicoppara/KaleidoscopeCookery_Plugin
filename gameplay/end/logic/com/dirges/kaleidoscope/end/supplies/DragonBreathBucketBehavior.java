package com.dirges.kaleidoscope.end.supplies;

import java.util.function.BooleanSupplier;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.libraries.nbt.FloatTag;
import net.momirealms.craftengine.libraries.nbt.NumericTag;
import net.momirealms.craftengine.libraries.nbt.Tag;
import net.momirealms.craftengine.proxy.minecraft.world.InteractionHandProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

/** Event-only bucket transactions; the native cloud owns effects, growth and expiry. */
public final class DragonBreathBucketBehavior extends ItemBehavior implements Listener, AutoCloseable {
    public static final String ID = "kaleidoscope_end:dragon_breath_bucket";
    private static final NamespacedKey MARK = new NamespacedKey("kaleidoscope_end", "bucket_dragon_breath");

    private final ThreadLocal<Boolean> active = new ThreadLocal<>();
    private final BreathPourGuard pourFence = new BreathPourGuard();

    private final BooleanSupplier placementDisabled;

    public DragonBreathBucketBehavior(BooleanSupplier placementDisabled) {
        this.placementDisabled = placementDisabled;
    }

    private record Use(Player actor, EquipmentSlot slot, ItemStack held, Location before) {
        boolean ready() {
            return Bukkit.isOwnedByCurrentRegion(this.actor)
                    && this.actor.isValid()
                    && !this.actor.isDead()
                    && this.actor.getGameMode() != GameMode.SPECTATOR
                    && this.actor.getWorld() == this.before.getWorld()
                    && this.actor.getLocation().distanceSquared(this.before) == 0
                    && this.held.equals(this.actor.getInventory().getItem(this.slot));
        }
    }

    private static int selectedSlot(Player actor, EquipmentSlot slot) {
        return slot == EquipmentSlot.HAND ? actor.getInventory().getHeldItemSlot() : -1;
    }

    private static boolean known(Location at) {
        return at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                && Bukkit.isOwnedByCurrentRegion(at);
    }

    private static boolean allowed(Use use, Location at) {
        return known(at)
                && BukkitCraftEngine.instance().antiGriefProvider().test(use.actor, Flag.INTERACT, at)
                && use.ready();
    }

    private static boolean owned(World world, BoundingBox box) {
        for (int x = ((int) Math.floor(box.getMinX())) >> 4; x <= ((int) Math.floor(box.getMaxX())) >> 4; x++) {
            for (int z = ((int) Math.floor(box.getMinZ())) >> 4; z <= ((int) Math.floor(box.getMaxZ())) >> 4; z++) {
                if (!world.isChunkLoaded(x, z) || !Bukkit.isOwnedByCurrentRegion(world, x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void exchange(Use use, ItemStack result) {
        ItemStack remaining = use.held.clone();
        remaining.setAmount(remaining.getAmount() - 1);
        use.actor.getInventory().setItem(use.slot, remaining.isEmpty() ? result : remaining);
        if (!remaining.isEmpty()) {
            for (ItemStack extra : use.actor.getInventory().addItem(result).values()) {
                use.actor.getWorld().dropItem(use.actor.getLocation(), extra);
            }
        }
    }

    public Boolean collect(Object rawPlayer, Object hand) {
        if (this.active.get() != null) {
            return Boolean.FALSE;
        }
        if (!(EntityProxy.INSTANCE.getBukkitEntity(rawPlayer) instanceof Player actor) || !Bukkit.isOwnedByCurrentRegion(actor)) {
            return null;
        }
        EquipmentSlot slot = hand == InteractionHandProxy.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        ItemStack held = actor.getInventory().getItem(slot).clone();
        if (held.getType() != Material.BUCKET || !Items.id(held).equals("minecraft:bucket")) {
            return null;
        }
        Use use = new Use(actor, slot, held, actor.getLocation());
        if (!use.ready()) {
            return null;
        }
        // One stock-client click can send UseItemOn then UseItem; the latter sees the newly returned bucket.
        if (this.pourFence.suppress(actor.getUniqueId(), actor.getWorld().getUID(), slot, selectedSlot(actor, slot), actor.getTicksLived())) {
            return Boolean.FALSE;
        }
        BoundingBox box = actor.getBoundingBox().expand(2);
        World world = actor.getWorld();
        if (!owned(world, box)) {
            return null;
        }
        this.active.set(true);
        try {
            for (Entity entity : world.getNearbyEntities(box, e -> e instanceof AreaEffectCloud)) {
                AreaEffectCloud cloud = (AreaEffectCloud) entity;
                if (!Bukkit.isOwnedByCurrentRegion(cloud) || !cloud.isValid() || cloud.isDead()) {
                    continue;
                }
                boolean dragonBreath = cloud.getSource() instanceof EnderDragon
                        || cloud.getPersistentDataContainer().getOrDefault(MARK, PersistentDataType.BYTE, (byte) 0) == (byte) 1;
                if (!dragonBreath) {
                    continue;
                }
                Location at = cloud.getLocation();
                if (!allowed(use, at)) {
                    return Boolean.FALSE;
                }
                float radius = cloud.getRadius();
                if (!Float.isFinite(radius) || radius < 0 || radius > 32) {
                    return Boolean.FALSE;
                }
                Item definition = Item.byId(Key.of(ID));
                if (definition == null || definition.isEmpty()) {
                    return Boolean.FALSE;
                }
                Item result = definition.copyWithCount(1);
                result.setSparrowTag(new FloatTag(radius), "radius");
                PlayerBucketEntityEvent event = new PlayerBucketEntityEvent(actor, cloud, held.clone(), ItemStackUtils.getBukkitStack(result), slot);
                if (!event.callEvent() || !cloud.isValid() || cloud.getRadius() != radius || !at.equals(cloud.getLocation()) || !allowed(use, at)) {
                    return Boolean.FALSE;
                }
                ItemStack output = event.getEntityBucket();
                if (output.isEmpty() || output.getAmount() != 1 || !Items.id(output).equals(ID)) {
                    return Boolean.FALSE;
                }
                exchange(use, output.clone());
                cloud.remove();
                world.playSound(use.before, Sound.ITEM_BUCKET_FILL, SoundCategory.NEUTRAL, 1, 1);
                world.sendGameEvent(actor, GameEvent.FLUID_PICKUP, use.before.toVector());
                return Boolean.TRUE;
            }
            return null;
        } finally {
            this.active.remove();
        }
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context) {
        if (placementDisabled.getAsBoolean()) return InteractionResult.FAIL;
        if (this.active.get() != null
                || context.getPlayer() == null
                || !(context.getPlayer().platformPlayer() instanceof Player actor)
                || !Bukkit.isOwnedByCurrentRegion(actor)) {
            return InteractionResult.FAIL;
        }
        if (context.getLevel().platformWorld() != actor.getWorld()) {
            return InteractionResult.FAIL;
        }
        EquipmentSlot slot = context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        ItemStack held = actor.getInventory().getItem(slot).clone();
        if (!Items.id(held).equals(ID)) {
            return InteractionResult.PASS;
        }
        Use use = new Use(actor, slot, held, actor.getLocation());
        Vec3d hit = context.getClickedLocation();
        Location at = new Location(actor.getWorld(), hit.x(), hit.y(), hit.z());
        if (!allowed(use, at) || !BukkitCraftEngine.instance().antiGriefProvider().test(actor, Flag.PLACE, at) || !use.ready()) {
            return InteractionResult.FAIL;
        }
        Tag stored = ItemStackUtils.wrap(held).getSparrowTag("radius");
        float radius = stored == null ? 3 : (stored instanceof NumericTag number ? number.getAsFloat() : Float.NaN);
        if (!Float.isFinite(radius) || radius < 0 || radius > 32) {
            return InteractionResult.FAIL;
        }
        this.active.set(true);
        try {
            AreaEffectCloud cloud = actor.getWorld().spawn(at, AreaEffectCloud.class, entity -> {
                if (Particle.DRAGON_BREATH.getDataType() == Float.class) {
                    entity.setParticle(Particle.DRAGON_BREATH, 1f);
                } else {
                    entity.setParticle(Particle.DRAGON_BREATH);
                }
                entity.setRadius(radius);
                entity.setDuration(600);
                entity.setRadiusPerTick((7 - radius) / 600);
                entity.addCustomEffect(new PotionEffect(PotionEffectType.INSTANT_DAMAGE, 1, 1), true);
                entity.getPersistentDataContainer().set(MARK, PersistentDataType.BYTE, (byte) 1);
            });
            if (!cloud.isValid() || !allowed(use, at)) {
                if (cloud.isValid()) {
                    cloud.remove();
                }
                return InteractionResult.FAIL;
            }
            exchange(use, ItemStack.of(Material.BUCKET));
            this.pourFence.settled(actor.getUniqueId(), actor.getWorld().getUID(), slot, selectedSlot(actor, slot), actor.getTicksLived());
            actor.getWorld().playSound(use.before, Sound.ITEM_BUCKET_EMPTY, SoundCategory.NEUTRAL, 1, 1);
            return InteractionResult.SUCCESS_AND_CANCEL;
        } finally {
            this.active.remove();
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        this.pourFence.departed(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void unload(WorldUnloadEvent event) {
        this.pourFence.unloaded(event.getWorld().getUID());
    }

    @Override
    public void close() {
        this.pourFence.clear();
        this.active.remove();
    }
}
