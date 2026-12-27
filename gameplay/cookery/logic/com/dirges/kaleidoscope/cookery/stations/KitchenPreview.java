package com.dirges.kaleidoscope.cookery.stations;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.ByteBuffer;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import net.kaleidoscope.lib.api.client.PreviewPacket;
import net.kaleidoscope.lib.api.client.StationPreview;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

public final class KitchenPreview implements StationPreview.Output {
    private final List<PreviewPacket.Row> rows=new ArrayList<>();
    public static String clientModel(Item item) {
        if (item == null || item.isEmpty()) return "";
        // CE can retain a display after a module activation has rolled back.
        var plugin = com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin.instance();
        if (plugin == null || !plugin.isEnabled()) return item.itemModel().orElse("");
        var bridge = plugin.context().craftEngine();
        return bridge.clientItemModel(item).or(() -> item.itemModel()).orElse("");
    }

    void add(Item item) {
        if(item!=null && !item.isEmpty()) add(item,item.count(),-1);
    }
    void add(Item item,int count,int progress) {
        if(item==null || item.isEmpty() || count<1 || rows.size()>=12) return;
        String label="";
        if(!item.id().namespace().equals("minecraft") || ItemStackUtils.getBukkitStack(item).hasItemMeta()) {
            var meta=ItemStackUtils.getBukkitStack(item).getItemMeta();
            var name=meta.hasDisplayName()?meta.displayName():meta.itemName();
            if(name instanceof net.kyori.adventure.text.TranslatableComponent tr) label="@"+tr.key();
            else if(name!=null) label=net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(name);
            if(label.isBlank() && !item.id().namespace().equals("minecraft")) label=item.id().value();
        }
        var model=clientModel(item);
        rows.add(new PreviewPacket.Row(item.vanillaId().asString(),model.length()>160?"":model,
                label.substring(0,Math.min(label.length(),96)),count,Math.clamp(progress,-1,100)));
    }
    @Override public void item(org.bukkit.inventory.ItemStack item, int progress) {
        if (item != null && !item.isEmpty() && rows.size() < 12)
            add(ItemStackUtils.wrap(item), item.getAmount(), progress);
    }
    @Override public void detail(org.bukkit.Material icon, String label, int progress) {
        if (rows.size() >= 12 || label == null || label.isBlank()) return;
        rows.add(new PreviewPacket.Row(icon.getKey().toString(), "", label.substring(0,Math.min(96,label.length())),
                1, Math.clamp(progress,-1,100)));
    }

    private String inspect(Player player,BlockPos pos) {
        var world=BukkitAdaptor.adapt(player.getWorld());
        if (world.storageWorld() == null) return "";
        var entity=world.storageWorld().getBlockEntityAtIfLoaded(pos,false);
        if(entity==null || !InteractGuard.canOpenContainer(BukkitAdaptor.adapt(player),world,pos)) return "";
        var controllers=entity.controller;
        if (controllers.get(BlockEntityController.class,0) instanceof StationPreview station)
            return station.preview(player, this);
        var steam=controllers.get(SteamerController.class,0);
        if(steam!=null) {
            for(int i=0;i<steam.getItemCount();i++) {
                var item=steam.getItems()[i];
                int time=steam.getCookingTime()[i];
                add(item,item.count(),time==-1?100:time<=0?-1:Math.min(99,steam.getCookingProgress()[i]*100/time));
            }
            return "蒸笼";
        }
        var device=controllers.get(KitchenDevice.class,0);
        if(device!=null) {
            device.preview(this);
            return switch(device.kind){case "pickle"->"泡菜坛";case "shelf"->"厨架";case "tray"->"竹匾";case "skewer"->"串串";default->"";};
        }
        var basket=controllers.get(FruitBasketController.class,0);
        if(basket!=null) { for(var value:basket.slotItems()) add(value); return "果篮"; }
        var rack=controllers.get(KitchenwareRacksController.class,0);
        if(rack!=null) {add(rack.getItemLeft()); add(rack.getItemRight()); return "厨具挂架";}
        var pot=controllers.get(PotController.class,0);
        if(pot!=null) {
            var out=pot.peekResult();
            if(out.isEmpty()) pot.ingredients().forEach(this::add);
            else add(out,pot.resultCount(),100);
            return "炒锅";
        }
        var soup=controllers.get(StockpotController.class,0);
        if(soup!=null) { soup.preview(this); return "汤锅"; }
        var board=controllers.get(ChoppingBoardController.class,0);
        if(board!=null) {add(board.placedItem()); return "砧板";}
        var tea=controllers.get(TeapotController.class,0);
        if(tea!=null) {tea.preview(this);return "茶壶";}
        return "";
    }

    public static final class Channel implements Listener,PluginMessageListener,AutoCloseable {
        private final Plugin owner;
        private final Map<UUID,Long> last=new ConcurrentHashMap<>();
        public Channel(Plugin owner) {
            this.owner=owner;
            var messenger=owner.getServer().getMessenger();
            for (String wire : java.util.List.of(ClientProtocol.BASIC, ClientProtocol.FULL))
                messenger.registerIncomingPluginChannel(owner, wire, this);
        }
        @Override public void onPluginMessageReceived(String channel,Player player,byte[] frame) {
            byte[] request = ClientProtocol.request(channel, PreviewPacket.CHANNEL, frame);
            if(request == null || !owner.isEnabled()
                    || !Bukkit.isOwnedByCurrentRegion(player) || !player.isOnline()) return;
            var id=player.getUniqueId();
            long now=System.nanoTime();
            Long previous=last.get(id);
            if(previous!=null && now-previous<75_000_000L) return;
            last.put(id,now);
            var data=ByteBuffer.wrap(request);
            long token=data.getLong();
            int x=data.getInt(),y=data.getInt(),z=data.getInt();
            var world=player.getWorld();
            var eye=player.getEyeLocation();
            if(y<world.getMinHeight() || y>=world.getMaxHeight() ||
                    eye.distanceSquared(new org.bukkit.Location(world,x+.5,y+.5,z+.5))>49 ||
                    !world.isChunkLoaded(x>>4,z>>4) || !Bukkit.isOwnedByCurrentRegion(world,x>>4,z>>4)) return;
            var hit=player.getTargetBlockExact(6);
            var view=new KitchenPreview();
            String title=hit!=null && hit.getX()==x && hit.getY()==y && hit.getZ()==z
                    ? view.inspect(player,new BlockPos(x,y,z)) : "";
            try {
                net.kaleidoscope.lib.api.client.ClientPayloads.send(owner, player,
                    new net.kaleidoscope.lib.api.client.ClientPayload(PreviewPacket.CHANNEL, new PreviewPacket(token,title,view.rows).encode()));
            } catch(java.io.IOException ignored) { /* Oversized metadata must not interrupt gameplay. */ }
        }
        @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event) {
            last.remove(event.getPlayer().getUniqueId());
        }
        @Override public void close() {
            var messenger=owner.getServer().getMessenger();
            for (String wire : java.util.List.of(ClientProtocol.BASIC, ClientProtocol.FULL))
                messenger.unregisterIncomingPluginChannel(owner, wire, this);
            last.clear();
        }
    }
}
