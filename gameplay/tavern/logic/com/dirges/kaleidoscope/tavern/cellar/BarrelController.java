package com.dirges.kaleidoscope.tavern.cellar;

import net.kaleidoscope.lib.api.client.StationPreview;

import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.mixology.DrinkData;
import com.dirges.kaleidoscope.tavern.mixology.DrinkTooltipText;
import net.kyori.adventure.text.Component;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Location;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class BarrelController extends WorkstationController implements StationPreview {
    @Override protected net.kaleidoscope.lib.api.protection.ProtectionService.Action pickupAction(){return net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK;}

    public static final int CAPACITY = 4000;
    private final BarrelFermentation brew = new BarrelFermentation();
    private String fluid = "";
    private int fluidAmount;
    private String recipeId = "";
    private static final String FAILED_BATCH = "kaleidoscope_tavern:empty";
    private static final String VINEGAR = "kaleidoscope_tavern:vinegar";
    private boolean clockSaved;
    private Set<String> batchCarriers = Set.of();
    private BrewingSettings.Barrel rules() {
        return fluidAmount > 0 || brew.quality > 0 ? brew.rules : tavern().brewingSettings().barrel();
    }
    public int capacity() { return rules().capacityMb(); }
    public int maxQuality() { return rules().maxQuality(); }
    private final BarrelContentsElement contentsElement;
    private boolean renderDirty = true;
    private int renderTick;
    private long batchSerial;
    private boolean suppressDrops;
    public void suppressDrops(boolean value) { suppressDrops = value; }
    public boolean dropsSuppressed() { return suppressDrops; }
    public record Serving(long batch, int quality, int remaining, ItemStack item) {
        public Serving { item = item.asOne(); }
        @Override public ItemStack item() { return item.asOne(); }
    }

    public BarrelController(BlockEntity entity, AddonPlugin plugin) { super(entity, plugin, "barrel"); contentsElement = new BarrelContentsElement(plugin, entity.pos); }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(contentsElement.display); }
    @Override protected void processChanged() { renderDirty = true; }
    @Override public void onLoad() { contentsElement.display.activate(); renderDirty = true; renderContents(); }
    @Override public void onUnload() { contentsElement.display.deactivate(); }
    @Override public void preBlockStateChange(net.momirealms.craftengine.core.block.ImmutableBlockState state) { renderDirty = true; }
    private void renderContents() {
        if (blockEntity.world == null) return;
        boolean refresh = renderDirty;
        if (refresh) renderDirty = !contentsElement.rebuild(inputs, fluid, Math.round(fluidAmount * (float) CAPACITY / capacity()), brew.open && BarrelBehavior.formed(blockEntity.blockState));
        if (refresh || contentsElement.animated() && ++renderTick % 3 == 0 && contentsElement.display.hasViewers()) contentsElement.animate(((org.bukkit.World) blockEntity.world.world().platformWorld()).getGameTime());
    }
    private KaleidoscopeTavernPlugin tavern() { return (KaleidoscopeTavernPlugin) plugin; }
    public boolean isOpen() { return brew.open; }
    public int quality() { return brew.quality; }
    public int fluidAmount() { return fluidAmount; }
    public String fluid() { return fluid; }
    public String outputId() { return outputs.isEmpty() ? "" : Items.id(outputs.getFirst()); }
    public enum Acceleration { NOT_BREWING, MAXIMUM, APPLIED }
    public Acceleration accelerate() { return accelerate(false); }
    public Acceleration accelerate(boolean maximum) {
        if(delivering() || !plugin.isEnabled() || blockEntity.world==null || !blockEntity.isValid()
                || !BarrelBehavior.owned((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos)) return Acceleration.NOT_BREWING;
        if(brew.quality<=0 || outputs.isEmpty()) return Acceleration.NOT_BREWING;
        if(brew.quality>=maxQuality()) return Acceleration.MAXIMUM;
        if(!brew.accelerate(maximum)) return Acceleration.NOT_BREWING;
        batchSerial++;changed();return Acceleration.APPLIED;
    }
    @Override public int remainingTicks() { return brew.remaining; }

    public boolean openLid() { boolean result = brew.openLid(); if (result) { syncLid(); changed(); } return result; }
    public void closeLid() { closeLid(null); }
    private void closeLid(Player player) {
        brew.seal(player == null ? "" : player.getName());
        syncLid();
        changed();
    }
    private void syncLid() {
        var state = blockEntity.blockState;
        if (BarrelBehavior.compact(state) || state.getProperty("open") != null) {
            var next = BarrelBehavior.lid(state, brew.open);
            CraftEngineBlocks.place(new Location((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()), next, false);
            blockEntity.setBlockState(next);
        }
    }
    public void interactPart(Player player, int layer, int index) {
        if(delivering()||!sourceOwned())return;
        if (!BarrelBehavior.formed(blockEntity.blockState)) { interact(player); return; }
        if (layer != 2) { info(player); return; }
        if (!brew.open) {
            if (openLid()) sound(player, "minecraft:block.barrel.open");
            
            return;
        }
        if (index != 4) {
            if (player.getInventory().getItemInMainHand().isEmpty()) {
                closeLid(player);
                sound(player, "minecraft:block.barrel.close");
            }
            return;
        }
        handleContents(player);
    }
    @Override public boolean begin() {
        if (delivering()) return false;
        closeLid(); return true;
    }
    private boolean acceptsFluid(BarrelFluids.Container container) {
        return brew.open && brew.quality == 0 && inputs.isEmpty()
                && fluidAmount + container.amount() <= capacity() && (fluidAmount == 0 || fluid.equals(container.fluid()));
    }
    private void addFluid(BarrelFluids.Container container) {
        if (fluidAmount == 0) brew.rules = rules();
        fluid = container.fluid();
        fluidAmount += container.amount();
        changed();
    }
    private int ingredientRoom(ItemStack item) {
        if (item == null || item.isEmpty()) return 0;
        if (!brew.open || brew.quality > 0 || fluidAmount != capacity() || tavern().barrelFluids().container(Items.id(item))) return 0;
        int capacity = Math.min(16, item.getMaxStackSize());
        for (ItemStack input : inputs) if (input.isSimilar(item) && input.getAmount() < capacity) return capacity - input.getAmount();
        return inputs.size() < 4 ? capacity : 0;
    }
    private void addIngredient(ItemStack item, int amount) {
        var prepared=prepareIngredients(item,amount);if(prepared==null)throw new IllegalArgumentException("Invalid barrel ingredient quantity");
        inputs.clear();inputs.addAll(prepared);changed();
    }
    private List<ItemStack> prepareIngredients(ItemStack item,int amount){
        if(amount<1||amount>ingredientRoom(item))return null;var prepared=new ArrayList<>(copyItems(inputs));
        for(var input:prepared)if(input.isSimilar(item)&&input.getAmount()<Math.min(16,input.getMaxStackSize())){input.add(amount);return prepared;}
        prepared.add(item.asQuantity(amount));return prepared;
    }
    @Override public boolean insert(ItemStack item) {
        if (delivering() || item == null || item.isEmpty()) return false;
        BarrelFluids.Container container = tavern().barrelFluids().filled(Items.id(item));
        if (container != null && acceptsFluid(container)) { addFluid(container); return true; }
        if (ingredientRoom(item) <= 0) return false;
        addIngredient(item, 1); return true;
    }
    @Override public void interact(Player player) {
        if(delivering()||!sourceOwned())return;
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.isEmpty() && player.isSneaking()) {
            if (brew.open) { closeLid(player); sound(player, "minecraft:block.barrel.close"); }
            else if (openLid()) sound(player, "minecraft:block.barrel.open");
            else { return; }
            info(player); return;
        }
        if (!brew.open || brew.quality > 0) { info(player); return; }
        handleContents(player);
    }
    private void handleContents(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.isEmpty()) {
            if (!inputs.isEmpty()) {var before=copyItems(inputs);if(claim(player,List.of(before.getLast()),()->brew.open&&brew.quality==0&&before.equals(inputs),()->inputs.removeLast()))sound(player, "minecraft:entity.item_frame.remove_item");}
            info(player); return;
        }
        String id = Items.id(held);
        BarrelFluids.Container filled = tavern().barrelFluids().filled(id);
        if (filled != null) {
            ItemStack empty = Items.create(filled.empty(), 1);
            if (empty != null && acceptsFluid(filled)) {
                String originalFluid=fluid;int originalAmount=fluidAmount;
                var batch = rules();
                if(exchange(player,org.bukkit.inventory.EquipmentSlot.HAND,empty,()->originalFluid.equals(fluid)&&originalAmount==fluidAmount&&batch.equals(rules())&&acceptsFluid(filled),()->addFluid(filled)))sound(player, "minecraft:item.bucket.empty");
            } 
            return;
        }
        BarrelFluids.Container empty = tavern().barrelFluids().empty(id, fluid, fluidAmount);
        if (empty != null && inputs.isEmpty()) {
            ItemStack result = Items.create(empty.filled(), 1);
            if (result == null) { return; }
            String originalFluid=fluid;int originalAmount=fluidAmount;
            if(exchange(player,org.bukkit.inventory.EquipmentSlot.HAND,result,()->brew.open&&brew.quality==0&&inputs.isEmpty()&&originalFluid.equals(fluid)&&originalAmount==fluidAmount,()->{fluidAmount-=empty.amount();if(fluidAmount==0)fluid="";}))sound(player, "minecraft:item.bucket.fill");return;
        }
        int amount = Math.min(held.getAmount(), ingredientRoom(held));
        if (amount > 0) {
            // Like the source barrel, moving ingredients consumes the accepted portion in creative too.
            var before=copyItems(inputs);var prepared=prepareIngredients(held,amount);ItemStack original=held.clone(),remaining=original.asQuantity(original.getAmount()-amount);
            String originalFluid=fluid;int originalAmount=fluidAmount;
            if(prepared!=null&&replaceHand(player,org.bukkit.inventory.EquipmentSlot.HAND,original,remaining,()->before.equals(inputs)&&originalFluid.equals(fluid)&&originalAmount==fluidAmount&&ingredientRoom(original)>=amount,()->{inputs.clear();inputs.addAll(prepared);return true;}))sound(player, "minecraft:entity.item_frame.add_item");
        }
        info(player);
    }
    private void info(Player player) {
        if (brew.quality > 0) {
            var output=outputs.isEmpty()?ItemStack.empty():outputs.getFirst();
            player.sendActionBar(brewingInfo(output.isEmpty()?Component.empty():com.dirges.kaleidoscope.runtime.util.ItemData.name(output),output.getAmount(),brew.quality,brew.remaining,maxQuality()));
        }
        else player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.not_brewing"));
    }
    static Component brewingInfo(Component name,int count,int quality,int remaining) {
        return brewingInfo(name,count,quality,remaining,6);
    }
    private static Component brewingInfo(Component name,int count,int quality,int remaining,int maximum) {
        if(quality<=0||count<=0)return Component.translatable("message.kaleidoscope_tavern.barrel.not_brewing");
        Component level=Component.translatable("message.kaleidoscope_tavern.barrel.brew_level."+quality);
        return quality>=maximum?Component.translatable("message.kaleidoscope_tavern.barrel.brew_info.full",name,Component.text(count),level)
                :Component.translatable("message.kaleidoscope_tavern.barrel.brew_info.next",name,Component.text(count),level,Component.text(DrinkTooltipText.duration(Math.max(0,remaining))));
    }
    private void sound(Player player, String sound) {
        var world=player.getWorld();
        var at=new org.bukkit.Location(world,blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);
        boolean lid=sound.startsWith("minecraft:block.barrel.");
        // The source uses its opening cue for both lid directions, two blocks above the controller.
        if(lid){at.add(0,2,0);sound="minecraft:block.barrel.open";}
        boolean transfer=sound.startsWith("minecraft:entity.item_frame.");
        var random=java.util.concurrent.ThreadLocalRandom.current();
        world.playSound(at,sound,org.bukkit.SoundCategory.BLOCKS,transfer?.5f+random.nextFloat():1,transfer?.6f+random.nextFloat()*.7f:1);
    }
    private void startBatch() {
        var ce = net.momirealms.craftengine.core.plugin.CraftEngine.instance();
        if (ce.isReloading() || !tavern().feature("barrel-brewing")) return;
        var recipes = tavern().barrelRecipes();
        var fluids = tavern().barrelFluids();
        var recipeView = recipes.snapshot();
        var fluidView = fluids.snapshot();
        if (recipeView == null || fluidView == null || !fluidView.contains(fluid)) return;
        long generation = plugin.contentGeneration();
        String sourceFluid = fluid;
        var before = copyItems(inputs);
        var ingredients = before.stream().map(Items::id).toList();
        if (ingredients.stream().anyMatch(id -> !BarrelRecipes.available(id))) return;
        var recipe = recipeView.match(sourceFluid, ingredients);
        if (!tavern().allowsBrewing(recipe) || recipe == null && recipeView.unavailable(sourceFluid, ingredients)) return;
        String output = recipe == null ? VINEGAR : recipe.result();
        int count = recipe == null ? 16 : BarrelRecipe.yield(before.stream().map(ItemStack::getAmount).toList());
        var carriers = recipe == null ? Set.of("kaleidoscope_tavern:empty_bottle") : recipe.carriers();
        if (carriers.stream().noneMatch(BarrelRecipes::available)) return;
        ItemStack result = Items.create(output, count);
        if (result == null || result.isEmpty() || !output.equals(Items.id(result))) return;
        // Building an item can trigger other plugins. Recheck the exact inputs and both registries before consuming.
        if (ce.isReloading() || generation != plugin.contentGeneration() || !recipes.live(recipeView) || !fluids.live(fluidView)
                || !tavern().allowsBrewing(recipe) || !sourceOwned() || !sourceFluid.equals(fluid)
                || fluidAmount != capacity() || !before.equals(inputs) || !outputs.isEmpty()) return;
        var world = (org.bukkit.World) blockEntity.world.world().platformWorld();
        if (!brew.start(recipe == null ? 2400 : recipe.unitTime(), world.getFullTime())) return;
        recipeId = recipe == null ? FAILED_BATCH : recipe.id();
        batchCarriers = Set.copyOf(carriers);
        batchSerial++;
        outputs.add(result);
        inputs.clear();
        fluid = "";
        fluidAmount = 0;
        changed();
    }

    @Override public void tick() {
        if (delivering() || !plugin.isEnabled()) return;
        renderContents();
        if (brew.open || brew.quality >= maxQuality() || brew.quality == 0 && fluidAmount != capacity()) return;
        if (clockSaved) {
            clockSaved = false;
            blockEntity.world.blockEntityChanged(blockEntity.pos);
        }
        if (!brew.tickLoaded(blockEntity.pos.hashCode())) return;
        if (brew.quality > 0) {
            if (brew.check()) changed();
        } else startBatch();
    }

    public Set<String> carriers() {
        if (brew.quality == 0 || outputs.isEmpty()) return Set.of();
        if (!batchCarriers.isEmpty()) return batchCarriers;
        if (FAILED_BATCH.equals(recipeId)) return Set.of("kaleidoscope_tavern:empty_bottle");
        BarrelRecipe recipe = tavern().barrelRecipes().get(recipeId);
        return recipe == null || !outputId().equals(recipe.result()) ? Set.of() : recipe.carriers();
    }
    public boolean hasTapOutput() {
        return !delivering() && sourceOwned() && brew.quality > 0 && !outputs.isEmpty();
    }
    public Serving offerServing() {
        if (!hasTapOutput()) return null;
        if (net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading() || carriers().isEmpty()) return null;
        String id = outputId();
        ItemStack result = Items.create(id, 1);
        if (result == null || result.isEmpty() || !id.equals(Items.id(result))) return null;
        if (DrinkData.bottled(tavern(),id)) {
            DrinkData.quality(result, brew.quality);
            DrinkData.origin(result, brew.origin);
        }
        return new Serving(batchSerial, brew.quality, outputs.getFirst().getAmount(), result);
    }
    public boolean validServing(Serving serving) {
        return !delivering() && sourceOwned() && brew.quality>0 && serving!=null && serving.remaining>0 && serving.batch==batchSerial && serving.quality==brew.quality && !outputs.isEmpty() && serving.remaining==outputs.getFirst().getAmount();
    }
    public boolean commitServing(Serving serving) {
        if (!validServing(serving)) return false;
        changed();
        outputs.getFirst().subtract(1);
        if (outputs.getFirst().isEmpty()) { outputs.clear(); recipeId = ""; batchCarriers = Set.of(); brew.reset(); inputs.clear(); fluid = ""; fluidAmount = 0; batchSerial++; }
        return true;
    }
    public ItemStack extractOne() {
        Serving serving = offerServing();
        return commitServing(serving) ? serving.item() : null;
    }
    @Override public void onRemove() {
        contentsElement.display.deactivate();
        BarrelBehavior behavior = blockEntity.blockState.behavior().getFirst(BarrelBehavior.class);
        if (behavior != null && BarrelBehavior.formed(blockEntity.blockState)) {
            behavior.removeOthers((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos, blockEntity.blockState, !suppressDrops);
        }
        if (suppressDrops) inputs.clear();
        outputs.clear(); // New outputs represent unbottled wine; breaking a barrel does not supply containers.
        super.onRemove(); fluid = ""; fluidAmount = 0; recipeId = ""; brew.reset();
    }
    @Override protected void saveProcess(CompoundTag data) {
        data.putInt("barrel_version", 2);
        clockSaved = true;
        data.putInt("brew_check_in", brew.ticksToCheck());
        if (!brew.origin.brewer().isEmpty()) data.putString("brewer_name", brew.origin.brewer());
        if (brew.origin.year() > 0) data.putInt("brew_year", brew.origin.year());
        if (!batchCarriers.isEmpty()) data.putString("brew_carriers", String.join("|", new TreeSet<>(batchCarriers)));
        if (fluidAmount > 0 || brew.quality > 0) {
            data.putInt("brew_capacity_mb", brew.rules.capacityMb());
            data.putInt("brew_max_quality", brew.rules.maxQuality());
            data.putInt("brew_interval", brew.rules.checkInterval());
        }
        data.putBoolean("open", brew.open); data.putInt("quality", brew.quality); data.putInt("brew_time", brew.remaining); data.putInt("unit_time", brew.unitTime);
        data.putString("fluid", fluid); data.putInt("fluid_amount", fluidAmount); data.putString("recipe_id", recipeId);
    }
    @Override protected void loadProcess(CompoundTag data) {
        batchSerial++;
        brew.open = data.getBoolean("open", true); brew.quality = Math.clamp(data.getInt("quality", 0), 0, 6);
        brew.unitTime = Math.clamp(data.getInt("unit_time", 2400), 1, Integer.MAX_VALUE / 6); brew.remaining = Math.max(-1, data.getInt("brew_time", -1));
        fluid = data.getString("fluid", ""); fluidAmount = data.getInt("fluid_amount", 0); recipeId = data.getString("recipe_id", "");
        brew.rules = new BrewingSettings.Barrel(data.getInt("brew_capacity_mb", CAPACITY),
                data.getInt("brew_max_quality", 6), data.getInt("brew_interval", BarrelFermentation.INTERVAL));
        brew.restoreClock(data.getInt("brew_check_in", 0));
        clockSaved = true;
        String carriers = data.getString("brew_carriers", "");
        batchCarriers = carriers.isBlank() ? Set.of() : Set.copyOf(Arrays.asList(carriers.split("[|]")));
        if (!brew.open) brew.origin = new com.dirges.kaleidoscope.tavern.mixology.BrewOrigin(data.getString("brewer_name", ""),
                brew.quality > 0 ? data.getInt("brew_year", 0) : 0);
        if (fluidAmount < 0 || fluidAmount > brew.rules.capacityMb() || fluidAmount > 0 && fluid.isBlank()) throw new IllegalArgumentException("Invalid saved barrel fluid");
        if ((inputs.size() > 4 || inputs.stream().anyMatch(item -> item.getAmount() > Math.min(16, item.getMaxStackSize())))) throw new IllegalArgumentException("Invalid saved barrel ingredients");
        if ((pending != null || outputs.size() > 1 || outputs.stream().anyMatch(item -> item.getAmount() > 16)
                || (brew.quality > 0) != !outputs.isEmpty())) throw new IllegalArgumentException("Invalid saved barrel batch");
    }

    @Override public String preview(Player viewer, Output out) {
        if (!sourceOwned() || !BarrelBehavior.formed(blockEntity.blockState)) return "";
        if (quality() > 0) {
            int quality = quality(), max = maxQuality();
            String status = quality >= max ? "已达最高品质" : "下一级 " + DrinkTooltipText.duration(Math.max(0,remainingTicks()));
            long stage = (long) brew.unitTime * quality;
            int progress = quality >= max ? 100 : Output.percent(stage - Math.max(0, remainingTicks()), stage);
            out.detail(org.bukkit.Material.CLOCK, status, progress);
            outputs.forEach(out::item);
            return "酒桶  Lv." + quality + " / " + max;
        }
        out.detail(org.bukkit.Material.BUCKET, fluidAmount + "/" + capacity() + " mB",
                Output.percent(fluidAmount, capacity()));
        if (fluidAmount > 0) out.detail(org.bukkit.Material.GLASS_BOTTLE, liquidName(fluid), -1);
        inputs.forEach(out::item);
        return isOpen() ? "酒桶 · 开盖" : "酒桶 · 关盖";
    }

    static String liquidName(String key) {
        return switch (key) {
            case "minecraft:water" -> "水";
            case "minecraft:lava" -> "岩浆";
            case "kaleidoscope_tavern:grape_juice" -> "葡萄汁";
            case "kaleidoscope_tavern:ice_grape_juice" -> "冰葡萄汁";
            case "kaleidoscope_tavern:gold_grape_juice" -> "金葡萄汁";
            case "kaleidoscope_tavern:green_grape_juice" -> "青葡萄汁";
            case "kaleidoscope_tavern:sweet_berries_juice" -> "甜浆果汁";
            case "kaleidoscope_tavern:glow_berries_juice" -> "发光浆果汁";
            case "kaleidoscope_grilling:canola_oil" -> "菜籽油";
            case "kaleidoscope_grilling:secret_chili_oil" -> "秘制辣椒油";
            case "kaleidoscope_grilling:premium_chili_oil" -> "高级辣椒油";
            case "kaleidoscope_nether:crimson_juice" -> "绯红果汁";
            case "kaleidoscope_nether:warped_juice" -> "诡异果汁";
            default -> key.substring(key.indexOf(':') + 1).replace('_', ' ');
        };
    }
}
