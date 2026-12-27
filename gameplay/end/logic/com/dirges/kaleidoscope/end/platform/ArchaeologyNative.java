package com.dirges.kaleidoscope.end.platform;

import com.dirges.kaleidoscope.end.excavation.BrushableBlockBehavior;
import com.dirges.kaleidoscope.end.excavation.BrushableBlockController;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BrushItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.asm.MemberSubstitution;
import net.momirealms.craftengine.libraries.bytebuddy.description.modifier.FieldManifestation;
import net.momirealms.craftengine.libraries.bytebuddy.description.modifier.Ownership;
import net.momirealms.craftengine.libraries.bytebuddy.description.modifier.Visibility;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.MethodCall;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;
import org.bukkit.World;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.BiFunction;
import java.util.function.Function;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.is;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.returns;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Multi-version (1.21.1 3-arg / >=1.21.2 5-arg BrushableBlockEntity.brush) native archaeology adapter. */
final class ArchaeologyNative implements EndPlatform.ArchaeologyBrushHook {
    private static final BiFunction<Object, Object, Object> VANILLA_ENTITY =
            (level, pos) -> ((BlockGetter) level).getBlockEntity((BlockPos) pos);
    private static final Function<Object, Object> VANILLA_BLOCK =
            state -> ((BlockBehaviour.BlockStateBase) state).getBlock();

    private final ModulePlugin plugin;
    private final ServerHookManager.InstalledHook hook;
    private final Field entityLookup;
    private final Field soundLookup;
    private final Field callback;
    private final Constructor<?> adapterConstructor;
    private final Block brushBlock = Blocks.SUSPICIOUS_SAND;
    private final BlockState brushState = Blocks.SUSPICIOUS_SAND.defaultBlockState();

