package com.dirges.kaleidoscope.runtime.block.entity.render;

import java.util.List;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Changes an infrequently placed device's model without allocating another real block state. */
public final class FunctionalBlockModel {
    public final ItemDisplaySlots display;
    private final AddonPlugin plugin;
    private String shown;
    private float shownYaw;
    private long generation=Long.MIN_VALUE;
    public FunctionalBlockModel(AddonPlugin plugin,BlockPos pos){this.plugin=plugin;display=new ItemDisplaySlots(plugin,pos,1);}
    public void update(String id,float yaw){
        if(id.equals(shown)&&yaw==shownYaw&&generation==plugin.contentGeneration())return;
        Item item=Item.byId(Key.of(id));if(item==null||item.isEmpty())return;
        display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(1),new Quaternionf().rotateY((float)Math.toRadians(-yaw)),(byte)0,-1),new Vector3f())));
        shown=id;shownYaw=yaw;generation=plugin.contentGeneration();
    }
}
