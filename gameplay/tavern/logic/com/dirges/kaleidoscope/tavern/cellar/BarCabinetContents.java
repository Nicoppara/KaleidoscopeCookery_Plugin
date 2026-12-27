package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class BarCabinetContents {
    public final ItemDisplaySlots display;
    private final CabinetDisplayModels models;
    public BarCabinetContents(KaleidoscopeTavernPlugin plugin,BlockPos pos,Key profile){models=new CabinetDisplayModels(plugin,profile);display=new ItemDisplaySlots(plugin,pos,2);}
    public void invalidate(){models.clear();}
    public void rebuild(ItemStack[] items,boolean wide,Direction facing) {
        var draws = new ArrayList<ItemDisplaySlots.Draw>(2);
        CabinetDisplayPose.Frame frame = null;
        for (int slot = 0; slot < (wide ? 1 : 2); slot++) {
            if (items[slot].isEmpty()) continue;
            var parts = models.parts(items[slot]);
            if (parts.isEmpty()) continue;
            if (frame == null) frame = new CabinetDisplayPose.Frame();
            frame.select(CabinetLayout.layout(facing, slot, wide));
            for (var part : parts)
                draws.add(frame.draw(part.item(), part.pose(), CabinetDisplayModels.SHELF_LIGHT));
        }
        display.publish(draws);
    }
}
