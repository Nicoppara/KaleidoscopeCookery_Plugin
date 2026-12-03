package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.hint.HintService;
import net.kaleidoscope.cookery.item.ItemDrops;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.kaleidoscope.cookery.recipe.RecipeStation;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.world.HeatSource;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import net.momirealms.craftengine.libraries.nbt.Tag;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

final class PotController extends BlockEntityController implements RecipeStation {
    static final int MAX_INGREDIENTS = CookingRecipe.MAX_PORTIONS;
    private static final String DATA_KEY = "kaleidoscopecookery:cooking_pot";
    private static final Key AIR = Key.of("minecraft:air");
    private static final Key OIL = Key.of("kaleidoscopecookery:oil");
    private static final Key SHOVEL = Key.of("kaleidoscopecookery:kitchen_shovel_no_oil");
    private static final Key OILED_SHOVEL = Key.of("kaleidoscopecookery:kitchen_shovel_has_oil");
    private static final Key CHARCOAL = Key.of("minecraft:charcoal");

    private final Plugin plugin;
    private final CookeryMessages messages;
    private final WokRecipes rules;
    private final PotElement element;
    private final Object belowPos;
    private final SleepingBlockEntityTicker<PotController> ticker =
            new SleepingBlockEntityTicker<>((world, pos, state, controller) -> controller.tick());
    private final List<Item> ingredients = new ArrayList<>(MAX_INGREDIENTS);
    private PotStage stage = PotStage.IDLE;
    private Item result = Item.empty();
    private ListTag ingredientTags;
    private CompoundTag resultTag;
    private Key carrier = AIR;
    private boolean oiled;
    private boolean heated;
    private int stirs;
    // 备料次数按当前配置累计，开炒后另存本批锁定的次数
    private int ingredientStirs;
    private int requiredStirs;
    private CookingRecipe.Dish recipe;
    private CookingRecipe selected;
    private int[] selectedCounts;
    private final Map<Key, Integer> quantities = new HashMap<>();
    private int selectionRevision;
    private int stirringTicks;
    private int currentTick;
    private int heatCheckTicks;
    private int lastAction;
    private boolean hasAction;
    private long seed = ThreadLocalRandom.current().nextLong();
    private Player cook;

    PotController(BlockEntity entity, Plugin plugin, CookeryMessages messages, HintService hints,
                  WokRecipes rules, Property<Boolean> oilProperty) {
        super(entity);
        this.plugin = plugin;
        this.messages = messages;
        this.rules = rules;
        this.oiled = entity.blockState.get(oilProperty);
        this.belowPos = HeatSource.belowPosition(entity.pos);
        this.element = new PotElement(this, new WorldPosition(null,
                entity.pos.x() + 0.5, entity.pos.y() + 0.1, entity.pos.z() + 0.5), hints.create(this));
        ticker.sleep();
    }

