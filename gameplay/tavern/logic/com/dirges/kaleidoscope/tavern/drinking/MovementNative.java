package com.dirges.kaleidoscope.tavern.drinking;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import java.lang.reflect.*;
import org.bukkit.entity.Player;

/** Bind once; client-controlled entities do not expose their client velocity through server getDeltaMovement. */
public final class MovementNative {
    private MovementNative() { }
    public static void validate() { com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge(); }
    public static boolean moved(Player player) {
        return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().receivedMovement(player);
    }
    public static MovementRules.Motion known(Player player) {
        var vector=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().knownMovement(player);
        return new MovementRules.Motion(vector.getX(),vector.getY(),vector.getZ());
    }
    public static float power(Player player) { return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().jumpPower(player); }
    public static void boat(Player player,int id,MovementRules.Motion velocity) {
        com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().entityMotion(player,id,new org.bukkit.util.Vector(velocity.x(),velocity.y(),velocity.z()));
    }
    private static Class<?> type(String name) { try { return Class.forName(name); } catch(ClassNotFoundException error) { throw new IllegalStateException(error); } }
    private static Method method(Class<?> owner,String name) { try { var method=owner.getDeclaredMethod(name); method.setAccessible(true); return method; } catch(ReflectiveOperationException error) { throw new IllegalStateException(error); } }
    private static Field field(Class<?> owner,String name) { try { var field=owner.getDeclaredField(name); field.setAccessible(true); return field; } catch(ReflectiveOperationException error) { throw new IllegalStateException(error); } }
    private static Constructor<?> constructor(Class<?> owner,Class<?>... args) { try { return owner.getConstructor(args); } catch(ReflectiveOperationException error) { throw new IllegalStateException(error); } }
    private static Object call(Method method,Object target) { try { return method.invoke(target); } catch(ReflectiveOperationException error) { throw new IllegalStateException(error); } }
}
