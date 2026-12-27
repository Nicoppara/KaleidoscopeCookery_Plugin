package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class GlasswareHolderContents {
    public final ItemDisplaySlots display;
    private static final Key CUP=Key.of("show:kaleidoscope_tavern/glassware_holder/cup");
    private Item model;
    private long generation=Long.MIN_VALUE;
    public GlasswareHolderContents(Plugin plugin,BlockPos pos){display=new ItemDisplaySlots(plugin,pos,4);}
    public void rebuild(ItemStack[] items,long version) {
        if(generation!=version){generation=version;model=Item.byId(CUP);}
        var draws=new ArrayList<ItemDisplaySlots.Draw>();
        for(int slot=0;slot<4;slot++) {
            if(items[slot].isEmpty()||model==null||model.isEmpty()){draws.add(null);continue;}
            var offset=GlassHolderLayout.offset(slot);
            draws.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(model,new Vector3f(1),new Quaternionf().rotateX(-(float)Math.PI),(byte)0,-1),new Vector3f(offset.x(),offset.y(),offset.z())));
        }
        display.publish(draws);
    }
}
