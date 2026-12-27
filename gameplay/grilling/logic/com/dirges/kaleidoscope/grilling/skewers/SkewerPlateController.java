package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class SkewerPlateController extends WorkstationController {
    private final ItemDisplaySlots display;
    private ItemStack template;
    private boolean dirty = true, suppressDrops;
    private long generation = -1;
    public SkewerPlateController(BlockEntity entity, KaleidoscopeGrillingPlugin plugin) { super(entity, plugin, "skewer_plate"); display = new ItemDisplaySlots(plugin, entity.pos, 5); }
    private KaleidoscopeGrillingPlugin grilling() { return (KaleidoscopeGrillingPlugin) plugin; }
    private Location location() { return new Location((World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    @Override public void loadCustomDataFromItem(Item item) {
        ItemStack packed = SkewerPlateItemBehavior.prepared(blockEntity);
        if (packed == null) { var stack = (ItemStack) item.platformItem(); packed = SkewerPlateData.plate(stack) ? stack.asOne() : SkewerPlateData.create(List.of(stack.asOne()), grilling()); }
        if (packed == null) throw new IllegalStateException("Skewer plate item unavailable");
        inputs.clear(); inputs.addAll(SkewerPlateData.read(packed, grilling())); template = SkewerPlateData.template(packed); changed();
    }
    @Override protected net.kaleidoscope.lib.api.protection.ProtectionService.Action accessAction() {
        return net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER;
    }
    private boolean owned(){return sourceOwned()&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    @Override public void interact(Player player){interact(player,EquipmentSlot.HAND);}
    public boolean interact(Player player, EquipmentSlot hand) {
        if(delivering()||!owned()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=location().getWorld()||hand!=EquipmentSlot.HAND&&hand!=EquipmentSlot.OFF_HAND)return false;
        Location origin=location();ItemStack held = player.getInventory().getItem(hand).clone();var before=copyItems(inputs);ItemStack previous=template==null?null:template.clone();
        java.util.function.BooleanSupplier same=()->owned()&&before.equals(inputs)&&Objects.equals(previous,template);
        if (held.isEmpty()) {
            if (hand != EquipmentSlot.HAND) return false;
            if (inputs.isEmpty() || !pickupAllowed(player)) return false;
            if(!replaceHand(player,hand,held,before.getLast(),same,()->{inputs.removeLast();return true;}))return true;
            if(Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin, Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM,org.bukkit.SoundCategory.BLOCKS, .8f, 1); return true;
        }
        if (!SkewerPlateData.skewer(held, grilling())) return true;
        if (player.isSneaking() && hand != EquipmentSlot.HAND) return false;
        if (inputs.size() >= SkewerPlateModel.CAPACITY) return true;
        List<ItemStack> next = new ArrayList<>(inputs); next.add(held.asOne());
        ItemStack prepared = template == null ? SkewerPlateData.create(next, grilling()) : SkewerPlateData.write(template, next, grilling());
        if (prepared == null) return true;
        ItemStack nextTemplate=SkewerPlateData.template(prepared),added=held.asOne(),remaining=player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
        if(!replaceHand(player,hand,held,remaining,same,()->{template=nextTemplate;inputs.add(added);return true;}))return true;
        if(Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin, Sound.ENTITY_ITEM_FRAME_ADD_ITEM,org.bukkit.SoundCategory.BLOCKS, .8f, 1); return true;
    }
    @Override public boolean insert(ItemStack item) { return false; }
    @Override public boolean begin() { return false; }
    @Override protected void processChanged() { dirty = true; }
    @Override public void preBlockStateChange(net.momirealms.craftengine.core.block.ImmutableBlockState state) { dirty = true; }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(display); }
    @Override public void onLoad() {
        if (inputs.size() > 5 || inputs.stream().anyMatch(item -> item.getAmount() != 1 || !SkewerPlateData.skewer(item, grilling()))) throw new IllegalArgumentException("Invalid plate inventory");
        display.activate(); dirty = true; render();
    }
    @Override public void onUnload() { display.deactivate(); }
    @Override public void tick() { if(delivering()||!dirty&&generation==grilling().contentGeneration())return;if(owned())render(); }
    private void render() {
        if ((!dirty && generation == grilling().contentGeneration()) || blockEntity.world == null) return;
        var facing = blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing"), Direction.SOUTH);
        float yaw = switch (facing) { case WEST -> -90; case NORTH -> -180; case EAST -> -270; default -> 0; };
        Quaternionf root = new Quaternionf().rotateY((float) Math.toRadians(yaw));
        List<ItemDisplaySlots.Draw> frame = new ArrayList<>();
        var slots = SkewerPlateModel.slots(inputs.size());
        for (int index = 0; index < inputs.size(); index++) {
            var slot = slots[index];
            var translation = new Vector3f(slot[0] / 16 - .5f, slot[1] / 16 - .5f, slot[2] / 16 - .5f).rotate(root);
            var rotation = new Quaternionf(root).rotateY((float) Math.toRadians(slot[3])).rotateZ((float) Math.PI).rotateX((float) Math.PI / 2);
            var model = grilling().skewerVisuals().display(inputs.get(index));
            if (model != null) frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(model, new Vector3f(.8f), rotation, (byte) 8, -1), translation));
        }
        display.publish(frame); dirty = false; generation = grilling().contentGeneration();
    }
    public void suppressDrops(boolean value) { suppressDrops = value; }
    @Override public void onRemove() {
        display.deactivate();
        if (inputs.isEmpty()) return;
        if (blockEntity.world == null || suppressDrops || !Boolean.TRUE.equals(location().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))) {
            inputs.clear();
            return;
        }
        ItemStack packed = template == null ? SkewerPlateData.create(inputs, grilling()) : SkewerPlateData.write(template, inputs, grilling());
        var drops = packed == null ? List.copyOf(inputs) : List.of(packed);
        inputs.clear();
        var origin = location().add(.5, .5, .5);
        for (var item : drops) origin.getWorld().dropItem(origin, item);
    }
    @Override protected void saveProcess(CompoundTag data) { if (template != null) data.putString("plate_template", Base64.getEncoder().encodeToString(template.serializeAsBytes())); }
    @Override protected void loadProcess(CompoundTag data) {
        if (data.containsKey("plate_template")) {
            template = ItemStack.deserializeBytes(Base64.getDecoder().decode(data.getString("plate_template")));
            if (!SkewerPlateData.plate(template) || template.getAmount() != 1) throw new IllegalArgumentException("Invalid plate template");
            com.dirges.kaleidoscope.runtime.item.component.Components.unset(template,DataComponentTypes.CONTAINER);
        }
    }
}