    boolean interact(Player player, Item main) {
        Item off = player.getItemInHand(InteractionHand.OFF_HAND);
        Key mainId = main.isEmpty() ? AIR : main.id();
        Key offId = off.isEmpty() ? AIR : off.id();
        boolean offTool = isTool(offId);
        Key tool = offTool ? offId : mainId;
        InteractionHand hand = offTool ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Item held = offTool ? off : main;
        int effort = rules.effort(mainId);
        boolean finished = stage == PotStage.DONE || stage == PotStage.BURNT;
        boolean serving = finished && carrier.equals(mainId);
        if (!isTool(tool) && !serving && !main.isEmpty() && effort == 0) {
            return false;
        }

        // 方块实体持有冷却，两个玩家点同一口锅也只结算一次
        int tick = Bukkit.getCurrentTick();
        if (stirringTicks > 0 || (hasAction && tick - lastAction < rules.delay())) {
            return true;
        }
        if (serving) {
            serve(player, main);
            return true;
        }
        if (finished) {
            if (carrier.equals(AIR)) {
                tell(player, "ready");
            } else {
                messages.carrier(player, "need-carrier", carrier);
            }
            return true;
        }
        if (tool.equals(OIL) || tool.equals(OILED_SHOVEL)) {
            return addOil(player, hand, held, tool);
        }
        if (tool.equals(SHOVEL) && !ingredients.isEmpty()) {
            return stir(player, hand, held);
        }
        if (main.isEmpty() && !ingredients.isEmpty()) {
            resumePreparation();
            ingredientTags = null;
            Item extracted = ingredients.removeLast();
            Key id = extracted.id();
            ingredientStirs -= rules.effort(id);
            adjustSelectedCount(id, -1);
            int remaining = quantities.get(id) - 1;
            if (remaining == 0) {
                quantities.remove(id);
            } else {
                quantities.put(id, remaining);
            }
            player.giveItem(extracted, false);
            syncDisplay();
            action(player, InteractionHand.MAIN_HAND, WokSound.ITEM);
            return true;
        }
        if (effort == 0) {
            return false;
        }
        int slot = selected == null ? -1 : selected.slot(mainId);
        if (selected != null && (slot < 0 || selectedCounts[slot] >= selected.ingredients().get(slot).amount())) {
            tell(player, "ingredient-not-needed");
            return true;
        }
        if (ingredients.size() < MAX_INGREDIENTS) {
            resumePreparation();
            ingredientTags = null;
            ingredients.add(main.copyWithCount(1));
            quantities.merge(mainId, 1, Integer::sum);
            if (slot >= 0) {
                selectedCounts[slot]++;
            }
            ingredientStirs += effort;
            takeOne(player, InteractionHand.MAIN_HAND, main);
            syncDisplay();
            action(player, InteractionHand.MAIN_HAND, WokSound.ITEM);
        }
        return true;
    }

    private boolean addOil(Player player, InteractionHand hand, Item held, Key tool) {
        if (oiled) {
            return true;
        }
        if (!hasHeat()) {
            tell(player, "need-heat");
            return true;
        }
        if (tool.equals(OILED_SHOVEL)) {
            player.setItemInHand(hand, held.transmuteCopy(SHOVEL));
        } else {
            takeOne(player, hand, held);
        }
        setOil(true);
        changed();
        action(player, hand, WokSound.STIR);
        return true;
    }

    private boolean stir(Player player, InteractionHand hand, Item shovel) {
        if (!hasHeat()) {
            tell(player, "need-heat");
            return true;
        }
        if (!oiled) {
            tell(player, "need-oil");
            return true;
        }
        if (stage == PotStage.IDLE) {
            if (selected == null) {
                recipe = rules.match(quantities, ingredients.size());
                if (recipe == null) {
                    recipe = rules.failed();
                }
            } else {
                if (!selectedComplete()) {
                    tell(player, "ingredient-missing");
                    return true;
                }
                recipe = selected.dish();
            }
            requiredStirs = ingredientStirs;
            selectionRevision++;
            stage = PotStage.COOKING;
            refreshHints();
        }
        stirs++;
        stirringTicks = PotElement.STIR_TICKS;
        ticker.wakeUp();
        cook = player;
        changed();
        element.startStirAnimation();
        if (rules.damageChance() > 0 && !player.canInstabuild() &&
                ThreadLocalRandom.current().nextDouble() < rules.damageChance()) {
            shovel.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
        }
        markAction();
        player.swingHand(hand);
        return true;
    }

    private void serve(Player player, Item main) {
        if (!carrier.equals(AIR)) {
            takeOne(player, InteractionHand.MAIN_HAND, main);
        }
        player.giveItem(result.copyWithCount(1), false);
        if (result.count() <= 1) {
            reset();
        } else {
            result.count(result.count() - 1);
            resultTag = null;
            changed();
        }
        action(player, InteractionHand.MAIN_HAND, WokSound.ITEM);
    }

    private static void takeOne(Player player, InteractionHand hand, Item item) {
        if (player.canInstabuild()) {
            return;
        }
        if (item.count() == 1) {
            player.setItemInHand(hand, Item.empty());
        } else {
            item.shrink(1);
        }
    }

