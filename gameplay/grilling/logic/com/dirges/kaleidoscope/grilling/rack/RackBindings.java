package com.dirges.kaleidoscope.grilling.rack;

import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import java.util.UUID;

/** Each hotbar slot keeps its own source; world changes do not erase bindings for other worlds. */
public final class RackBindings {
    public record Binding(UUID world,long position,int slot) {
        public Binding {if(world==null||slot<0||slot>=9)throw new IllegalArgumentException("Invalid rack binding");}
        public BlockPos pos(){return BlockPos.of(position);}
        public boolean pointsTo(UUID world,BlockPos pos){return this.world.equals(world)&&position==pos.asLong();}
        public long[] encode(){return new long[]{world.getMostSignificantBits(),world.getLeastSignificantBits(),position,slot};}
    }
    private static final NamespacedKey[] KEYS=new NamespacedKey[9];
    static {for(int i=0;i<9;i++)KEYS[i]=new NamespacedKey("kaleidoscope_grilling","rack_binding_"+i);}
    private RackBindings(){ }
    private static boolean valid(long[] data) {
        return data != null && data.length == 4 && data[3] >= 0 && data[3] < RackSlotPolicy.SIZE;
    }

    public static Binding decode(long[] data){return !valid(data)?null:new Binding(new UUID(data[0],data[1]),data[2],(int)data[3]);}
    public static Binding get(Player player,int hotbar) {
        if(hotbar<0||hotbar>=9||!Bukkit.isOwnedByCurrentRegion(player))return null;
        var data=player.getPersistentDataContainer();if(!data.has(KEYS[hotbar],PersistentDataType.LONG_ARRAY))return null;
        long[] saved = data.get(KEYS[hotbar], PersistentDataType.LONG_ARRAY);
        if (!valid(saved)) return null;
        UUID world = player.getWorld().getUID();
        if (saved[0] != world.getMostSignificantBits() || saved[1] != world.getLeastSignificantBits()) return null;
        return new Binding(world, saved[2], (int) saved[3]);
    }
    public static void set(Player player,int hotbar,Binding binding){if(!Bukkit.isOwnedByCurrentRegion(player)||hotbar<0||hotbar>=9)throw new IllegalStateException("Rack memory requires the player's region");player.getPersistentDataContainer().set(KEYS[hotbar],PersistentDataType.LONG_ARRAY,binding.encode());}
    public static void clear(Player player,int hotbar){if(Bukkit.isOwnedByCurrentRegion(player)&&hotbar>=0&&hotbar<9)player.getPersistentDataContainer().remove(KEYS[hotbar]);}
}
