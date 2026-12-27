package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ServerPlatform;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurniturePersistentData;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The drink block stores the contents. A transient furniture supplies the hard hitbox. */
public final class DrinkFurniture {
    private static final Key ID = Key.of("kaleidoscope_tavern:drink_collision");
    private static final Set<DrinkFurniture> LIVE = ConcurrentHashMap.newKeySet();
    interface Vessel {
        org.bukkit.Location location();
        boolean furnitureReady();
        Item itemToPickup();
    }
    private static final Key SHAKER = Key.of("kaleidoscope_tavern:shaker_collision");
    private final Vessel vessel;
    private final KaleidoscopeTavernPlugin plugin;
    private BukkitFurniture furniture;
    private float displayYaw;
    private Key displayedShape;
    private static final Key WIDE = Key.of("kaleidoscope_tavern:drink_collision_wide");
    private static final Key BROAD = Key.of("kaleidoscope_tavern:drink_collision_broad");
    private static final Key GROUP = Key.of("kaleidoscope_tavern:drink_collision_group");

    private Key shape(int count) {
        if (!(vessel instanceof DrinkController drink)) return SHAKER;
        if (count > 1) return GROUP;
        return switch (drink.itemId().split(":", 2)[1]) {
            case "brandy", "carignan" -> BROAD;
            case "jack_daniel", "maotai", "absolut_vodka", "bombay_sapphire_gin",
                 "kwas_chlebowy", "bamboo_leaf_green_liquor", "ice_tea", "cool_tea",
                 "sour_plum", "sunset_glow", "rum", "miners_star" -> WIDE;
            default -> ID;
        };
    }
    private boolean displaysItem;
    private Player breakingPlayer;
    private boolean dropItems;
    private long nextAttempt;

    DrinkFurniture(Vessel vessel, KaleidoscopeTavernPlugin plugin) {
        this.vessel = vessel;
        this.plugin = plugin;
    }

    private boolean hasFurniture() {
        return furniture != null && furniture.isValid();
    }

    boolean needsRefresh() {
        return !hasFurniture() && vessel.location().getWorld().getGameTime() >= nextAttempt;
    }

    boolean refresh(Item model, float yaw, int count) {
        Key shape = shape(count);
        if (!vessel.furnitureReady()) return false;
        if (hasFurniture()) {
            if (!displaysItem) return false;
            if (displayYaw == yaw && shape.equals(displayedShape)) {
                Item previous = furniture.sourceItem();
                if (previous == null || !previous.isSimilar(model)) {
                    furniture.setSourceItem(model);
                    furniture.refreshElements();
                }
                return true;
            }
            unload();
        }
        var location = vessel.location();
        long now = location.getWorld().getGameTime();
        if (now < nextAttempt) return false;
        nextAttempt = now + 20;
        var definition = CraftEngineFurniture.byId(shape);
        if (definition == null && shape != ID) definition = CraftEngineFurniture.byId(ID);
        if (definition == null) return false;
        var variant = definition.getVariant("ground");
        if (variant == null) return false;
        boolean hasDisplay = !variant.elementConfigs().isEmpty();
        var data = FurniturePersistentData.ofVariant("ground");
        if (hasDisplay) {
            data.setItem(model);
            location.setYaw(yaw);
        }
        var placed = CraftEngineFurniture.place(location.add(.5, 0, .5), definition, data, false);
        if (placed == null) return false;
        try {
            placed.bukkitEntity().setPersistent(false);
            var proxy = placed.controller.get(Proxy.class, 0);
            if (proxy == null || !vessel.furnitureReady()) {
                placed.destroy();
                return false;
            }
            attach(placed, proxy);
            displayYaw = yaw;
            displayedShape = shape;
            displaysItem = hasDisplay;
            LIVE.add(this);
            return hasDisplay;
        } catch (RuntimeException | Error failure) {
            placed.destroy();
            throw failure;
        }
    }

    void attach(BukkitFurniture placed, Proxy proxy) {
        if (proxy.furniture() != placed) throw new IllegalArgumentException("Mismatched drink collider");
        proxy.owner = this;
        furniture = placed;
    }

    void unload() {
        LIVE.remove(this);
        var previous = furniture;
        furniture = null;
        displaysItem = false;
        nextAttempt = 0;
        if (previous == null) return;
        // The non-persistent collider is discarded with the world during Folia shutdown.
        if (ServerPlatform.folia() && Bukkit.isStopping()) return;
        var entity = previous.bukkitEntity();
        if (Bukkit.isOwnedByCurrentRegion(entity)) {
            if (previous.isValid()) previous.destroy();
        } else {
            OwnedEntityCleanup.discard(entity, plugin.getLogger());
        }
    }

    boolean blocksDirectBreak(Player player) {
        return furniture != null && furniture.isValid() && breakingPlayer != player
                && player.getGameMode() != GameMode.CREATIVE;
    }

    boolean allowsDrops() {
        return breakingPlayer == null || dropItems;
    }

