package net.kaleidoscope.lib.ce;
import net.kaleidoscope.lib.api.craftengine.NetworkItemProjection;
import org.bukkit.plugin.Plugin;
final class NetworkItems {
    static AutoCloseable register(Plugin host,String id,int priority,NetworkItemProjection projection){var key=net.momirealms.craftengine.core.util.Key.of(id);
        var manager=net.momirealms.craftengine.core.plugin.CraftEngine.instance().itemManager();
        manager.registerGlobalNetworkItemProcessor(key,priority,new net.momirealms.craftengine.core.item.processor.NetworkItemProcessor(){
            public void apply(net.momirealms.craftengine.core.item.ItemBuildContext context){}
            public boolean applyNetworkItem(net.momirealms.craftengine.core.item.network.NetworkItemBuildContext context,net.momirealms.craftengine.core.item.network.NetworkItemData data){
                return projection.apply(context,new NetworkSnapshot(context, data));
            }
        });var closed=new java.util.concurrent.atomic.AtomicBoolean();return ()->{if(closed.compareAndSet(false,true))manager.unregisterGlobalNetworkItemProcessor(key);};}
    static boolean renderHasOffset(Object value){return value instanceof net.momirealms.craftengine.bukkit.block.entity.renderer.constant.ItemDisplayBlockEntityElementConfig config&&!config.offset.equals(net.momirealms.craftengine.core.block.entity.render.BlockEntityRenderOffset.NONE);}
}
