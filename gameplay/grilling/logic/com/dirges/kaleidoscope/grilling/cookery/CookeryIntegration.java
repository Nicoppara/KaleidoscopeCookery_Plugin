package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.cookery.stations.ChoppingBoardController;
import com.dirges.kaleidoscope.cookery.stations.PotController;
import com.dirges.kaleidoscope.cookery.stations.StockpotController;
import com.dirges.kaleidoscope.cookery.stations.events.PotExtractDishEvent;
import com.dirges.kaleidoscope.cookery.stations.events.StockpotExtractDishEvent;
import com.dirges.kaleidoscope.grilling.pantry.OilPotData;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningData;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockInteractEvent;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;
import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingBoardRecipe;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.Vec3d;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class CookeryIntegration extends KitchenExtension implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    private final CookeryRecipeRecords records;
    private final CookeryIngredientTransfers ingredients;
    private final KitchenChoppingOverrides choppingOverrides = new KitchenChoppingOverrides();

    @Override protected boolean enabled() { return plugin.isEnabled(); }
    @Override public boolean guarded(BlockEntityController controller, Mutation mutation) {
        return CookeryIngredientTransfers.guarded(controller, mutation);
    }
    @Override public void beforeDrop(BlockEntityController controller, List<Item> drops) {
        CookeryIngredientTransfers.removing(controller, drops);
    }
    @Override public Key ingredient(Key id) { return CookeryVinegar.canonical(id); }
    @Override public List<Key> ingredients(List<Key> ids) { return CookeryVinegar.normalize(ids); }
    @Override public InteractionResult ingredientUse(BlockEntityController controller,
            net.momirealms.craftengine.core.entity.player.Player user, InteractionHand hand, Item held, boolean heat) {
        return ingredients.use(controller, user, hand, held, heat);
    }
    @Override public InteractionResult recipeUse(BlockEntityController controller,
            net.momirealms.craftengine.core.entity.player.Player user, InteractionHand hand,
            Item held, boolean heat, Key blank, Key written) {
        if (!net.kaleidoscope.lib.api.runtime.ModulePlugin.enabled("KaleidoscopeCookeryPlugin")
                || !net.kaleidoscope.lib.api.runtime.ModulePlugin.enabled("CraftEngine")) return null;
        return records.use(controller, user, hand, held, heat, blank, written);
    }
    @Override public LoadingStage choppingStage() { return choppingOverrides.loadingStage(); }
    @Override public ChoppingBoardRecipe choppingRecipe(ChoppingBoardRecipe recipe) {
        return choppingOverrides.recipe(recipe);
    }
    private static final net.momirealms.craftengine.core.util.Key WOOD_SOUND=net.momirealms.craftengine.core.util.Key.of("minecraft:block.wood.place"),WATER_SOUND=net.momirealms.craftengine.core.util.Key.of("minecraft:item.bucket.empty");
    @Override public Key choppingSound(net.momirealms.craftengine.core.world.World world, Vec3d center, Key sound) {
        if (!WOOD_SOUND.equals(sound)) return sound;
        var pos=new BlockPos((int)Math.floor(center.x),(int)Math.floor(center.y),(int)Math.floor(center.z));var platform=(World)world.platformWorld();
        if(!plugin.isEnabled()||!Bukkit.isOwnedByCurrentRegion(platform,pos.x()>>4,pos.z()>>4))return sound;
        var entity=world.storageWorld().getBlockEntityAtIfLoaded(pos,false);if(entity==null||!entity.isValid())return sound;
        var controller=entity.controller.get(ChoppingBoardController.class,0);
        return controller!=null&&waterCut(controller.placedItem().id().asString(),controller.currentStage())?WATER_SOUND:sound;
    }
    static boolean waterCut(String item,int stage){return stage==3&&item.equals("kaleidoscope_grilling:sweet_potato_powder");}
    public CookeryIntegration(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;ingredients=new CookeryIngredientTransfers(plugin);records=new CookeryRecipeRecords(plugin,ingredients);
    }
    @Override public Runnable captureChop(ChoppingBoardController controller) {
        var entity = controller.blockEntity();
        if(!plugin.isEnabled()||entity.world==null||!entity.isValid())return null;
        var world=(World)entity.world.world().platformWorld();var pos=entity.pos;
        if(!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)||!controller.placedItem().id().asString().equals("minecraft:chicken"))return null;
        long generation=plugin.contentGeneration(),activation=plugin.activation();
        return () -> {
            if(!plugin.isEnabled()||plugin.contentGeneration()!=generation||plugin.activation()!=activation||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)
                    ||!entity.isValid()||entity.world.getBlockEntityAtIfLoaded(pos,false)!=entity||!Boolean.TRUE.equals(world.getGameRuleValue(GameRule.DO_TILE_DROPS)))return;
            var result=com.dirges.kaleidoscope.runtime.util.Items.create("kaleidoscope_grilling:chicken_skin",1+java.util.concurrent.ThreadLocalRandom.current().nextInt(3));
            if(result!=null)world.dropItemNaturally(new Location(world,pos.x()+.5,pos.y()+.5,pos.z()+.5),result);
        };
    }
    public boolean table(net.momirealms.craftengine.core.block.ImmutableBlockState state) {
        return state != null && state.behavior().getFirst(com.dirges.kaleidoscope.cookery.furnishing.TableBehavior.class) != null;
    }
    public void activate() {
        var manager = net.momirealms.craftengine.core.plugin.CraftEngine.instance().packManager();
        if (!manager.registerConfigSectionParser(choppingOverrides)) {
            throw new IllegalStateException("Duplicate grilling kitchen chopping rules parser");
        }
        plugin.context().own(() -> manager.unregisterConfigSectionParser(choppingOverrides));
        register();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        LoadedEntityScanner.scanChunks(plugin, null, chunk -> {
            if (KitchenExtension.active() != this) return;
            var stored = BukkitAdaptor.adapt(chunk.getWorld()).storageWorld().getChunkAtIfLoaded(chunk.getX(), chunk.getZ());
            if (stored == null) return;
            for (var entity : stored.blockEntities()) {
                var wrapped = wrap(entity.controller);
                if (wrapped == entity.controller) continue;
                entity.controller = wrapped;
                stored.replaceOrCreateTickingBlockEntity(entity);
                stored.setUnsaved(true);
            }
        });
    }
    @Override public BlockEntityController wrap(BlockEntityController controller) {
        if (controller.get(CookeryCompanionController.class, 0) != null) return controller;
        BlockEntityController kitchen = controller.get(PotController.class, 0);
        if (kitchen == null) kitchen = controller.get(StockpotController.class, 0);
        if (kitchen == null) return controller;
        return new CookeryCompanionController(kitchen.blockEntity(), controller, kitchen, plugin);
    }

    private CookeryCompanionController companion(BlockEntityController kitchen) {
        return companion(kitchen.blockEntity());
    }

    // A pot already loaded when grilling is enabled can be used before the bounded startup scan reaches it.
    private CookeryCompanionController companion(BlockEntity entity) {
        if (entity == null || entity.controller == null) return null;
        var current = entity.controller.get(CookeryCompanionController.class, 0);
        if (current != null || KitchenExtension.active() != this || entity.world == null || !entity.isValid()) return current;
        var world = (World) entity.world.world().platformWorld();
        int x = entity.pos.x() >> 4, z = entity.pos.z() >> 4;
        if (!Bukkit.isOwnedByCurrentRegion(world, x, z) || !world.isChunkLoaded(x, z)) return null;
        var stored = entity.world.getChunkAtIfLoaded(x, z);
        if (stored == null || entity.world.getBlockEntityAtIfLoaded(entity.pos, false) != entity) return null;
        var wrapped = wrap(entity.controller);
        if (wrapped == entity.controller) return null;
        entity.controller = wrapped;
        stored.replaceOrCreateTickingBlockEntity(entity);
        stored.setUnsaved(true);
        return wrapped.get(CookeryCompanionController.class, 0);
    }
    @Override public void reset(PotController pot) {
        var controller = companion(pot);
        if (controller != null) controller.resetPot();
    }
    @Override public void oilAdded(PotController pot, Item oil) {
        var controller = companion(pot);
        if (controller == null || !pot.hasOil()) return;
        ItemStack source = (ItemStack) oil.platformItem();
        controller.oil(OilPotData.typed(source) ? OilPotData.read(source).type().id : "default");
    }
    @Override public Item prepared(BlockEntityController kitchen, Item dish) {
        var controller = companion(kitchen);
        return controller == null || dish.isEmpty() ? dish : controller.prepared(dish);
    }
    @Override public Item serve(BlockEntityController kitchen, Item portion) {
        if (portion == null || portion.isEmpty()) return portion;
        var controller = companion(kitchen);
        return controller == null ? portion : net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(
                controller.serve((ItemStack) portion.platformItem()));
    }
    private CookeryCompanionController controller(Location location) {
        if (!Bukkit.isOwnedByCurrentRegion(location)) return null;
        var entity = BukkitAdaptor.adapt(location.getWorld()).storageWorld().getBlockEntityAtIfLoaded(new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()));
        return companion(entity);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void season(CustomBlockInteractEvent event) {
        if (event.action() != CustomBlockInteractEvent.Action.RIGHT_CLICK || event.hand() != InteractionHand.MAIN_HAND) return;
        var player = event.player();if(!Bukkit.isOwnedByCurrentRegion(player))return;
        var held = player.getInventory().getItemInMainHand().clone();
        if (!SeasoningData.finished(held)) return;
        var location=event.location();var controller = controller(location); if (controller == null) return;
        event.setCancelled(true);
        if (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.ADVENTURE) return;
        if (!plugin.getConfig().getBoolean("hot-food.cookery-integration", true)) {
            player.sendActionBar(net.kyori.adventure.text.Component.translatable("message.kaleidoscope_grilling.cookery_integration_disabled")); return;
        }
        long activation=plugin.activation(),generation=plugin.contentGeneration();var entity=controller.blockEntity();var state=entity.blockState;var mode=player.getGameMode();
        BooleanSupplier live=()->plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation
                &&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()&&Bukkit.isOwnedByCurrentRegion(player)
                &&plugin.getConfig().getBoolean("hot-food.cookery-integration",true)&&player.isValid()&&!player.isDead()&&player.getGameMode()==mode
                &&player.getWorld()==location.getWorld()&&controller(location)==controller&&entity.isValid()&&entity.blockState==state;
        try {
            if(!live.getAsBoolean())return;
            var ingredients = SeasoningData.ingredients(held); if (ingredients.isEmpty()) return;
            var prepared=controller.prepareSeason(ingredients);
            if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)||!live.getAsBoolean())return;
            ItemStack replacement = mode == GameMode.CREATIVE ? held : SeasoningData.afterUse(held, 1, plugin);
            if (replacement == null) return;
            if(!PreparedPlayerOutput.replaceHand(player,EquipmentSlot.HAND,held,replacement,List.of(),plugin,live,()->live.getAsBoolean()&&prepared.getAsBoolean()))return;
            if(!Bukkit.isOwnedByCurrentRegion(player))return;
            if(SeasoningData.finished(replacement))plugin.grillActions().start(player,EquipmentSlot.HAND,"season",replacement);
            player.getWorld().playSound(player.getLocation(), "kaleidoscope_grilling:season",SoundCategory.PLAYERS,.85f,1);player.swingMainHand();
        } catch (IllegalArgumentException invalid) { player.sendMessage("调料数据无效，未消耗调料瓶"); }
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void pot(PotExtractDishEvent event) {
        var controller = controller(event.location()); if (controller == null) return;
        if (event.dish() == null || event.dish().isEmpty()) { event.setCancelled(true); return; }
        event.setDish(controller.serve(event.dish()));
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void stockpot(StockpotExtractDishEvent event) {
        var controller = controller(event.location()); if (controller == null) return;
        if (event.dish() == null || event.dish().isEmpty()) { event.setCancelled(true); return; }
        event.setDish(controller.serve(event.dish()));
    }
}
