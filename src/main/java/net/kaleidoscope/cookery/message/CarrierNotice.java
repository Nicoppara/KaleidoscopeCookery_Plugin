package net.kaleidoscope.cookery.message;

import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.network.chat.ComponentProxy;
import net.momirealms.craftengine.proxy.minecraft.network.chat.MutableComponentProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetActionBarTextPacketProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.List;

public final class CarrierNotice {
    private static final String PLACEHOLDER = "{carrier}";

    private CarrierNotice() {}

    public static void send(Player player, String template, Key carrier) {
        Item item = Item.byId(carrier);
        var text = ComponentProxy.INSTANCE;
        if (item == null || item.isEmpty()) {
            player.sendPacket(ClientboundSetActionBarTextPacketProxy.INSTANCE.newInstance(
                    text.literal(template.replace(PLACEHOLDER, carrier.value()))), false);
            return;
        }
        // 原版物品名可带翻译键，自定义物品沿用注册时的组件
        Object name = StackName.INSTANCE.get(item.minecraftItem());
        int index = template.indexOf(PLACEHOLDER);
        Object result;
        if (index < 0) {
            result = text.literal(template + " (");
            var siblings = MutableComponentProxy.INSTANCE.getSiblings(result);
            siblings.add(name);
            siblings.add(text.literal(")"));
        } else {
            result = text.literal(template.substring(0, index));
            List<Object> siblings = MutableComponentProxy.INSTANCE.getSiblings(result);
            int after;
            do {
                siblings.add(name);
                after = index + PLACEHOLDER.length();
                index = template.indexOf(PLACEHOLDER, after);
                int end = index < 0 ? template.length() : index;
                if (end > after) {
                    siblings.add(text.literal(template.substring(after, end)));
                }
            } while (index >= 0);
        }
        player.sendPacket(ClientboundSetActionBarTextPacketProxy.INSTANCE.newInstance(result), false);
    }

    @ReflectionProxy(name = "net.minecraft.world.item.ItemStack")
    public interface StackName {
        StackName INSTANCE = ASMProxyFactory.create(StackName.class);

        @MethodInvoker(name = "getHoverName")
        Object get(Object stack);
    }
}