    private boolean permits(Player player, ProtectionService.Action action) {
        return vessel.furnitureReady() && Bukkit.isOwnedByCurrentRegion(player)
                && player.getWorld() == vessel.location().getWorld() && player.getGameMode() != GameMode.SPECTATOR
                && ProtectionAccess.instance().test(player, action, vessel.location()) && vessel.furnitureReady();
    }

    public static ShakerController shakerAt(org.bukkit.entity.Entity collider) {
        if (collider == null || !Bukkit.isOwnedByCurrentRegion(collider)) return null;
        var placed = CraftEngineFurniture.getLoadedFurnitureByCollider(collider);
        if (placed == null || !placed.isValid()) return null;
        var proxy = placed.controller.get(Proxy.class, 0);
        var owner = proxy == null ? null : proxy.owner;
        return owner != null && owner.furniture == placed && owner.vessel instanceof ShakerController shaker
                && shaker.furnitureReady() ? shaker : null;
    }

    public static void closeAll() {
        for (var value : List.copyOf(LIVE)) value.unload();
    }

    public static final class Proxy extends FurnitureController {
        private DrinkFurniture owner;

        Proxy(Furniture furniture) {
            super(furniture);
        }

        @Override
        public void onUnload() {
            var current = owner;
            owner = null;
            if (current != null && current.furniture == furniture) {
                current.furniture = null;
                current.displaysItem = false;
                current.nextAttempt = 0;
                LIVE.remove(current);
            }
        }

        @Override
        public Item getItemToPickup(net.momirealms.craftengine.core.entity.player.Player player, FurnitureHitBox hitBox) {
            var current = owner;
            if (current == null || current.furniture != furniture || !current.plugin.isEnabled() || !furniture.isValid()) return null;
            return current.vessel.itemToPickup();
        }

        @Override
        public InteractionResult useOnFurniture(FurnitureHitBox box, InteractEntityContext context) {
            var current = owner;
            if (current == null || current.furniture != furniture || context.getPlayer() == null) return InteractionResult.FAIL;
            var player = (Player) context.getPlayer().platformPlayer();
            if (current.vessel instanceof ShakerController shaker) {
                if (context.getHand()!=net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND)
                    return InteractionResult.PASS;
                boolean empty = player.getInventory().getItemInMainHand().isEmpty();
                if (!empty && player.isSneaking()) return InteractionResult.PASS;
                if (!current.permits(player, empty ? ProtectionService.Action.PICKUP_BLOCK : ProtectionService.Action.INTERACT))
                    return InteractionResult.FAIL;
                return shaker.use(player);
            }
            var drink = (DrinkController) current.vessel;
            if (!current.permits(player, ProtectionService.Action.forHand(context.getPlayer().getItemInHand(context.getHand()).isEmpty()))) return InteractionResult.FAIL;
            var hand=context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND
                    ? org.bukkit.inventory.EquipmentSlot.HAND : org.bukkit.inventory.EquipmentSlot.OFF_HAND;
            if (com.dirges.kaleidoscope.tavern.mixology.ShakerData.shaker(player.getInventory().getItem(hand))) {
                var at=current.vessel.location();
                return com.dirges.kaleidoscope.tavern.mixology.ShakerItemBehavior.pour(current.plugin,player,hand,
                        context.getPlayer().world(),new net.momirealms.craftengine.core.world.BlockPos(at.getBlockX(),at.getBlockY(),at.getBlockZ()),drink);
            }
            return drink.interact(player, context.getHand()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
        }
    }

    public static void install(KaleidoscopeTavernPlugin plugin) {
        FurnitureBehaviors.register(ID, (definition, section) -> new FurnitureBehaviorTemplate(definition) {
            @Override
            public FurnitureController createController(Furniture furniture) {
                return new Proxy(furniture);
            }
        });
        ModulePlugin.listen(plugin, new Listener() {
            @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
            public void breakFurniture(FurnitureBreakEvent event) {
                var proxy = event.furniture().controller.get(Proxy.class, 0);
                if (proxy == null) return;
                event.setCancelled(true);
                var current = proxy.owner;
                var player = event.player();
                if (current == null || current.furniture != event.furniture() || current.breakingPlayer != null
                        || !current.permits(player, ProtectionService.Action.BREAK)) return;
                current.breakingPlayer = player;
                current.dropItems = event.dropItems();
                try {
                    player.breakBlock(current.vessel.location().getBlock());
                } finally {
                    current.breakingPlayer = null;
                }
            }

            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
            public void projectileHit(ProjectileHitEvent event) {
                var hit = event.getHitEntity();
                if (hit == null || !Bukkit.isOwnedByCurrentRegion(hit)) return;
                var furniture = CraftEngineFurniture.getLoadedFurnitureByCollider(hit);
                if (furniture == null) return;
                var proxy = furniture.controller.get(Proxy.class, 0);
                var current = proxy == null ? null : proxy.owner;
                if (current != null && current.furniture == furniture && current.vessel instanceof DrinkController && current.vessel.furnitureReady()) {
                    DrinkEvents.shatter(plugin, event.getEntity(), current.vessel.location().getBlock());
                }
            }
        });
    }
}
