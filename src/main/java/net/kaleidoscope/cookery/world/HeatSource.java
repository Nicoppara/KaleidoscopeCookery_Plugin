package net.kaleidoscope.cookery.world;

import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy.BlockStateBaseProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

public final class HeatSource {
    private static final Object MAGMA = HeatBlocks.INSTANCE.magma();
    private static final Object LAVA = HeatBlocks.INSTANCE.lava();

    @ReflectionProxy(name = "net.minecraft.world.level.block.Blocks")
    public interface HeatBlocks {
        HeatBlocks INSTANCE = ASMProxyFactory.create(HeatBlocks.class);

        @FieldGetter(name = "MAGMA_BLOCK", isStatic = true)
        Object magma();

        @FieldGetter(name = "LAVA", isStatic = true)
        Object lava();
    }

    @ReflectionProxy(name = "net.minecraft.world.level.block.state.StateHolder")
    public interface State {
        State INSTANCE = ASMProxyFactory.create(State.class);

        @MethodInvoker(name = "getValueOrElse")
        Comparable<?> read(Object state,
                @Type(name = "net.minecraft.world.level.block.state.properties.Property") Object property,
                Comparable<?> fallback);
    }

    private HeatSource() {}

    @ReflectionProxy(name = "net.minecraft.world.level.block.state.properties.BlockStateProperties")
    public interface Properties {
        Properties INSTANCE = ASMProxyFactory.create(Properties.class);

        @FieldGetter(name = "LIT", isStatic = true)
        Object lit();
    }

    private static final Object LIT = Properties.INSTANCE.lit();

    public static Object belowPosition(BlockPos pos) {
        return LocationUtils.below(LocationUtils.toBlockPos(pos));
    }

    public static boolean isHot(World world, Object below) {
        Object state = BlockGetterProxy.INSTANCE.getBlockState(world.minecraftWorld(), below);
        if (State.INSTANCE.read(state, LIT, Boolean.FALSE) == Boolean.TRUE) {
            return true;
        }
        var custom = BlockStateUtils.getNullableCustomBlockState(state);
        if (custom != null) {
            var property = custom.getProperty("lit");
            return property != null && Boolean.TRUE.equals(custom.get(property));
        }
        Object block = BlockStateBaseProxy.INSTANCE.getBlock(state);
        return block == MAGMA || block == LAVA || block == BlocksProxy.FIRE || block == BlocksProxy.SOUL_FIRE;
    }
}
