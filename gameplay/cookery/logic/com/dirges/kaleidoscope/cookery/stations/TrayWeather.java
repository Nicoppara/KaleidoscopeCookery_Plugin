package com.dirges.kaleidoscope.cookery.stations;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import org.bukkit.block.Block;

/** Query the world's biome-aware precipitation at the block above a tray on Mojang-mapped servers. */
final class TrayWeather {
    private static final MethodHandle RAIN = findRain();

    private static MethodHandle findRain() {
        try {
            var level = Class.forName("net.minecraft.world.level.Level");
            var pos = Class.forName("net.minecraft.core.BlockPos");
            return MethodHandles.publicLookup().findVirtual(level, "isRainingAt", MethodType.methodType(boolean.class, pos))
                    .asType(MethodType.methodType(boolean.class, Object.class, Object.class));
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException unavailable) {
            return null;
        }
    }

    static boolean rainingAt(Object level, Block b) {
        if (!b.getWorld().hasStorm()) return false;
        if (RAIN != null) {
            try {
                Object above = LocationUtils.toBlockPos(b.getX(), b.getY()+1, b.getZ());
                return (boolean) RAIN.invokeExact(level, above);
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException(failure);
            }
        }
        return b.getWorld().getHighestBlockYAt(b.getX(), b.getZ()) <= b.getY()
                && b.getTemperature() >= .15 && b.getTemperature() < 1.99;
    }
}