    private void action(Player player, InteractionHand hand, WokSound sound) {
        markAction();
        player.swingHand(hand);
        sound.play(blockEntity);
    }

    private void markAction() {
        lastAction = Bukkit.getCurrentTick();
        hasAction = true;
    }

    private static boolean isTool(Key id) {
        return id.equals(OIL) || id.equals(SHOVEL) || id.equals(OILED_SHOVEL);
    }

    private void tick() {
        if (!plugin.isEnabled() || stage == PotStage.IDLE) {
            return;
        }
        if (stage == PotStage.COOKING) {
            if (stirringTicks > 0) {
                if (--stirringTicks == 0) {
                    if (stirs >= requiredStirs) {
                        finish();
                    } else {
                        ticker.sleep();
                    }
                    cook = null;
                    changed();
                } else {
                    element.advanceStirAnimation(stirringTicks);
                }
            }
            return;
        }
        if (heatCheckTicks-- <= 0) {
            heated = hasHeat();
            heatCheckTicks = 19;
        }
        if (!heated || currentTick <= 0) {
            return;
        }
        if (--currentTick == 0) {
            if (stage == PotStage.DONE) {
                if (!setDish(rules.burnt(), PotStage.BURNT, rules.burnTicks())) {
                    currentTick = 20;
                }
            } else {
                drop(Item.byId(CHARCOAL));
                reset();
            }
        } else if (stage == PotStage.BURNT && currentTick % 26 == 0) {
            int brightness = PotElement.burntBrightness(currentTick, rules.burnTicks());
            element.updateBurntBrightness(brightness);
        }
        changed();
    }

    private void finish() {
        if (!setDish(recipe, PotStage.DONE, rules.serveTicks())) {
            stage = PotStage.IDLE;
            stirs = 0;
            ticker.sleep();
            refreshHints();
            if (cook != null) {
                tell(cook, "unavailable");
            }
            return;
        }
        recipe = null;
        if (cook != null) {
            tell(cook, "ready");
        }
    }

    private boolean setDish(CookingRecipe.Dish dish, PotStage next, int ticks) {
        Item built = Item.byId(dish.item());
        if (built == null || built.isEmpty()) {
            plugin.getLogger().warning("Cannot build wok item " + dish.item() + " at " + blockEntity.pos);
            return false;
        }
        built.count(result.isEmpty() ? 1 : result.count());
        setResult(built);
        carrier = dish.carrier();
        stage = next;
        currentTick = ticks;
        heatCheckTicks = 0;
        setOil(false);
        syncDisplay();
        return true;
    }

    private void resumePreparation() {
        if (stage == PotStage.COOKING) {
            stage = PotStage.IDLE;
            stirs = 0;
            requiredStirs = 0;
            recipe = null;
            cook = null;
            selectionRevision++;
            ticker.sleep();
        }
    }

    private void reset() {
        ingredientTags = null;
        ingredients.clear();
        quantities.clear();
        if (selectedCounts != null) {
            Arrays.fill(selectedCounts, 0);
        }
        setResult(Item.empty());
        carrier = AIR;
        stage = PotStage.IDLE;
        stirs = 0;
        ingredientStirs = 0;
        requiredStirs = 0;
        recipe = null;
        currentTick = 0;
        ticker.sleep();
        syncDisplay();
    }

    private void setOil(boolean value) {
        if (oiled == value) {
            return;
        }
        oiled = value;
        element.refreshPan();
    }

    private void syncDisplay() {
        element.refreshPackets();
        element.refreshHints();
        TrackedPlayers.forEach(blockEntity, element::update);
        changed();
    }

    private void refreshHints() {
        if (element.refreshHints()) {
            TrackedPlayers.forEach(blockEntity, element::updateHints);
        }
    }

    @Override
    public CookingRecipe selectedRecipe() {
        return selected;
    }

    // 排队的菜单点击必须仍指向当前加载的同一口锅
    @Override
    public String menuBlockReason(org.bukkit.entity.Player viewer) {
        String blocked = RecipeStation.super.menuBlockReason(viewer);
        if (blocked != null) {
            return blocked;
        }
        if (stirringTicks > 0) {
            return "menu-busy";
        }
        return stage == PotStage.DONE || stage == PotStage.BURNT ? "menu-finished" : null;
    }

