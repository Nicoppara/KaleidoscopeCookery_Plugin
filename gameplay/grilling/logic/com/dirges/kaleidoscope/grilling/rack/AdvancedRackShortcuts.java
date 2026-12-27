package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.pantry.OilPressApi;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.gui.*;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Chunk indexes contain loaded positions only; inventories and players are read on their shared owner. */
public final class AdvancedRackShortcuts implements Listener,AutoCloseable {
    private static final int[] CELLS={0,2,4,6,8,19,21,23,25};
    private static final int DEPOSIT=13;
    private final KaleidoscopeGrillingPlugin plugin;
    private final ConcurrentMap<UUID,ConcurrentMap<Long,ConcurrentMap<BlockPos,Object>>> active=new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID,Menu> menus=new ConcurrentHashMap<>();
    private final ConcurrentMap<AdvancedRackController,ConcurrentMap<UUID,Menu>> watchers=new ConcurrentHashMap<>();
    private volatile boolean closed;
    private final class Menu {
        final Player player;final UUID viewer;final AdvancedRackController rack;final Location at;
        final BasicGui gui;final org.bukkit.inventory.Inventory inventory;
        final AtomicBoolean refreshPending=new AtomicBoolean();
        final boolean[] occupied=new boolean[9];
        boolean actionPending;
        Menu(Player player,AdvancedRackController rack) {
            this.player=player;viewer=player.getUniqueId();this.rack=rack;at=rack.location();
            var layout=new GuiLayout("xxxxxxxxx","xxxxxxxxx","xxxxxxxxx").addIngredient('x',GuiElement.constant(null,(element,click)->clicked(this,click)));
            gui=BasicGui.builder().layout(layout).inventoryClickConsumer(click->clicked(this,click)).build();
            inventory=RackInventoryAccess.inventory(gui.inventory());
        }
    }
    public AdvancedRackShortcuts(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    private boolean enabled(){return !closed&&plugin.isEnabled();}
    private static long chunk(int x,int z){return (x&0xffffffffL)|((long)z<<32);}
    public void register(AdvancedRackController rack,boolean loaded) {
        if(closed)return;var at=rack.location();var pos=rack.pos();
        active.compute(at.getWorld().getUID(),(id,chunks)->{
            if(chunks==null){if(!loaded)return null;chunks=new ConcurrentHashMap<>();}
            chunks.compute(chunk(pos.x()>>4,pos.z()>>4),(key,positions)->{
                if(positions==null){if(!loaded)return null;positions=new ConcurrentHashMap<>();}
                if(loaded&&!closed)positions.put(pos,rack);else positions.remove(pos,rack);return positions.isEmpty()?null:positions;
            });return chunks.isEmpty()?null:chunks;
        });
        if(!loaded){var views=watchers.remove(rack);if(views!=null)for(var menu:views.values()){release(menu);closeView(menu);}}
        if(closed)active.clear();
    }
    public static double distance(BlockPos pos,double x,double y,double z){double dx=pos.x()+.5-x,dy=pos.y()+.5-y,dz=pos.z()+.5-z;return dx*dx+dy*dy+dz*dz;}
    public static boolean nearby(BlockPos pos, double x, double y, double z) {
        // A centre within radius eight is necessarily inside the eight-block search cube.
        return distance(pos, x, y, z) <= 64;
    }
    public static int order(BlockPos first,BlockPos second){int z=Integer.compare(first.z(),second.z());if(z!=0)return z;int y=Integer.compare(first.y(),second.y());return y!=0?y:Integer.compare(first.x(),second.x());}
    private AdvancedRackController resolve(Player player,Location at) {
        if(!enabled()||!Bukkit.isOwnedByCurrentRegion(player)||!Bukkit.isOwnedByCurrentRegion(at)||player.getWorld()!=at.getWorld())return null;
        var rack=OilPressApi.controller(at,AdvancedRackController.class);
        return rack!=null&&rack.accessible(player)&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.OPEN_CONTAINER,at)?rack:null;
    }
    public void openNearest(Player player) {
        if(!enabled())return;if(!Bukkit.isOwnedByCurrentRegion(player)){net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->openNearest(player),null);return;}
        if(player.getGameMode()==GameMode.SPECTATOR)return;var point=player.getLocation();var chunks=active.get(player.getWorld().getUID());BlockPos nearest=null;double minimum=Double.POSITIVE_INFINITY;
        if(chunks!=null)for(int x=(point.getBlockX()-8)>>4;x<=(point.getBlockX()+8)>>4;x++)for(int z=(point.getBlockZ()-8)>>4;z<=(point.getBlockZ()+8)>>4;z++) {
            var positions=chunks.get(chunk(x,z));if(positions==null)continue;
            for (var pos : positions.keySet()) {
                double length = distance(pos, point.x(), point.y(), point.z());
                if (length <= 64 && (length < minimum || length == minimum && order(pos, nearest) < 0)) {
                    nearest = pos;
                    minimum = length;
                }
            }
        }
        var rack=nearest==null?null:resolve(player,new Location(point.getWorld(),nearest.x()+.5,nearest.y()+.5,nearest.z()+.5));
        if(rack==null){message(player,"rack_not_found");return;}
        var menu=new Menu(player,rack);render(menu);var previous=menus.put(menu.viewer,menu);if(previous!=null)release(previous);
        watchers.computeIfAbsent(rack,key->new ConcurrentHashMap<>()).put(menu.viewer,menu);
        try {
            if(player.openInventory(menu.inventory)==null||!menu.inventory.equals(player.getOpenInventory().getTopInventory())){release(menu);return;}
            CraftEngine.instance().guiManager().updateInventoryTitle(BukkitAdaptor.adapt(player),net.momirealms.craftengine.libraries.adventure.text.Component.translatable("container.kaleidoscope_grilling.advanced_rack_shortcut"));player.updateInventory();
        } catch(RuntimeException error){release(menu);closeView(menu);throw error;}
    }
    private void clicked(Menu menu,Click click) {
        click.cancel();if(!enabled()||menu.actionPending||menus.get(menu.viewer)!=menu)return;
        int choice=-1;
        if(click.type().equals("NUMBER_KEY")&&click.hotBarKey()>=0&&click.hotBarKey()<9)choice=click.hotBarKey();
        else if((click.type().equals("LEFT")||click.type().equals("SHIFT_LEFT"))&&click instanceof net.momirealms.craftengine.bukkit.plugin.gui.BukkitClick bukkit&&menu.inventory.equals(bukkit.event().getClickedInventory()))choice=choice(click.slot());
        if(choice<0||choice<9&&!menu.occupied[choice])return;menu.actionPending=true;int action=choice;
        playerTask(menu,()->{
            if(!enabled()||menus.get(menu.viewer)!=menu||!menu.inventory.equals(menu.player.getOpenInventory().getTopInventory()))return;
            menu.player.closeInventory();var rack=resolve(menu.player,menu.at);if(rack!=menu.rack){message(menu.player,"rack_not_found");return;}
            boolean success;
            if(action==9)success=AdvancedRackTransactions.deposit(menu.player,rack);
            else {
                int selected=menu.player.getInventory().getHeldItemSlot();var binding=RackBindings.get(menu.player,selected);AdvancedRackController previous=null;
                if(binding!=null){var pos=binding.pos();previous=resolve(menu.player,new Location(menu.player.getWorld(),pos.x()+.5,pos.y()+.5,pos.z()+.5));}
                if(resolve(menu.player,menu.at)!=rack){message(menu.player,"rack_not_found");return;}
                success=AdvancedRackTransactions.swap(menu.player,rack,action,previous,binding);
            }
            if(!success)message(menu.player,action==9?"rack_nothing_to_deposit":"rack_swap_failed");
        });
    }
    private static int choice(int slot){if(slot==DEPOSIT)return 9;for(int i=0;i<9;i++)if(CELLS[i]==slot)return i;return -1;}
    private void playerTask(Menu menu,Runnable action){net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(menu.player).run(plugin,task->{try{action.run();}catch(RuntimeException error){release(menu);closeView(menu);message(menu.player,"rack_swap_failed");plugin.getLogger().log(java.util.logging.Level.SEVERE,"Advanced rack shortcut failed",error);}},()->release(menu));}
    private static void message(Player player,String key){player.sendActionBar(Component.translatable("message.kaleidoscope_grilling."+key));}
    private void render(Menu menu) {
        if(!menu.rack.accessible(menu.player))return;var contents=menu.rack.contents();var binding=RackBindings.get(menu.player,menu.player.getInventory().getHeldItemSlot());
        int rememberedSlot = binding != null && binding.pointsTo(menu.at.getWorld().getUID(), menu.rack.pos())
                ? binding.slot() : -1;
        for (int slot = 0; slot < CELLS.length; slot++) {
            var stored=contents.items().get(slot);menu.occupied[slot]=!stored.isEmpty();var shown=stored.isEmpty()?contents.filters().get(slot):stored;ItemStack icon=shown.isEmpty()?null:shown.clone();
            if(icon!=null){boolean remembered=slot == rememberedSlot;int count=stored.getAmount();
                icon.editMeta(meta->{var current=meta.lore();var lore=current==null?new ArrayList<Component>(2):new ArrayList<>(current);lore.add(Component.text("库存: "+count,count==0?NamedTextColor.DARK_GRAY:NamedTextColor.GRAY));if(remembered)lore.add(Component.text("当前快捷栏的来源仓格",NamedTextColor.GOLD));meta.lore(lore);});}
            menu.gui.setElement(CELLS[slot],GuiElement.constant(icon==null?null:ItemStackUtils.wrap(icon),(element,click)->clicked(menu,click)));
        }
        var deposit=Items.create("show:kaleidoscope_grilling/advanced_rack/deposit",1);if(deposit==null)deposit=new ItemStack(Material.HOPPER);
        deposit.editMeta(meta->meta.itemName(Component.translatable("gui.kaleidoscope_grilling.rack_deposit").decoration(TextDecoration.ITALIC,false)));
        menu.gui.setElement(DEPOSIT,GuiElement.constant(ItemStackUtils.wrap(deposit),(element,click)->clicked(menu,click)));menu.gui.refresh();
    }
    public void refresh(AdvancedRackController rack) {
        var views=watchers.get(rack);if(views==null||!enabled())return;
        for(var menu:views.values())if(menu.refreshPending.compareAndSet(false,true))playerTask(menu,()->{
            menu.refreshPending.set(false);if(menus.get(menu.viewer)!=menu||!menu.inventory.equals(menu.player.getOpenInventory().getTopInventory())){release(menu);return;}
            var current=OilPressApi.controller(menu.at,AdvancedRackController.class);if(current!=menu.rack||!current.accessible(menu.player)){menu.player.closeInventory();return;}render(menu);
        });
    }
    private void release(Menu menu){menus.remove(menu.viewer,menu);watchers.computeIfPresent(menu.rack,(rack,views)->{views.remove(menu.viewer,menu);return views.isEmpty()?null:views;});}
    private void closeView(Menu menu){var owner=BukkitCraftEngine.instance().javaPlugin();if(owner.isEnabled())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(menu.player).run(owner,task->{if(menu.inventory.equals(menu.player.getOpenInventory().getTopInventory()))menu.player.closeInventory();},null);}
    @EventHandler public void close(InventoryCloseEvent event){var menu=menus.get(event.getPlayer().getUniqueId());if(menu!=null&&menu.inventory.equals(event.getInventory()))release(menu);}
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true) public void drag(InventoryDragEvent event){var menu=menus.get(event.getWhoClicked().getUniqueId());if(menu!=null&&menu.inventory.equals(event.getInventory()))event.setCancelled(true);}
    @EventHandler public void quit(PlayerQuitEvent event){var menu=menus.get(event.getPlayer().getUniqueId());if(menu!=null)release(menu);}
    @Override public void close(){closed=true;for(var chunks:active.values())for(var positions:chunks.values())for(var value:positions.values())if(value instanceof AdvancedRackController rack)rack.closeViews();active.clear();for(var menu:List.copyOf(menus.values())){release(menu);closeView(menu);}menus.clear();watchers.clear();}
}
