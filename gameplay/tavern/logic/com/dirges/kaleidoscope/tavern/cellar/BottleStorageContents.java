package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.joml.*;
import java.util.*;

public final class BottleStorageContents {
    public final ItemDisplaySlots display;
    private final CabinetDisplayModels models;
    interface Placement { BottleStorageLayout.Layout bottle(Direction facing, int slot); }
    private final Placement placement;
    public BottleStorageContents(KaleidoscopeTavernPlugin plugin, BlockPos pos, Key profile, BottleStorageLayout kind) {
        this(plugin, pos, profile, kind.slots, kind::layout);
    }
    BottleStorageContents(KaleidoscopeTavernPlugin plugin, BlockPos pos, Key profile, int size, Placement placement) {
        this.placement = placement;
        display = new ItemDisplaySlots(plugin, pos, size);
        models = new CabinetDisplayModels(plugin, profile);
    }
    public void invalidate(){models.clear();}
    public void rebuild(ItemStack[] items,Direction facing) {
        var frame=new ArrayList<ItemDisplaySlots.Draw>();
        for(int slot=0;slot<items.length;slot++) {
            var item=items[slot].isEmpty()?null:models.get(items[slot]);if(item==null){frame.add(null);continue;}
            var layout=placement.bottle(facing,slot);
            frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(layout.scale()),new Quaternionf().rotateY(layout.yaw()).rotateX(layout.pitch()),(byte)0,CabinetDisplayModels.SHELF_LIGHT),new Vector3f(layout.x(),layout.y(),layout.z())));
        }
        display.publish(frame);
    }
}
