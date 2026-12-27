import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.kaleidoscope.lib.api.craftengine.CraftEngineBridge;
import net.kaleidoscope.lib.api.effect.CustomEffectService;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.momirealms.craftengine.bukkit.item.DataComponentTypes;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** Run only in a disposable test world. The fake claim covers x >= 9, one block from the explosion. */
public final class DrinkProtectionProbe extends JavaPlugin implements Listener {
    private static final String LIQUOR = "kaleidoscope_world_liquor:", TAVERN = "kaleidoscope_tavern:";
    private static final int Y = 271;
    private World world;
    private Player actor;
    private final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> clientBlocks = new java.util.concurrent.ConcurrentHashMap<>();
    private void observeBlock(Packet<?> packet) {
        if (packet instanceof net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket update)
            clientBlocks.put(update.getPos(), update.getBlockState());
    }
    private CraftEngineBridge ce;
    private boolean deny = true, ordinary, denyMeal;
    private int blasts, blockedBlocks, terrainChecks, unprotectedBlasts;
    private boolean protectedBeforeLoot;
    private final ProtectionService claims = new ProtectionService() {
        public boolean allowed(Player player, Action action, Location target) {
            if (!action.changesTerrain()) return true;
            terrainChecks++;
            if (target.getBlockX() >= 9) blockedBlocks++;
            return !deny && target.getBlockX() < 9;
        }
        public boolean allowed(Player player, Action action, Entity victim) { return true; }
        public boolean automationAllowed(Action action, Location at) { return false; }
    };

