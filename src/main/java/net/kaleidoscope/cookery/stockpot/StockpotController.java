package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.hint.HintService;
import net.kaleidoscope.cookery.hint.IngredientHints;
import net.kaleidoscope.cookery.item.ItemDrops;
import net.kaleidoscope.cookery.menu.RecipeMenu;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.kaleidoscope.cookery.recipe.CookingRecipe.Dish;
import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.kaleidoscope.cookery.recipe.RecipeStation;
import net.kaleidoscope.cookery.render.CookeryEffect;
import net.kaleidoscope.cookery.render.IngredientTicker;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.world.HeatSource;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.ListTag;
import net.momirealms.craftengine.libraries.nbt.Tag;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Interaction;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class StockpotController extends BlockEntityController implements RecipeStation {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final Key BUCKET = Key.minecraft("bucket");
    private static final Key AIR = Key.minecraft("air");
    private static final String LID_OPEN = "stockpot_lid_open";
    private static final float BODY_TARGET_WIDTH = 1.02f;
    private static final float CLOSED_TARGET_HEIGHT = .64f;
    private static final float OPEN_TARGET_HEIGHT = .495f;
    private static final int HEAT_INTERVAL = 20;

    enum Liquid {
        WATER("water"), LAVA("lava");

        final String name;
        final Key bucket;
        final Key model;

        Liquid(String name) {
            this.name = name;
            bucket = Key.minecraft(name + "_bucket");
            model = Key.of("kaleidoscopecookery", "display/stockpot/" + name);
        }

        static Liquid fromBucket(Key key) {
            return WATER.bucket.equals(key) ? WATER : LAVA.bucket.equals(key) ? LAVA : null;
        }
    }

    private final Plugin plugin;
    private final CookeryMessages messages;
    private final RecipeMenu menu;
    private final StockpotRecipes rules;
    private final StockpotSurface surface;
    private final StockpotIngredients food;
    private final StockpotLid lid;
    private final IngredientHints hints;
    private final StockpotTargets targets;
    private final Property<Boolean> lidProperty;
    private final Object belowPos;
    private final SleepingBlockEntityTicker<StockpotController> ticker =
            new SleepingBlockEntityTicker<>((world, pos, state, controller) -> controller.tick());
    private final List<Item> ingredients = new ArrayList<>(CookingRecipe.MAX_PORTIONS);
    private final Map<Key, Integer> counts = new HashMap<>();
    private Liquid liquid;
    private Interaction bodyHit;
    private Interaction lidHit;
    private boolean closed;
    private CookingRecipe selected;
    private int selectionRevision;
    private int remaining;
    private Dish batchDish;
    private boolean simmering;
    private int untilHeatCheck;
    private int untilSimmerEffect;
    private boolean heated;
    private Item result = Item.empty();
    private ListTag ingredientTags;
    private CompoundTag resultTag;
    private Key carrier = AIR;

    StockpotController(BlockEntity entity, Plugin plugin, CookeryMessages messages, RecipeMenu menu,
                       HintService hintService, IngredientTicker ingredients, StockpotTargets targets,
                       StockpotRecipes rules, Property<Boolean> lidProperty, Direction facing) {
        super(entity);
        this.plugin = plugin;
        this.messages = messages;
        this.menu = menu;
        this.targets = targets;
        this.rules = rules;
        this.lidProperty = lidProperty;
        belowPos = HeatSource.belowPosition(entity.pos);
        surface = new StockpotSurface(entity);
        food = new StockpotIngredients(plugin, ingredients, entity, facing);
        lid = new StockpotLid(entity, facing);
        hints = hintService.create(this);
        closed = entity.blockState.get(lidProperty);
        lid.restore(closed);
        ticker.sleep();
    }

    void openMenu(org.bukkit.entity.Player player) {
        menu.open(player, this);
    }

    boolean useTarget(Player player, boolean hittingLid, @Nullable Item contextItem) {
        if (!blockEntity.isValid() || lid.moving() || surface.animating()) {
            return true;
        }
        if (!hittingLid && !closed) {
            // Interaction 实体入口没有方块交互上下文
            Item held = contextItem == null ? player.getItemInHand(HAND) : contextItem;
            Key id = held.isEmpty() ? AIR : held.id();
            if (!result.isEmpty()) {
                if (canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
                    if (carrier.equals(id)) {
                        serve(player, held);
                        return true;
                    } else if (id.equals(AIR)) {
                        messages.carrier(player, "stockpot-need-carrier", carrier);
                    }
                }
                return id.equals(AIR) || carrier.equals(id) || id.equals(BUCKET) || Liquid.fromBucket(id) != null;
            }
            Liquid filling = Liquid.fromBucket(id);
            if (filling != null || BUCKET.equals(id)) {
                if (canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
                    useBucket(player, held, filling);
                }
                return true;
            }
            if (rules.accepts(id) || id.equals(AIR) && !ingredients.isEmpty()) {
                if (canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
                    useIngredient(player, held, id);
                }
                return true;
            }
            return false;
        }
        if (canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
            closed = !closed;
            selectionRevision++;
            if (!closed) {
                simmering = false;
                food.reveal(ingredients);
                StockpotEffects.LID_OPEN.play(blockEntity);
            }
            removeLidTarget();
            lid.move(closed);
            refreshHints();
            changed();
            ticker.wakeUp();
            player.swingHand(HAND);
        }
        return true;
    }

    private void useBucket(Player player, Item held, Liquid filling) {
        boolean taking = filling == null;
        if (taking ? liquid == null : liquid != null) {
            return;
        }
        if (!taking && selected != null && !filling.bucket.equals(selected.liquid())) {
            tell(player, "stockpot-wrong-liquid");
            return;
        }
        if (!player.canInstabuild()) {
            Item replacement = Item.byId(taking ? liquid.bucket : BUCKET);
            if (held.count() == 1) {
                player.setItemInHand(HAND, replacement);
            } else {
                held.shrink(1);
                player.giveItem(replacement, false);
            }
        }
        CookeryEffect effect = taking ? liquid == Liquid.LAVA ? StockpotEffects.LAVA_OUT : StockpotEffects.WATER_OUT
                : filling == Liquid.LAVA ? StockpotEffects.LAVA_IN : StockpotEffects.WATER_IN;
        liquid = filling;
        resetBatch();
        updateSurface();
        effect.play(blockEntity);
        player.swingHand(HAND);
    }

    private void useIngredient(Player player, Item held, Key id) {
        if (held.isEmpty()) {
            ingredientTags = null;
            Item extracted = ingredients.removeLast();
            counts.compute(extracted.id(), (key, amount) -> amount == 1 ? null : amount - 1);
            player.giveItem(extracted, false);
            food.refresh(ingredients);
        } else {
            if (liquid == null) {
                tell(player, "stockpot-need-liquid");
                return;
            }
            int slot = selected == null ? -1 : selected.slot(id);
            if (ingredients.size() == CookingRecipe.MAX_PORTIONS || selected != null
                    && (slot < 0 || selectedCount(slot) >= selected.ingredients().get(slot).amount())) {
                tell(player, "ingredient-not-needed");
                return;
            }
            Item added = held.copyWithCount(1);
            int slotIndex = ingredients.size();
            ingredientTags = null;
            ingredients.add(added);
            counts.merge(id, 1, Integer::sum);
            food.add(slotIndex, added);
            ticker.wakeUp();
            if (!player.canInstabuild()) {
                held.shrink(1);
            }
        }
        resetBatch();
        refreshHints();
        changed();
        player.swingHand(HAND);
    }

    private void serve(Player player, Item held) {
        if (!held.isEmpty() && !player.canInstabuild()) {
            held.shrink(1);
        }
        Item served = result;
        setResult(Item.empty());
        carrier = AIR;
        liquid = null;
        player.giveItem(served, false);
        refreshHints();
        updateSurface();
        StockpotEffects.SERVE.play(blockEntity);
        player.swingHand(HAND);
    }

    private void updateSurface() {
        surface.change(liquid);
        food.setWet(liquid != null);
        changed();
        if (surface.animating()) {
            ticker.wakeUp();
        }
    }

    private void startSimmer() {
        if (liquid == null || ingredients.isEmpty() || !result.isEmpty()) {
            return;
        }
        if (batchDish == null) {
            CookingRecipe recipe = selected;
            if (recipe == null) {
                recipe = rules.match(liquid, counts, ingredients.size());
            } else if (!liquid.bucket.equals(recipe.liquid()) || !recipe.matches(counts, ingredients.size())) {
                return;
            }
            // 暂停保留本批已匹配的成品和容器，结算时才创建物品
            batchDish = recipe == null ? rules.failed() : recipe.dish();
            if (remaining <= 0) {
                remaining = recipe == null ? rules.failedTicks() : recipe.cookTicks();
            }
            changed();
        }
        simmering = true;
        untilHeatCheck = 0;
        untilSimmerEffect = 1;
        ticker.wakeUp();
    }

    private void resetBatch() {
        simmering = false;
        batchDish = null;
        remaining = 0;
    }

    private void tick() {
        if (surface.animating()) {
            surface.advance();
        }
        if (food.active() && food.advance()) {
            (liquid == Liquid.LAVA ? StockpotEffects.FOOD_LAVA : StockpotEffects.FOOD_WATER).play(blockEntity);
        }
        if (lid.advance()) {
            bodyHit.setInteractionHeight(bodyTargetHeight());
            if (closed) {
                food.conceal();
                StockpotEffects.LID_CLOSE.play(blockEntity);
                startSimmer();
            } else {
                addLidTarget();
                refreshHints();
            }
        }
        if (simmering) {
            tickSimmer();
        }
        if (!surface.animating() && !lid.moving() && !food.active() && !simmering) {
            ticker.sleep();
        }
    }

    private void tickSimmer() {
        if (untilHeatCheck-- == 0) {
            boolean wasHeated = heated;
            heated = HeatSource.isHot(blockEntity.world.world(), belowPos);
            untilHeatCheck = HEAT_INTERVAL - 1;
            if (heated || wasHeated) {
                changed();
            }
        }
        if (!heated) {
            return;
        }
        if (--remaining == 0) {
            Item cooked = Item.byId(batchDish.item());
            if (cooked == null || cooked.isEmpty()) {
                plugin.getLogger().warning("Cannot build stockpot item " + batchDish.item() + " at " + blockEntity.pos);
            } else {
                setResult(cooked);
                carrier = batchDish.carrier();
                ingredientTags = null;
                ingredients.clear();
                counts.clear();
                food.refresh(ingredients);
                surface.finish();
                StockpotEffects.READY.play(blockEntity);
            }
            resetBatch();
            changed();
        } else if (--untilSimmerEffect == 0) {
            untilSimmerEffect = 24;
            StockpotEffects.SIMMER.play(blockEntity);
        }
    }

    private void refreshHints() {
        if (hints.refresh()) {
            TrackedPlayers.forEach(blockEntity, hints::update);
        }
    }

    private boolean canInteract(org.bukkit.entity.Player player) {
        return BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, location());
    }

    private void tell(Player player, String key) {
        messages.actionBar((org.bukkit.entity.Player) player.platformPlayer(), key);
    }

    private void changed() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
    }

    @Override
    public Location location() {
        var pos = blockEntity.pos;
        return new Location((World) blockEntity.world.world().platformWorld(), pos.x(), pos.y(), pos.z());
    }

    @Override
    public String menuBlockReason(org.bukkit.entity.Player player) {
        String blocked = RecipeStation.super.menuBlockReason(player);
        if (blocked != null) {
            return blocked;
        }
        if (!result.isEmpty()) {
            return "menu-finished";
        }
        return lid.moving() || simmering ? "stockpot-menu-busy" : null;
    }

    @Override
    public boolean choose(org.bukkit.entity.Player player, int revision, CookingRecipe recipe) {
        if (selectionRevision != revision || menuBlockReason(player) != null) {
            return false;
        }
        if (selected == recipe) {
            return true;
        }
        selected = recipe;
        if (recipe != null) {
            counts.clear();
            int[] portions = new int[recipe.ingredients().size()];
            var iterator = ingredients.iterator();
            while (iterator.hasNext()) {
                Item item = iterator.next();
                Key id = item.id();
                int slot = recipe.slot(id);
                if (slot < 0 || portions[slot] >= recipe.ingredients().get(slot).amount()) {
                    ingredientTags = null;
                    iterator.remove();
                    drop(item);
                } else {
                    portions[slot]++;
                    counts.merge(id, 1, Integer::sum);
                }
            }
        }
        selectionRevision++;
        resetBatch();
        food.refresh(ingredients);
        refreshHints();
        if (closed) {
            startSimmer();
        }
        changed();
        return true;
    }

    @Override
    public CookingRecipe selectedRecipe() {
        return selected;
    }

    @Override
    public CookingRecipe hintRecipe() {
        return !closed && !lid.moving() && result.isEmpty() ? selected : null;
    }

    @Override
    public double hintRearOffset() {
        return .28;
    }

    @Override
    public int selectedCount(int slot) {
        var choices = selected.ingredients().get(slot).accepts();
        int count = 0;
        for (int i = 0; i < choices.size(); i++) {
            count += counts.getOrDefault(choices.get(i), 0);
        }
        return count;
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

    @Override
    public int selectionRevision() {
        return selectionRevision;
    }

    private void drop(Item item) {
        var pos = blockEntity.pos;
        ItemDrops.spawn(blockEntity.world.world().minecraftWorld(), pos.x() + .5, pos.y() + .55, pos.z() + .5, item);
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
    public void gatherElements(Consumer<BlockEntityElement> elements) {
        elements.accept(surface);
        elements.accept(lid);
        elements.accept(food);
        elements.accept(hints);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        food.setWet(liquid != null);
        bodyHit = targets.add(location().add(.5, 0, .5), this, false, BODY_TARGET_WIDTH, bodyTargetHeight());
        if (closed) {
            startSimmer();
        } else {
            lid.restoreOpen();
            food.reveal(ingredients);
            addLidTarget();
            refreshHints();
        }
    }

    private float bodyTargetHeight() {
        return closed ? CLOSED_TARGET_HEIGHT : OPEN_TARGET_HEIGHT;
    }

    private void addLidTarget() {
        lidHit = targets.add(lid.targetLocation(), this, true, lid.targetWidth(), lid.targetHeight());
    }

    private void removeLidTarget() {
        if (lidHit != null) {
            targets.remove(lidHit);
            lidHit = null;
        }
    }

    void removeTargets() {
        removeLidTarget();
        if (bodyHit != null) {
            targets.remove(bodyHit);
            bodyHit = null;
        }
    }

    @Override
    public void onUnload() {
        ticker.sleep();
        simmering = false;
        hints.deactivate();
        surface.deactivate();
        lid.restore(closed);
        food.conceal();
        removeTargets();
        super.onUnload();
    }

    @Override
    public void onRemove() {
        ticker.sleep();
        hints.deactivate();
        surface.deactivate();
        food.conceal();
        removeTargets();
        if (result.isEmpty()) {
            ingredients.forEach(this::drop);
        } else {
            drop(result);
        }
        super.onRemove();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        tag.putBoolean(LID_OPEN, !closed);
        tag.putInt("stockpot_data_version", VersionHelper.WORLD_VERSION);
        if (liquid != null) {
            tag.putString("stockpot_liquid", liquid.name);
        }
        if (selected != null) {
            tag.putString("stockpot_recipe", selected.id());
        }
        if (!ingredients.isEmpty()) {
            tag.put("stockpot_ingredients", ingredientTags());
            tag.putInt("stockpot_remaining", remaining);
            if (batchDish != null && remaining > 0) {
                tag.putString("stockpot_batch_item", batchDish.item().asString());
                tag.putString("stockpot_batch_carrier", batchDish.carrier().asString());
            }
        }
        if (!result.isEmpty()) {
            if (resultTag == null) resultTag = result.toNBT();
            tag.put("stockpot_result", resultTag);
            tag.putString("stockpot_carrier", carrier.asString());
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        // 旧档只记录开合与现有液体
        closed = !tag.getBoolean(LID_OPEN, !blockEntity.blockState.get(lidProperty));
        liquid = switch (tag.getString("stockpot_liquid", "")) {
            case "water" -> Liquid.WATER;
            case "lava" -> Liquid.LAVA;
            default -> null;
        };
        selected = rules.catalog().get(tag.getString("stockpot_recipe", ""));
        resetBatch();
        remaining = Math.max(0, tag.getInt("stockpot_remaining", 0));
        int version = tag.getInt("stockpot_data_version", Config.itemDataFixerUpperFallbackVersion());
        ListTag stored = tag.getList("stockpot_ingredients");
        ingredientTags = null;
        ingredients.clear();
        counts.clear();
        if (stored != null) {
            for (Tag ingredient : stored) {
                Item item = readItem(ingredient, version);
                if (!item.isEmpty()) {
                    ingredients.add(item);
                    counts.merge(item.id(), 1, Integer::sum);
                }
            }
        }
        Tag storedResult = tag.get("stockpot_result");
        setResult(storedResult == null ? Item.empty() : readItem(storedResult, version));
        carrier = Key.of(tag.getString("stockpot_carrier", AIR.asString()));
        if (remaining > 0 && liquid != null && !ingredients.isEmpty() && result.isEmpty()) {
            // 旧档只有剩余时间，恢复时按现有规则匹配一次
            String batchItem = tag.getString("stockpot_batch_item", null);
            if (batchItem != null) {
                batchDish = new Dish(Key.of(batchItem), Key.of(tag.getString("stockpot_batch_carrier", AIR.asString())));
            }
        } else {
            remaining = 0;
        }
        surface.restore(liquid, !result.isEmpty());
        lid.restore(closed);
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
