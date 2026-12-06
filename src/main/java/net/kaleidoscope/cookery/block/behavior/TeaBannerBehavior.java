package net.kaleidoscope.cookery.block.behavior;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.kaleidoscope.cookery.block.entity.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.block.entity.render.ItemDisplaySet;
import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorFactory;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Material;
import org.joml.Quaternionf;

public final class TeaBannerBehavior extends FurnitureBehaviorTemplate {
    public static final FurnitureBehaviorFactory<TeaBannerBehavior> FACTORY = TeaBannerBehavior::new;
    private static final String DATA = "kaleidoscopecookery:tea_banner";
    private static final Key SHEARS = Key.of("minecraft:shears");
    private static final String PATTERN_SUFFIX = "_banner_pattern";
    private static final List<String> DEFAULT_PATTERNS = List.of("creeper", "skull", "flower", "mojang", "globe", "piglin");
    private final Set<String> patterns;

    private TeaBannerBehavior(FurnitureDefinition furniture, ConfigSection config) {
        super(furniture);
        var configured = config.getStringList("patterns");
        patterns = Set.copyOf(config.get("patterns") != null ? configured : DEFAULT_PATTERNS);
    }

    @Override
    public FurnitureController createController(Furniture furniture) {
        return new Banner(furniture);
    }

    private final class Banner extends FurnitureController implements FurnitureElement {
        private final ItemDisplaySet displays = new ItemDisplaySet(2);
        private String color = "red";
        private String pattern = "";

        Banner(Furniture furniture) {
            super(furniture);
        }

        @Override
        public InteractionResult useOnFurniture(FurnitureHitBox hitbox, InteractEntityContext context) {
            Player player = context.getPlayer();
            if (context.getHand() != InteractionHand.MAIN_HAND
                    || !InteractGuard.canInteract(player, furniture().position())) return InteractionResult.PASS;
            Item held = player.getItemInHand(context.getHand());
            if (held.isEmpty() || !held.id().namespace().equals("minecraft")) return InteractionResult.PASS;
            String name = held.id().value();
            if (name.endsWith("_dye")) {
                String next = name.substring(0, name.length() - 4);
                if (next.equals(color) || !validColor(next)) return InteractionResult.PASS;
                color = next;
                InventoryUtils.shrinkHeld(player, held, 1);
                play("minecraft:item.dye.use");
            } else if (name.endsWith(PATTERN_SUFFIX)) {
                String next = name.substring(0, name.length() - PATTERN_SUFFIX.length());
                if (next.equals(pattern) || !patterns.contains(next)) return InteractionResult.PASS;
                dropPattern();
                pattern = next;
                InventoryUtils.shrinkHeld(player, held, 1);
                play("minecraft:block.wool.place");
            } else if (held.id().equals(SHEARS) && !pattern.isEmpty()) {
                dropPattern();
                pattern = "";
                if (!player.canInstabuild()) held.hurtAndBreak(1, player, null);
                play("minecraft:entity.sheep.shear");
            } else {
                return InteractionResult.PASS;
            }
            furniture().setUnsaved();
            refresh();
            player.swingHand(context.getHand());
            return InteractionResult.SUCCESS_AND_CANCEL;
        }

        private void play(String sound) {
            var pos = furniture().position();
            pos.world().playSound(pos, Key.of(sound), 1f, 1f,
                    net.momirealms.craftengine.core.sound.SoundSource.BLOCK);
        }

        private void dropPattern() {
            if (pattern.isEmpty()) return;
            Item item = InventoryUtils.createOrEmpty(Key.of("minecraft:" + pattern + PATTERN_SUFFIX));
            if (!item.isEmpty()) furniture().position().world().dropItemNaturally(furniture().position(), item);
        }

        @Override
        public Item getItemToPickup(Player player, FurnitureHitBox hitbox) {
            Item item = InventoryUtils.createOrEmpty(furniture().config().id());
            if (!item.isEmpty()) item.setSparrowTag(appearance(), DATA);
            return item;
        }

        @Override
        public void preRemove(Player player) {
            if (player != null && player.canInstabuild()) return;
            var item = getItemToPickup(player, null);
            if (!item.isEmpty()) furniture().position().world().dropItemNaturally(furniture().position(), item);
        }

        @Override
        public void loadCustomDataFromItem(Item item) {
            if (item.getSparrowTag(DATA) instanceof CompoundTag data) loadAppearance(data);
        }

        @Override
        public void saveCustomData(CompoundTag tag) {
            tag.put(DATA, appearance());
        }

        @Override
        public void loadCustomData(CompoundTag tag) {
            var data = tag.getCompound(DATA);
            if (data != null) loadAppearance(data);
        }

        private CompoundTag appearance() {
            var data = new CompoundTag();
            data.putString("color", color);
            data.putString("pattern", pattern);
            return data;
        }

        private void loadAppearance(CompoundTag data) {
            String dye = data.getString("color", "red");
            color = validColor(dye) ? dye : "red";
            String design = data.getString("pattern", "");
            pattern = patterns.contains(design) ? design : "";
        }

        @Override public void onLoad() { refresh(); }
        @Override public void onPlace(Player player) { refresh(); }
        @Override public void gatherElements(Consumer<FurnitureElement> consumer) { consumer.accept(this); }
        @Override public void gatherInteractableEntityId(java.util.function.IntConsumer consumer) {}
        @Override public void show(Player player) { displays.show(player); }
        @Override public void hide(Player player) { displays.hide(player); }
        @Override public void update(Player player) { displays.update(player); }

        private void refresh() {
            boolean wall = furniture().currentVariant().name().equals("wall");
            boolean plain = color.equals("red") && pattern.isEmpty();
            String body = plain ? "tea_banner" : "tea_banner_" + color;
            render(0, body, wall, 0, 2f);
            if (pattern.isEmpty()) displays.clear(1);
            else render(1, "tea_banner_pattern_" + pattern, wall, .06f, .7f);
            furniture().trackedBy().forEach(this::update);
        }

        private void render(int slot, String model, boolean wall, float depth, float scale) {
            Item item = InventoryUtils.createOrEmpty(Key.of("show:" + model));
            if (item.isEmpty()) {
                displays.clear(slot);
                return;
            }
            WorldPosition base = furniture().position();
            var pos = furniture().getRelativePosition(new org.joml.Vector3f(0, wall ? .5f : 1.25f, depth));
            var anchor = new WorldPosition(base.world(), pos.x, pos.y, pos.z);
            displays.setPackets(slot,
                    ItemDisplayPackets.at(anchor).spawn(displays.id(slot), displays.uuid(slot)),
                    ItemDisplayPackets.builder().item(item).scale(scale)
                            .leftRotation(new Quaternionf().rotateY((float) -Math.toRadians(base.yRot())))
                            .itemTransform((byte) 0).meta(displays.id(slot)));
        }
    }

    private static boolean validColor(String color) {
        Material item = Material.matchMaterial(color + "_banner");
        return item != null && item.isItem();
    }
}
