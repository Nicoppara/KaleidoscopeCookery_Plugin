package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** Cache the body item for a CE generation; rotation updates contain no item metadata. */
public final class StoolBody {
    public final ItemDisplaySlots display;
    private Key model;
    private Item item;
    private long version=Long.MIN_VALUE;
    private float angle=Float.NaN;
    public StoolBody(Plugin plugin,BlockPos pos,Key model){this.model=model;display=new ItemDisplaySlots(plugin,pos,1,1);}
    public void model(Key value){if(!value.equals(model)){model=value;item=null;version=Long.MIN_VALUE;}}
    public void update(float yaw,long generation) {
        float next=StoolCollision.rotation(yaw);
        if(version==generation&&next==angle)return;
        if(version!=generation){version=generation;item=Item.byId(model);angle=Float.NaN;}
        angle=next;
        if(item==null||item.isEmpty()){display.publish(Collections.singletonList(null));return;}
        display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(1),new Quaternionf().rotateY((float)Math.toRadians(next)),(byte)0,-1),new Vector3f())));
    }
}
