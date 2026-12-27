package com.dirges.kaleidoscope.runtime.util;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import java.util.Objects;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

/** Commit callbacks must atomically refuse or consume all sources, with no notifications after mutation. */
public final class PreparedEntityOutput {
    public record Output(Location location,ItemStack item,Consumer<Item> initialize){
        public Output{location=Objects.requireNonNull(location).clone();if(item==null||item.isEmpty())throw new IllegalArgumentException("Missing world output");item=item.clone();Objects.requireNonNull(initialize);}
    }
    private PreparedEntityOutput(){ }
    public static boolean give(Location location,ItemStack expected,AddonPlugin plugin,Consumer<Item> initialize,BooleanSupplier sourceValid,BooleanSupplier commit){
        return giveAll(List.of(new Output(location,expected,initialize)),plugin,sourceValid,commit);
    }
    public static boolean giveAll(List<Output> outputs,AddonPlugin plugin,BooleanSupplier sourceValid,BooleanSupplier commit){
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        var values=outputs.stream().map(output->new net.kaleidoscope.lib.api.inventory.InventoryService.WorldOutput(output.location,output.item,output.initialize,false)).toList();
        return plugin.context().inventories().drop(values,()->plugin.isEnabled()&&plugin.activation()==activation
                &&plugin.contentGeneration()==generation&&!CraftEngine.instance().isReloading()&&sourceValid.getAsBoolean(),commit);
    }
    public static boolean matches(Item entity,ItemStack expected){return entity!=null&&Bukkit.isOwnedByCurrentRegion(entity)&&entity.isValid()&&entity.getItemStack().equals(expected);}
}