    @Override public void onEnable() { Bukkit.getPluginManager().registerEvents(this, this); }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        world = Bukkit.getWorlds().getFirst();
        world.getChunkAtAsync(0, 0).thenAccept(chunk -> Bukkit.getRegionScheduler().execute(this, world, 0, 0, () -> {
            world.addPluginChunkTicket(0, 0, this);
            Bukkit.getRegionScheduler().runDelayed(this, world, 0, 0, task -> {
                try { test(); }
                catch (Throwable error) { getLogger().log(java.util.logging.Level.SEVERE, "DRINK_GUARD_FAIL", error); }
                finally { world.removePluginChunkTicket(0, 0, this); }
            }, 15);
        }));
        return true;
    }

    private void check(boolean value, String description) {
        if (!value) throw new AssertionError(description);
    }
    private ItemStack item(String id) { return ce.createItem(id).orElseThrow(() -> new IllegalStateException(id)); }
    @EventHandler(priority = EventPriority.HIGH)
    public void denyMeal(PlayerItemConsumeEvent event) {
        if (denyMeal && event.getPlayer() == actor) event.setCancelled(true);
    }

    private void bag() {
        String id = "kaleidoscopecookery:transmutation_lunch_bag";
        var view = actor.getOpenInventory();
        int slot = 36;
        view.setItem(slot,item(id));
        view.setCursor(new ItemStack(Material.APPLE,2));
        for (int remaining : new int[]{2,0,1}) {
            if (remaining==1) view.setCursor(new ItemStack(Material.APPLE));
            var click = new org.bukkit.event.inventory.InventoryClickEvent(view,
                    org.bukkit.event.inventory.InventoryType.SlotType.QUICKBAR,slot,
                    org.bukkit.event.inventory.ClickType.RIGHT,org.bukkit.event.inventory.InventoryAction.SWAP_WITH_CURSOR);
            click.callEvent();
            var preview = view.getItem(slot).lore();
            if (remaining==0) {
                check(view.getCursor().getType()==Material.APPLE && view.getCursor().getAmount()==2,"bag retrieval");
                check(preview==null || !preview.toString().contains("apple"),"stale preview");
                continue;
            }
            check(click.isCancelled() && preview!=null && preview.toString().contains("apple")
                    && preview.toString().contains("\u00d7"+remaining),"bag preview "+preview);
        }
        check(view.getCursor().isEmpty(),"apple not inserted");
        view.setCursor(null);
        var bag = ItemStackUtils.wrap(item(id + "_eating"));
        bag.setSparrowTagComponent(DataComponentTypes.BUNDLE_CONTENTS,
                ItemStackUtils.wrap(view.getItem(slot)).getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS));
        var stack = ItemStackUtils.getBukkitStack(bag);
        actor.setFoodLevel(10);
        denyMeal = true;
        attempt(stack, false);
        check(actor.getFoodLevel() == 10, "cancelled lunch bag applied nutrition");
        denyMeal = false;
        var food = new PlayerItemConsumeEvent(actor, stack.clone(), EquipmentSlot.HAND);
        food.callEvent();
        var restored = actor.getInventory().getItemInMainHand();
        check(food.isCancelled() && actor.getFoodLevel() == 14, "allowed lunch bag did not consume exactly one apple");
        check(restored.lore()==null || !restored.lore().toString().contains("apple"),"stale food in empty bag");
        getLogger().info("BAG_PREVIEW_PASS");
        check(ce.itemId(restored).orElse("").equals(id), "lunch bag not restored");
        check(!(ItemStackUtils.wrap(restored).getComponentAsSparrowTag(DataComponentTypes.BUNDLE_CONTENTS)
                instanceof ListTag remaining) || remaining.isEmpty(), "apple not debited");
    }
    private void effectAudit(CustomEffectService effects) {
        int tested = 0;
        for (String id : new TreeSet<>(effects.ids())) {
            boolean flight = id.equals("kaleidoscope_world_liquor:creative_flight")
                    && Boolean.getBoolean("probe.flight");
            if (flight) {
                actor.setAllowFlight(false);
                actor.setFlySpeed(0.17f);
            }
            if (Set.of("upside_down","zenith","shriek_attack","level_boost","crazy","explosion","respawn").contains(id.split(":")[1])) continue;
            if (!effects.apply(actor,id,200,0) || !effects.has(actor,id)) throw new AssertionError("missing active effect "+id);
            if (flight) {
                check(actor.getAllowFlight() && Math.abs(actor.getFlySpeed() - 0.01f) < 0.00001f, "flight speed " + actor.getFlySpeed());
                check(effects.durations(actor).get(id) == 200, "flight duration changed");
            }
            check(effects.clear(actor,id) && !effects.has(actor,id),"failed to clear "+id);
            if (flight) {
                check(!actor.getAllowFlight() && actor.getFlySpeed() == 0.17f, "flight not restored");
                actor.setAllowFlight(true);
                check(effects.apply(actor,id,200,0) && effects.clear(actor,id), "external flight");
                check(actor.getAllowFlight() && actor.getFlySpeed() == 0.17f, "external flight modified");
                actor.setAllowFlight(false);
                getLogger().info("FLIGHT_SPEED_PASS");
            }
            tested++;
        }
        getLogger().info("EFFECT_AUDIT_PASS timed="+tested);
    }
    private void attempt(ItemStack stack, boolean allowed) {
        actor.getInventory().setItemInMainHand(stack.clone());
        var event = new PlayerItemConsumeEvent(actor, stack.clone(), EquipmentSlot.HAND);
        event.callEvent();
        check(event.isCancelled() != allowed, "wrong consume decision " + ce.itemId(stack) + " allow=" + allowed);
        if (!allowed) check(actor.getInventory().getItemInMainHand().equals(stack), "denied drink debited");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beforeLoot(EntityExplodeEvent event) {
        if (actor == null || event.getEntity() != actor || ordinary) return;
        protectedBeforeLoot = event.blockList().stream().noneMatch(block -> block.getX() >= 9);
        // Simulate a later plugin expanding the affected area. The final pass must remove it again.
        event.blockList().add(world.getBlockAt(9, Y, 8));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void observed(EntityExplodeEvent event) {
        if (actor == null || event.getEntity() != actor) return;
        if (ordinary) { unprotectedBlasts++; return; }
        blasts++;
        if (event.blockList().stream().anyMatch(b -> b.getX() >= 9)) blockedBlocks = -1000000;
    }

    private Object field(Object source, String name) throws ReflectiveOperationException {
        var field = source.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(source);
    }

    private void abilities(ServerPlayer player, CustomEffectService effects) throws ReflectiveOperationException {
        var tavern = ModulePlugin.find("KaleidoscopeTavernPlugin");
        var molotovs = tavern.getClass().getMethod("molotovs").invoke(tavern);
        var launch = molotovs.getClass().getMethod("launch", LivingEntity.class, ItemStack.class);
        var result = launch.invoke(molotovs, actor, item(TAVERN + "molotov"));
        check(!(boolean)result.getClass().getMethod("launched").invoke(result)
                && !(boolean)result.getClass().getMethod("consume").invoke(result), "molotov was spent while denied");
        var open = world.getBlockAt(7, Y - 1, 8);
        var blocked = world.getBlockAt(9, Y - 1, 8);
        var liquor = ModulePlugin.find("KaleidoscopeWorldLiquorPlugin");
        var motion = field(liquor.getClass().getMethod("effects").invoke(liquor), "motion");
        var tickMotion = motion.getClass().getDeclaredMethod("tick", LivingEntity.class);
        tickMotion.setAccessible(true);
        var heat = field(tavern.getClass().getMethod("effects").invoke(tavern), "ardent");
        var tickHeat = heat.getClass().getDeclaredMethod("tick", Player.class, int.class);
        tickHeat.setAccessible(true);
        var openStone = world.getBlockAt(7, Y, 9);
        var blockedStone = world.getBlockAt(9, Y, 9);
        try {
            deny = false;
            player.setOnGround(true);
            open.setType(Material.WATER, false);
            blocked.setType(Material.WATER, false);
            var captain = field(liquor.getClass().getMethod("effects").invoke(liquor), "captain");
            var tickSurface = captain.getClass().getDeclaredMethod("tick", Player.class);
            tickSurface.setAccessible(true);
            var pos = new net.minecraft.core.BlockPos(7, Y-1, 8);
            var barrier = net.minecraft.world.level.block.Blocks.BARRIER;
            var water = net.minecraft.world.level.block.Blocks.WATER;
            check(effects.apply(actor, LIQUOR+"captain_gift", 200, 0), "water walking rejected");
            var shown = clientBlocks.get(pos);
            check(shown != null && shown.is(barrier) && !shown.getFluidState().isEmpty(), "surface packet "+shown+" at "+actor.getLocation());
            check(open.getType()==Material.WATER, "water walking changed world");
            actor.setSneaking(true);
            tickSurface.invoke(captain, actor);
            check(clientBlocks.get(pos).is(water), "sneak didn't remove support");
            actor.setSneaking(false);
            tickSurface.invoke(captain, actor);
            check(clientBlocks.get(pos).is(barrier), "support didn't return");
            player.setPos(12.5, Y + .2, 8.5);
            tickSurface.invoke(captain, actor);
            check(clientBlocks.get(pos).is(water), "left stale collision");
            player.setPos(8.5, Y + .2, 8.5);
            tickSurface.invoke(captain, actor);
            check(clientBlocks.get(pos).is(barrier), "failed to re-enter");
            var base = world.getBlockAt(7,Y-3,8);
            var middle = world.getBlockAt(7,Y-2,8);
            var savedHand = actor.getInventory().getItemInMainHand();
            var gravity = actor.getAttribute(org.bukkit.attribute.Attribute.GRAVITY);
            double initialGravity = gravity.getValue();
            try {
                base.setType(Material.STONE, false);
                middle.setType(Material.WATER, false);
                player.setPos(8.5,Y,8.5);
                player.setYRot(90);
                player.setXRot(60);
                tickSurface.invoke(captain,actor);
                check(clientBlocks.get(pos).is(water),"diagonal aim still blocked");
                check(gravity.getValue()==initialGravity,"diagonal aim changed gravity");
                player.setPos(7.5,Y,8.5);
                player.setXRot(90);
                tickSurface.invoke(captain,actor);
                tickSurface.invoke(captain,actor);
                check(clientBlocks.get(pos).is(water) && gravity.getValue()==0,"direct aim blocked");
                var hit = (net.minecraft.world.phys.BlockHitResult)player.pick(4.5,1,false);
                check(hit.getBlockPos().equals(pos.below(2)), "unexpected underwater target "+hit);
                actor.getInventory().setItemInMainHand(new ItemStack(Material.COBBLESTONE,2));
                var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
                player.gameMode.useItemOn(player,player.level(),player.getItemInHand(hand),hand,hit);
                check(middle.getType()==Material.COBBLESTONE, "underwater place "+middle.getType());
                var dig = (net.minecraft.world.phys.BlockHitResult)player.pick(4.5,1,false);
                check(dig.getBlockPos().equals(pos.below()) && player.gameMode.destroyBlock(dig.getBlockPos()),"underwater dig");
                check(open.getType()==Material.WATER && middle.getType()!=Material.COBBLESTONE,"water or break changed");
                player.setXRot(0);
                tickSurface.invoke(captain,actor);
                check(gravity.getValue()==initialGravity && clientBlocks.get(pos).is(barrier),"look away restore");
                player.setXRot(90);
                tickSurface.invoke(captain,actor);
                tickSurface.invoke(captain,actor);
            } finally {
                actor.getInventory().setItemInMainHand(savedHand);
                middle.setType(Material.AIR,false);
                base.setType(Material.AIR,false);
                player.setXRot(0);
                player.setYRot(0);
                player.setPos(8.5,Y+.2,8.5);
            }
            check(effects.clear(actor,LIQUOR+"captain_gift") && clientBlocks.get(pos).is(water), "support survived clear");
            check(gravity.getValue()==initialGravity,"gravity survived clear");
            getLogger().info("WATER_WALK_PASS diagonal=true place=true dig=true gravity=true");
            check(effects.apply(actor, LIQUOR + "frost_walker", 200, 0), "frost effect rejected");
            tickMotion.invoke(motion, actor);
            check(open.getType() == Material.FROSTED_ICE && blocked.getType() == Material.WATER,
                    "frost boundary open=" + open.getType() + " protected=" + blocked.getType());
            player.setYRot(0);
            actor.setSprinting(true);
            openStone.setType(Material.STONE, false);
            blockedStone.setType(Material.STONE, false);
            check(effects.apply(actor, TAVERN + "ardent_heat", 200, 0), "ardent effect rejected");
            tickHeat.invoke(heat, actor, 200);
            check(openStone.getType().isAir() && blockedStone.getType() == Material.STONE,
                    "ardent boundary open=" + openStone.getType() + " protected=" + blockedStone.getType());
            deny = true;
            openStone.setType(Material.STONE, false);
            tickHeat.invoke(heat, actor, 199);
            check(openStone.getType() == Material.STONE, "charge bypassed permission revocation");
        } finally {
            deny = true;
            actor.setSprinting(false);
            effects.clear(actor, LIQUOR + "frost_walker");
            effects.clear(actor, TAVERN + "ardent_heat");
            for (var block : List.of(open, blocked, openStone, blockedStone)) block.setType(Material.AIR, false);
        }
    }

    private void test() throws ReflectiveOperationException {
        var level = ((CraftWorld)world).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "DrinkGuard");
        var player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override public void send(Packet<?> p) { observeBlock(p); }
            @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener f) { observeBlock(p); }
            @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener f, boolean flush) { observeBlock(p); }
        };
        connection.channel = new EmbeddedChannel();
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player, CommonListenerCookie.createInitial(profile, false));
        player.setPos(8.5, Y + .2, 8.5);
        actor = player.getBukkitEntity();
        var fake = net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance();
        var region = io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();
        var list = level.getServer().getPlayerList();
        fake.addFakePlayer(actor);
        region.addEntity(player);
        list.getPlayers().add(player);
        list.getPlayersByUUID().put(player.getUUID(), player);
        player.valid = true;
        var services = Bukkit.getServicesManager();
        services.register(ProtectionService.class, claims, this, ServicePriority.Highest);
        try {
            check(actor.isValid() && actor.isOnline() && Bukkit.isOwnedByCurrentRegion(actor), "fake player invalid");
            ce = services.load(CraftEngineBridge.class);
            var effects = services.load(CustomEffectService.class);
            var bridge = services.load(GameplayNativeBridge.class);
            check(effects.registered(LIQUOR + "explosion"), "explosion provider unavailable");
            getLogger().info("EFFECT_REGISTRY count="+effects.ids().size());
            bag();
            attempt(item(TAVERN + "emerald"), true);
            var tea = item(LIQUOR + "cool_tea");
            var low = tea.clone();
            low.editMeta(meta -> meta.getPersistentDataContainer().set(new NamespacedKey("kaleidoscope_tavern","brew_level"), PersistentDataType.INTEGER, 2));
            attempt(low, true);
            check(terrainChecks == 0, "ordinary drink required build access");
            attempt(tea, false);
            attempt(item(TAVERN + "brass_heart"), false);
            attempt(item(TAVERN + "depth_charge"), false);
            var dangerous = item(LIQUOR + "jerk");
            attempt(dangerous, false);
            var signature = item(TAVERN + "signature_cocktail");
            signature.editMeta(meta -> meta.getPersistentDataContainer().set(new NamespacedKey("kaleidoscope_tavern","cocktail_effects"),
                    PersistentDataType.STRING, "[{\"id\":\"kaleidoscope_world_liquor:explosion\",\"ticks\":20,\"amplifier\":0,\"probability\":0.1}]"));
            attempt(signature, false);
            var retained = bridge.finishUsingItem(actor, dangerous.clone());
            check(retained.equals(dangerous), "native finish consumed denied drink");
            effects.apply(actor, LIQUOR + "explosion", 1, 0);
            check(blasts == 0, "denied explosion executed");
            abilities(player, effects);
            var npc = world.spawn(new Location(world, 8.5, Y, 8.5), Cow.class, cow -> cow.setAI(false));
            try {
                var retainedNpc = bridge.finishUsingItem(npc, dangerous.clone());
                check(retainedNpc.equals(dangerous), "unattended drinking bypassed claim");
            } finally {
                npc.remove();
            }
            deny = false;
            attempt(dangerous, true);
            attempt(signature, true);
            var protectedBlock = world.getBlockAt(9, Y, 8);
            var openBlock = world.getBlockAt(7, Y, 8);
            protectedBlock.setType(Material.GLASS, false);
            openBlock.setType(Material.GLASS, false);
            var protectedMob = world.spawn(new Location(world, 9.4, Y, 9.7), Cow.class, cow -> cow.setAI(false));
            double health = protectedMob.getHealth();
            try {
                bridge.finishUsingItem(actor, dangerous.clone());
                check(protectedMob.isValid() && protectedMob.getHealth() == health, "blast damaged a protected entity");
            } finally {
                protectedMob.remove();
            }
            check(blasts == 1, "expected one drink explosion, got " + blasts);
            check(protectedBeforeLoot, "claim protection ran after block loot calculation");
            check(blockedBlocks > 0 && protectedBlock.getType() == Material.GLASS && openBlock.getType().isAir(),
                    "claim boundary not respected, checks=" + blockedBlocks + " protected=" + protectedBlock.getType() + " open=" + openBlock.getType());
            ordinary = true;
            world.createExplosion(actor.getLocation(), 3f, false, true, actor);
            check(unprotectedBlasts == 1 && protectedBlock.getType().isAir(), "unrelated explosion was filtered");
            effectAudit(effects);
            getLogger().info("DRINK_GUARD_PASS bag=true ordinary=true quality=true signature=true npc=true nativeDebit=true boundary=true mob=true molotov=true frost=true heat=true beforeLoot=true lateAdd=true checks=" + terrainChecks);
        } finally {
            services.unregister(ProtectionService.class, claims);
            list.getPlayers().remove(player);
            list.getPlayersByUUID().remove(player.getUUID(), player);
            player.valid = false;
            region.removeEntity(player);
            fake.removeFakePlayer(actor);
            connection.channel.close();
            actor = null;
        }
    }
}