    @Override
    public int selectionRevision() {
        return selectionRevision;
    }

    @Override
    public boolean choose(org.bukkit.entity.Player viewer, int revision, CookingRecipe next) {
        if (selectionRevision != revision || menuBlockReason(viewer) != null) {
            return false;
        }
        if (selected == next) {
            return true;
        }
        resumePreparation();
        selected = next;
        selectedCounts = next == null ? null : new int[next.ingredients().size()];
        selectionRevision++;
        if (next != null) {
            quantities.clear();
            ingredientStirs = 0;
            var iterator = ingredients.iterator();
            while (iterator.hasNext()) {
                Item item = iterator.next();
                Key id = item.id();
                int slot = next.slot(id);
                if (slot < 0 || selectedCounts[slot] >= next.ingredients().get(slot).amount()) {
                    ingredientTags = null;
                    iterator.remove();
                    drop(item);
                } else {
                    quantities.merge(id, 1, Integer::sum);
                    selectedCounts[slot]++;
                    ingredientStirs += rules.effort(id);
                }
            }
        }
        syncDisplay();
        return true;
    }

    @Override
    public CookingRecipe hintRecipe() {
        return stage == PotStage.IDLE ? selected : null;
    }

    @Override
    public double hintRearOffset() {
        return .44;
    }

    @Override
    public int selectedCount(int slot) {
        return selectedCounts[slot];
    }

    @Override
    public Key latestIngredientIn(int slot) {
        for (int i = ingredients.size() - 1; i >= 0; i--) {
            Key item = ingredients.get(i).id();
            if (selected.slot(item) == slot) {
                return item;
            }
        }
        return selected.ingredients().get(slot).accepts().getFirst();
    }

    private boolean selectedComplete() {
        if (selected.portions() != ingredients.size()) {
            return false;
        }
        for (int slot = 0; slot < selectedCounts.length; slot++) {
            if (selectedCounts[slot] != selected.ingredients().get(slot).amount()) {
                return false;
            }
        }
        return true;
    }

    private void adjustSelectedCount(Key item, int delta) {
        if (selected != null) {
            int slot = selected.slot(item);
            if (slot >= 0) {
                selectedCounts[slot] += delta;
            }
        }
    }

    private void changed() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    private boolean hasHeat() {
        return HeatSource.isHot(blockEntity.world.world(), belowPos);
    }

    private void tell(Player player, String key) {
        messages.actionBar((org.bukkit.entity.Player) player.platformPlayer(), key);
    }

    private void drop(Item item) {
        if (item != null && !item.isEmpty()) {
            var pos = blockEntity.pos;
            ItemDrops.spawn(blockEntity.world.world().minecraftWorld(),
                    pos.x() + .5, pos.y() + .5, pos.z() + .5, item);
        }
    }

    @Override
    public Location location() {
        return new Location((World) blockEntity.world.world().platformWorld(),
                blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z());
    }

    int animChunkRadius() { return rules.animationRadius(); }
    PotStage stage() { return stage; }
    int currentTick() { return currentTick; }
    int burntToCharcoalTime() { return rules.burnTicks(); }
    long seed() { return seed; }
    boolean oiled() { return oiled; }

    List<Item> displayItems() {
        return result.isEmpty() ? ingredients : List.of(result);
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        consumer.accept(element);
    }

    @Override
    public void onUnload() {
        element.deactivate();
        cook = null;
        super.onUnload();
    }

