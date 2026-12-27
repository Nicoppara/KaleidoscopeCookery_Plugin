package net.kaleidoscope.lib.ce;
import java.util.Optional;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.item.processor.*;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
final class ClientItemModels {
    static Optional<String> resolve(Object value){
        Item source=(Item)value;var definition=source.getDefinition().orElse(null);
        var context=new NetworkItemBuildContext(null,source.copy(),ContextHolder.empty(),ItemPacketSource.GENERIC);
        if(definition!=null)for(var processor:definition.clientBoundProcessors())if(processor instanceof OverwritableItemModelProcessor||processor instanceof ItemModelProcessor)processor.applyNetworkItem(context,null);
        return context.item().hasNonDefaultComponent(DataComponentKeys.ITEM_MODEL)?context.item().itemModel():Optional.empty();
    }
}
