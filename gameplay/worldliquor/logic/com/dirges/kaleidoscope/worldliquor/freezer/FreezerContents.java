package com.dirges.kaleidoscope.worldliquor.freezer;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.joml.*;
import java.util.*;

public final class FreezerContents {
    public final ItemDisplaySlots display;
    private final BlockPos pos;
    private final FreezerDisplayLayout.Scatter[] layoutBySlot = new FreezerDisplayLayout.Scatter[4];
    private final Map<String,Item> surfaces = new HashMap<>();
    public FreezerContents(Plugin plugin, BlockPos pos) { display = new ItemDisplaySlots(plugin, pos, 6); this.pos=pos; }
    private Item surface(String texture, Direction facing) {
        String id = "show:kaleidoscope_tavern/world_liquor/freezer_surface/" + texture.replace(':','/') + "/" + facing.name().toLowerCase(Locale.ROOT);
        return surfaces.computeIfAbsent(id, value -> Item.byId(Key.of(value)));
    }
    public void invalidate() { surfaces.clear(); }
    public void rebuild(ItemStack[] inputs, String fluid, int amount, String texture, int count, int maximum, Direction facing) {
        List<ItemDisplaySlots.Draw> frame = new ArrayList<>(6);
        for (int slot=0; slot<4; slot++) {
            ItemStack stack = inputs[slot];
            if (stack.isEmpty()) { frame.add(null); continue; }
            Item item = ItemStackUtils.wrap(stack.asOne());
            boolean block = stack.getType().isBlock() || item.getBehavior().map(behavior -> behavior.getFirst(BlockItem.class) != null).orElse(false);
            if (layoutBySlot[slot] == null) layoutBySlot[slot] = FreezerDisplayLayout.scatter(pos, slot);
            var layout = layoutBySlot[slot].place(block, amount > 0, facing);
            Vector3f pos = new Vector3f(layout.x(),layout.y(),layout.z()).rotateY(layout.frameYaw());
            Quaternionf rotation = new Quaternionf().rotateY(layout.frameYaw()).rotateY(layout.itemYaw()).rotateX((float)java.lang.Math.PI/2);
            frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(layout.scale()),rotation,(byte)8,-1),pos));
        }
        plane(frame, amount>0 ? surface("fluid/"+fluid,facing) : null, com.dirges.kaleidoscope.worldliquor.freezer.FreezerDisplayLayout.fluidHeight(amount));
        plane(frame, count>0 ? surface(texture,facing) : null, com.dirges.kaleidoscope.worldliquor.freezer.FreezerDisplayLayout.outputHeight(count,maximum));
        display.publish(frame);
    }
    private void plane(List<ItemDisplaySlots.Draw> frame, Item item, float y) {
        frame.add(item == null ? null : new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(1),new Quaternionf(),(byte)0,-1),new Vector3f(0,y-.5f,0)));
    }
}