    @Override
    public void onRemove() {
        element.deactivate();
        if (result.isEmpty()) {
            ingredients.forEach(this::drop);
        } else {
            drop(result);
        }
        ingredientTags = null;
        ingredients.clear();
        setResult(Item.empty());
        super.onRemove();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt("data_version", VersionHelper.WORLD_VERSION);
        data.putBoolean("has_oil", oiled);
        data.putLong("seed", seed);
        data.putInt("stir_fry_count", stirs);
        data.putInt("stir_animation_ticks", stirringTicks);
        data.putInt("cooking_status", stage.saveId);
        data.putInt("current_tick", currentTick);
        data.put("ingredients", ingredientTags());
        ListTag storedResults = new ListTag();
        if (!result.isEmpty()) {
            if (resultTag == null) resultTag = result.toNBT();
            storedResults.add(resultTag);
        }
        data.put("results", storedResults);
        if (recipe != null && stage == PotStage.COOKING) {
            data.putString("recipe_result", recipe.item().asString());
            data.putString("recipe_carrier", recipe.carrier().asString());
            data.putInt("required_stirs", requiredStirs);
        }
        data.putString("carrier", carrier.asString());
        if (selected != null) {
            data.putString("selected_recipe", selected.id());
        }
        tag.put(DATA_KEY, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        CompoundTag data = tag.getCompound(DATA_KEY);
        if (data == null) {
            return;
        }
        int version = data.getInt("data_version", Config.itemDataFixerUpperFallbackVersion());
        ingredientTags = null;
        ingredients.clear();
        quantities.clear();
        selected = rules.catalog().get(data.getString("selected_recipe", ""));
        selectedCounts = selected == null ? null : new int[selected.ingredients().size()];
        ingredientStirs = 0;
        requiredStirs = 0;
        recipe = null;
        ListTag storedIngredients = data.getList("ingredients");
        if (storedIngredients != null) {
            for (Tag tagItem : storedIngredients) {
                Item item = readItem(tagItem, version);
                if (!item.isEmpty()) {
                    ingredients.add(item);
                    Key id = item.id();
                    quantities.merge(id, 1, Integer::sum);
                    adjustSelectedCount(id, 1);
                    ingredientStirs += rules.effort(id);
                }
            }
        }
        ListTag storedResults = data.getList("results");
        setResult(storedResults == null || storedResults.isEmpty()
                ? Item.empty() : readItem(storedResults.iterator().next(), version));
        carrier = Key.of(data.getString("carrier", AIR.asString()));
        oiled = data.getBoolean("has_oil", oiled);
        seed = data.getLong("seed", seed);
        stirs = data.getInt("stir_fry_count", 0);
        stage = PotStage.fromSaveId(data.getInt("cooking_status", 0));
        currentTick = data.getInt("current_tick", 0);
        stirringTicks = data.getInt("stir_animation_ticks", 0);
        if (stage == PotStage.COOKING) {
            String resultId = data.getString("recipe_result", null);
            recipe = resultId == null ? rules.match(quantities, ingredients.size()) : new CookingRecipe.Dish(
                    Key.of(resultId), Key.of(data.getString("recipe_carrier", AIR.asString())));
            if (recipe == null || (ingredientStirs == 0 && resultId == null)) {
                stage = PotStage.IDLE;
                stirs = 0;
                stirringTicks = 0;
            } else {
                requiredStirs = data.getInt("required_stirs", ingredientStirs);
                if (stirringTicks == 0 && stirs >= requiredStirs) {
                    stirringTicks = 1;
                }
            }
        }
        // 只在翻炒动画和出锅倒计时需要推进时进入 CE 的活跃 tick 列表
        if (stage == PotStage.DONE || stage == PotStage.BURNT || (stage == PotStage.COOKING && stirringTicks > 0)) {
            ticker.wakeUp();
        } else {
            ticker.sleep();
        }
        element.refreshPackets();
        element.refreshHints();
    }

    private void setResult(Item next) {
        result = next;
        resultTag = null;
    }

    private ListTag ingredientTags() {
        if (ingredientTags == null) {
            var encoded = new ListTag();
            for (Item ingredient : ingredients) encoded.add(ingredient.toNBT());
            ingredientTags = encoded;
        }
        return ingredientTags;
    }

    private static Item readItem(Tag tag, int version) {
        Object stack = ItemStackUtils.parseMinecraftItem(tag, version);
        return stack == null ? Item.empty() : ItemStackUtils.wrap(stack);
    }
}
