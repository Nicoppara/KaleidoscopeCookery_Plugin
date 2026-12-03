package net.kaleidoscope.cookery.millstone;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundInteractPacketProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MillstoneAnimalClicks implements Listener {
    private static final String HANDLER = "cookery_millstone_animals";
    private final Plugin plugin;
    private final Map<UUID, Channel> channels = new HashMap<>();
    private final Map<Integer, MillstoneController> animals = new ConcurrentHashMap<>();

    public MillstoneAnimalClicks(Plugin plugin) {
        this.plugin = plugin;
    }

    void register(int id, MillstoneController controller) {
        animals.put(id, controller);
    }

    void unregister(int id, MillstoneController controller) {
        animals.remove(id, controller);
    }

    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getOnlinePlayers().forEach(this::attach);
    }

    public void close() {
        animals.clear();
        channels.values().forEach(MillstoneAnimalClicks::detach);
        channels.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        attach(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        var channel = channels.remove(event.getPlayer().getUniqueId());
        if (channel != null) detach(channel);
    }

    private void attach(Player player) {
        var user = BukkitAdaptor.adapt(player);
        if (user == null) return;
        Channel channel = user.nettyChannel();
        channels.put(player.getUniqueId(), channel);
        channel.eventLoop().execute(() -> {
            var pipeline = channel.pipeline();
            if (!channel.isActive() || pipeline.get(HANDLER) != null || pipeline.get("packet_handler") == null) return;
            pipeline.addBefore("packet_handler", HANDLER, new ChannelInboundHandlerAdapter() {
                @Override
                public void channelRead(ChannelHandlerContext context, Object packet) throws Exception {
                    if (!animals.isEmpty() && ServerboundInteractPacketProxy.CLASS.isInstance(packet)) {
                        var target = animals.get(Click.INSTANCE.entityId(packet));
                        if (target != null) {
                            // 同一次右键可能还有副手包，只从主手响应
                            if (((Enum<?>) Click.INSTANCE.hand(packet)).ordinal() == 0 && plugin.isEnabled()) {
                                plugin.getServer().getScheduler().runTask(plugin, () -> target.useAnimal(player));
                            }
                            return;
                        }
                    }
                    context.fireChannelRead(packet);
                }
            });
        });
    }

    private static void detach(Channel channel) {
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(HANDLER) != null) channel.pipeline().remove(HANDLER);
        });
    }

    @ReflectionProxy(name = "net.minecraft.network.protocol.game.ServerboundInteractPacket")
    public interface Click {
        Click INSTANCE = ASMProxyFactory.create(Click.class);

        @MethodInvoker(name = "entityId")
        int entityId(Object packet);

        @MethodInvoker(name = "hand")
        Object hand(Object packet);
    }
}
