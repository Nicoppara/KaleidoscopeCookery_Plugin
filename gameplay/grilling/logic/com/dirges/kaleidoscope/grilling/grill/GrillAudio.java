package com.dirges.kaleidoscope.grilling.grill;

import net.momirealms.craftengine.bukkit.util.SoundUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import java.lang.reflect.*;
import java.util.concurrent.ThreadLocalRandom;

/** Entity-bound sounds stop individually when their invisible client source is removed. */
public final class GrillAudio {
    private final Binding binding=bind();
    private final Object sound=SoundUtils.getOrCreateSoundHolder(Key.of("kaleidoscope_grilling:grill_loop"));
    public Object play(Player player,int id){return binding.create(sound,SoundSourceProxy.BLOCKS,player.minecraftPlayer(),id,ThreadLocalRandom.current().nextLong());}
    private static volatile Binding cached;

    public static Binding bind() {
        Binding binding = cached;
        if (binding != null) return binding;
        return resolveOnce();
    }

    private static synchronized Binding resolveOnce() {
        if (cached == null) cached = resolvePacket();
        return cached;
    }

    private static Binding resolvePacket(){try{return Binding.resolve(Class.forName("net.minecraft.network.protocol.game.ClientboundSoundEntityPacket",false,EntityProxy.CLASS.getClassLoader()),HolderProxy.CLASS,SoundSourceProxy.BLOCKS.getDeclaringClass(),EntityProxy.CLASS);}catch(ClassNotFoundException error){throw new IllegalStateException("Missing entity-bound sound packet",error);}}
    public record Binding(Constructor<?> constructor,Field entityId) {
        public static Binding resolve(Class<?> packet,Class<?> holder,Class<?> source,Class<?> entity) {
            try {
                var constructor=packet.getDeclaredConstructor(holder,source,entity,float.class,float.class,long.class);constructor.setAccessible(true);
                var id=packet.getDeclaredField("id");if(id.getType()!=int.class||Modifier.isStatic(id.getModifiers()))throw new IllegalStateException("Invalid sound entity ID field");id.setAccessible(true);
                return new Binding(constructor,id);
            }catch(ReflectiveOperationException error){throw new IllegalStateException("Unsupported entity-bound grill sound packet",error);}
        }
        public Object create(Object holder,Object source,Object entity,int id,long seed) {
            return create(holder,source,entity,id,seed,.65f,1f);
        }
        public Object create(Object holder,Object source,Object entity,int id,long seed,float volume,float pitch) {
            try {
                Object packet=constructor.newInstance(holder,source,entity,volume,pitch,seed);
                // CE has no entity-sound constructor proxy; set the private ID before publishing the packet.
                entityId.setInt(packet,id);return packet;
            }catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot create grill sound packet",error);}
        }
    }
}