    ArchaeologyNative(ModulePlugin plugin) {
        this.plugin = plugin;
        try {
            Method brushMethod = resolveBrushMethod();
            String bridgeName = "net.minecraft.world.item.KaleidoscopeEndBrushBridge";
            Class<?> bridge;
            try {
                bridge = Class.forName(bridgeName, false, BrushItem.class.getClassLoader());
            } catch (ClassNotFoundException missing) {
                bridge = new ByteBuddy().subclass(Object.class).name(bridgeName)
                        .defineField("entityLookup", BiFunction.class, Visibility.PUBLIC, Ownership.STATIC, FieldManifestation.VOLATILE)
                        .defineField("soundLookup", Function.class, Visibility.PUBLIC, Ownership.STATIC, FieldManifestation.VOLATILE)
                        .defineMethod("entity", BlockEntity.class, Visibility.PUBLIC, Ownership.STATIC)
                        .withParameters(BlockGetter.class, BlockPos.class)
                        .intercept(MethodCall.invoke(BiFunction.class.getMethod("apply", Object.class, Object.class))
                                .onField("entityLookup").withArgument(0, 1).withAssigner(Assigner.DEFAULT, Assigner.Typing.DYNAMIC))
                        .defineMethod("soundBlock", Block.class, Visibility.PUBLIC, Ownership.STATIC)
                        .withParameters(BlockBehaviour.BlockStateBase.class)
                        .intercept(MethodCall.invoke(Function.class.getMethod("apply", Object.class))
                                .onField("soundLookup").withArgument(0).withAssigner(Assigner.DEFAULT, Assigner.Typing.DYNAMIC))
                        .make()
                        .load(BrushItem.class.getClassLoader(),
                                ClassLoadingStrategy.UsingLookup.of(MethodHandles.privateLookupIn(BrushItem.class, MethodHandles.lookup())))
                        .getLoaded();
            }
            this.entityLookup = bridge.getField("entityLookup");
            this.soundLookup = bridge.getField("soundLookup");

            String adapterName = "net.minecraft.world.level.block.entity.KaleidoscopeEndBrushAdapter";
            Class<?> adapter;
            try {
                adapter = Class.forName(adapterName, false, BrushableBlockEntity.class.getClassLoader());
            } catch (ClassNotFoundException missing) {
                adapter = new ByteBuddy().subclass(BrushableBlockEntity.class).name(adapterName)
                        .defineField("brushCallback", Function.class, Visibility.PUBLIC)
                        .defineMethod("dispatchBrush", boolean.class, Visibility.PUBLIC).withParameters(Object[].class)
                        .intercept(MethodCall.invoke(Function.class.getMethod("apply", Object.class))
                                .onField("brushCallback").withArgument(0).withAssigner(Assigner.DEFAULT, Assigner.Typing.DYNAMIC))
                        .method(is(brushMethod))
                        .intercept(MethodCall.invoke(named("dispatchBrush")).withArgumentArray())
                        .make()
                        .load(BrushableBlockEntity.class.getClassLoader(),
                                ClassLoadingStrategy.UsingLookup.of(MethodHandles.privateLookupIn(BrushableBlockEntity.class, MethodHandles.lookup())))
                        .getLoaded();
            }
            this.callback = adapter.getField("brushCallback");
            this.adapterConstructor = adapter.getConstructor(BlockPos.class, BlockState.class);
            this.entityLookup.set(null, (BiFunction<Object, Object, Object>) this::entity);
            this.soundLookup.set(null, (Function<Object, Object>) this::soundBlock);

            Method entityMethod = bridge.getMethod("entity", BlockGetter.class, BlockPos.class);
            Method soundMethod = bridge.getMethod("soundBlock", BlockBehaviour.BlockStateBase.class);
            try {
                this.hook = ServerHookManager.retransform(
                        "kaleidoscope_end:archaeology_brush",
                        is(BrushItem.class),
                        1,
                        (builder, type, loader, module, domain) -> builder
                                .visit(MemberSubstitution.strict()
                                        .method(named("getBlockEntity").and(takesArguments(BlockPos.class)).and(returns(BlockEntity.class))).replaceWith(entityMethod)
                                        .method(named("getBlock").and(takesArguments(0)).and(returns(Block.class))).replaceWith(soundMethod)
                                        .on(named("onUseTick").and(takesArguments(4)))));
            } catch (RuntimeException | Error error) {
                this.entityLookup.set(null, VANILLA_ENTITY);
                this.soundLookup.set(null, VANILLA_BLOCK);
                throw error;
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native archaeology API changed", error);
        }
    }

    private static Method resolveBrushMethod() {
        for (Method method : BrushableBlockEntity.class.getDeclaredMethods()) {
            if (method.getName().equals("brush") && method.getReturnType() == boolean.class) {
                int count = method.getParameterCount();
                if (count == 5 || count == 3 || count == 4) {
                    return method;
                }
            }
        }
        throw new IllegalStateException("Cannot locate BrushableBlockEntity.brush method");
    }

    private Object soundBlock(Object state) {
        return this.plugin.isEnabled() && BrushableBlockBehavior.from(BlockStateUtils.getNullableCustomBlockState(state)) != null
                ? this.brushBlock
                : VANILLA_BLOCK.apply(state);
    }

    private Object entity(Object level, Object pos) {
        if (!this.plugin.isEnabled()) {
            return VANILLA_ENTITY.apply(level, pos);
        }
        BlockPos blockPos = (BlockPos) pos;
        int x = blockPos.getX();
        int y = blockPos.getY();
        int z = blockPos.getZ();
        World world = LevelProxy.INSTANCE.getWorld(level);
        if (!world.isChunkLoaded(x >> 4, z >> 4) || !Bukkit.isOwnedByCurrentRegion(world, x >> 4, z >> 4)) {
            return null;
        }
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(((BlockGetter) level).getBlockState(blockPos));
        if (BrushableBlockBehavior.from(state) == null) {
            return VANILLA_ENTITY.apply(level, pos);
        }
        net.momirealms.craftengine.core.block.entity.BlockEntity storage = BukkitAdaptor.adapt(world).storageWorld()
                .getBlockEntityAtIfLoaded(new net.momirealms.craftengine.core.world.BlockPos(x, y, z), true);
        BrushableBlockController controller = storage == null ? null : storage.controller.get(BrushableBlockController.class, 0);
        return controller == null ? null : controller.adapter(this);
    }

    @Override
    public Object createAdapter(Object blockPos, Function<Object[], Boolean> brushCallback) {
        try {
            Object value = this.adapterConstructor.newInstance(blockPos, this.brushState);
            this.callback.set(value, brushCallback);
            return value;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot create native brush adapter", error);
        }
    }

    @Override
    public void close() {
        try {
            this.hook.close();
        } finally {
            try {
                this.entityLookup.set(null, VANILLA_ENTITY);
                this.soundLookup.set(null, VANILLA_BLOCK);
            } catch (IllegalAccessException error) {
                throw new IllegalStateException(error);
            }
        }
    }
}
