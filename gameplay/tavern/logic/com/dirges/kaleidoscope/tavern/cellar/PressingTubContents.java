package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.joml.*;
import java.util.*;

public final class PressingTubContents {
    public final ItemDisplaySlots display;
    private final long seed;
    public PressingTubContents(Plugin plugin, BlockPos pos) { display = new ItemDisplaySlots(plugin, pos, 65); seed = pos.asLong(); }
    public void rebuild(ItemStack stack, String fluid, int amount, Direction facing, boolean tilted) {
        List<ItemDisplaySlots.Draw> frame = new ArrayList<>();
        Item plane = amount > 0 ? Item.byId(Key.of("show:kaleidoscope_tavern/pressing_fluid/" + fluid.replace(':', '/'))) : null;
        frame.add(plane == null ? null : new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(plane,
                new Vector3f(1), new Quaternionf(), (byte) 0, -1), new Vector3f(0, PressingTubDisplayLayout.fluidHeight(amount) - .5f, 0)));
        Matrix4f transform = new Matrix4f();
        if (tilted) {
            int direction = switch (facing) { case NORTH -> 2; case WEST -> 1; case EAST -> 3; default -> 0; };
            boolean xAxis = facing == Direction.EAST || facing == Direction.WEST;
            transform.translate(.5f, 0, .5f).rotateY((float) java.lang.Math.toRadians(-(180 - direction * 90))).translate(-.5f, 0, -.5f)
                    .rotateX((float) (xAxis ? java.lang.Math.PI / 4 : -java.lang.Math.PI / 4))
                    .translate(0, xAxis ? .5f : -.25f, xAxis ? -.5f : .25f);
        }
        if (stack != null && !stack.isEmpty()) {
            Item item = ItemStackUtils.wrap(stack.asOne());
            int count = java.lang.Math.min(64, stack.getAmount());
            for (int index = 0; index < count; index++) {
                var pose = PressingTubDisplayLayout.ingredient(seed, index, count);
                Vector3f position = transform.transformPosition(new Vector3f(pose.x(), pose.y(), pose.z())).sub(.5f, .5f, .5f);
                Quaternionf rotation = transform.getNormalizedRotation(new Quaternionf()).rotateX((float) -java.lang.Math.PI / 2).rotateY(pose.yRotation()).rotateZ(pose.zRotation());
                frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item, new Vector3f(.5f), rotation, (byte) 8, -1), position));
            }
        }
        display.publish(frame);
    }
}
