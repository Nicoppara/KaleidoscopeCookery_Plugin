package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.CapturedBlockWrite;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.RegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.util.RandomSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.event.*;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Uses the tree's own worldgen context and setter, including captured sapling/bonemeal trees. */
public final class WildVineWorldgen extends RetainingSectionParser implements Listener, AutoCloseable {
    private record Profile(VinePlacement decoration, Key head, Key body, List<Key> targets) { }
    private record Resolved(VinePlacement decoration, Object head, Object body) { }
    private record Snapshot(Map<Object, List<Resolved>> trees) { }
    private record Token(Snapshot snapshot, List<Resolved> decorators) { }
    private record Written(Object pos, Object before, Object after, CapturedBlockWrite capture) { }
    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern grape tree decorators");
    private final Map<Key, Profile> pending = new LinkedHashMap<>();
    private volatile Map<Key, Profile> profiles = Map.of();
    private volatile Snapshot snapshot = new Snapshot(Map.of());
    private volatile boolean ready, closed;
    private boolean failed;
    private NativeTreeGeneration hook;
    private final AtomicBoolean reported = new AtomicBoolean();
    private static final Class<?> TREE = type("net.minecraft.world.level.levelgen.feature.TreeFeature");
    private static final Class<?> CONTEXT = type("net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator$Context");
    private static final Method LEAVES = method(CONTEXT, "leaves"), RANDOM = method(CONTEXT, "random"), LEVEL = method(CONTEXT, "level");
    private static final Method AIR = method(CONTEXT, "isAir", BlockPosProxy.CLASS), SET = method(CONTEXT, "setBlock", BlockPosProxy.CLASS, BlockStateProxy.CLASS);
    private static final Method WRITABLE = method(type("net.minecraft.world.level.WorldGenLevel"), "ensureCanWrite", BlockPosProxy.CLASS);
    private static final Method NEXT_INT = method(RandomSourceProxy.CLASS, "nextInt", int.class), NEXT_FLOAT = method(RandomSourceProxy.CLASS, "nextFloat");
    public WildVineWorldgen(AddonPlugin plugin) { this.plugin = plugin; }
    public void install() {
        var adapter = com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge();
        hook = new NativeTreeGeneration(getClass().getClassLoader(), (action, args) -> handle(adapter, action, args));
    }
    public int profileCount() { return profiles.size(); }
    public int boundTreeCount() { return snapshot.trees.size(); }
    public boolean generationReady() { return available(); }
    @Override public Key type() { return Key.of("kaleidoscope_tavern:grape_worldgen"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.BLOCK); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { ready = false; pending.clear(); clearIdToPath(); failed = false; }
    @Override public void setErrorHandler(Consumer<ResourceException> handler) { super.setErrorHandler(error -> { failed = true; handler.accept(error); }); }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {

        pending.put(id, new Profile(new VinePlacement(data.getFloat("probability", .002f), data.getInt("max_vine_count", 3), data.getInt("vine_chain_length", 3)),
                data.getNonNullIdentifier("head"), data.getNonNullIdentifier("body"),
                data.getValue("targets") == null ? List.of(id) : data.getNonEmptyList("targets", value -> value.getAsIdentifier())));
    }
    @Override public void postProcess() {
        if (!failed) profiles = Collections.unmodifiableMap(new LinkedHashMap<>(pending));
        else plugin.getLogger().warning("Grape worldgen configuration failed; retaining previous source profiles.");
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void rebind(CraftEngineReloadEvent event) { bind(); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void rebindResources(ServerResourcesReloadedEvent event) { if (!CraftEngine.instance().isReloading()) bind(); }
    private void bind() {
        if (closed || !plugin.isEnabled()) return;
        try {
            // 26.3 stores configured tree records in FEATURE; CE adapts the registry's older name.
            Object registry = com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().configuredFeatureRegistry();
            Map<Object, List<Resolved>> bindings = new IdentityHashMap<>();
            for (var entry : profiles.entrySet()) {
                Profile profile = entry.getValue();
                Object head = block(profile.head, true), body = block(profile.body, false);
                Set<Object> bound = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Key target : profile.targets) {
                    Object feature = RegistryUtils.getRegistryValue(registry, KeyUtils.toIdentifier(target));
                    if (feature == null) continue;
                    feature=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().treeDefinition(feature);
                    if (feature==null || !bound.add(feature)) continue;
                    bindings.computeIfAbsent(feature, unused -> new ArrayList<>()).add(new Resolved(profile.decoration, head, body));
                }
                if (bound.isEmpty()) plugin.getLogger().warning("No native tree matches grape worldgen profile " + entry.getKey());
            }
            bindings.replaceAll((config, decorators) -> List.copyOf(decorators));
            snapshot = new Snapshot(Collections.unmodifiableMap(bindings)); reported.set(false); ready = true;
        } catch (RuntimeException error) {
            ready = false;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Cannot resolve grape tree decoration bindings; generation paused", error);
        }
    }
    private Object block(Key id, boolean head) {
        var definition = CraftEngineBlocks.byId(id);
        var behavior = definition == null ? null : definition.defaultState().behavior().getFirst(WildGrapevineBehavior.class);
        if (behavior == null || behavior.head() != head) throw new IllegalArgumentException("Wrong wild grape block " + id);
        return definition.defaultState().customBlockState().minecraftState();
    }
    private boolean available() { return ready && !closed && plugin.isEnabled()
            && ((com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin)plugin).feature("wild-grape-worldgen") && !CraftEngine.instance().isReloading(); }
    private Object handle(net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge adapter, String action, Object[] args) {
        if (!available()) return null;
        try {
            if (action.equals("begin")) {
                Snapshot current = snapshot;
                List<Resolved> decorators = current.trees.get(adapter.treeFrame(args[0], (Object[]) args[1]));
                return decorators == null ? null : new Token(current, decorators);
            }
            if (action.equals("decorate")) {
                decorate((Token) args[0], args[1]);
            }
        } catch (RuntimeException error) {
            if (error instanceof CancellationException && error.getSuppressed().length == 0) return null;
            if (reported.compareAndSet(false, true)) plugin.getLogger().log(java.util.logging.Level.SEVERE, "Grape tree decoration failed; further copies suppressed until reload", error);
            ready = false;
        }
        return null;
    }
    private void decorate(Token token, Object context) {
        if (token.snapshot != snapshot) return;
        Object random = call(RANDOM, context), level = call(LEVEL, context);
        @SuppressWarnings("unchecked") Iterable<Object> leaves = (Iterable<Object>) call(LEAVES, context);
        List<Written> written = new ArrayList<>();
        try {
            for (Resolved decoration : token.decorators) decoration.decoration.place(new VinePlacement.Space<Object>() {
                @Override public Iterable<Object> leaves() { return leaves; }
                @Override public Object below(Object pos, int count) { return LocationUtils.below(pos, count); }
                @Override public boolean air(Object pos) { return (boolean) call(AIR, context, pos); }
                @Override public void set(Object pos, boolean head) {
                    if (!available() || token.snapshot != snapshot) throw new CancellationException();
                    if (!(boolean) call(WRITABLE, level, pos)) throw new CancellationException("Grape target is outside the writable generation area");
                    Object before = BlockGetterProxy.INSTANCE.getBlockState(level, pos), after = head ? decoration.head : decoration.body;
                    if (!BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(before)) throw new CancellationException("Grape target changed during generation");
                    var states = CapturedBlockWrite.activeStates(level);
                    var capture = states == null ? null : new CapturedBlockWrite(states, pos, after);
                    written.add(new Written(pos, before, after, capture));
                    try { call(SET, context, pos, after); } finally { if (capture != null) capture.capture(); }
                    if (!available() || token.snapshot != snapshot) throw new CancellationException();
                    if (BlockGetterProxy.INSTANCE.getBlockState(level, pos) != after) throw new IllegalStateException("Native grape write rejected");
                }
                @Override public int nextInt(int bound) { return (int) call(NEXT_INT, random, bound); }
                @Override public float nextFloat() { return (float) call(NEXT_FLOAT, random); }
            });
            if (!available() || token.snapshot != snapshot) throw new CancellationException();
        } catch (RuntimeException error) {
            for (int index = written.size() - 1; index >= 0; index--) {
                Written value = written.get(index);
                try {
                    if (value.capture != null) { value.capture.restore(); continue; }
                    if (BlockGetterProxy.INSTANCE.getBlockState(level, value.pos) != value.after) continue;
                    call(SET, context, value.pos, value.before);
                    if (BlockGetterProxy.INSTANCE.getBlockState(level, value.pos) != value.before) error.addSuppressed(new IllegalStateException("Native grape rollback rejected"));
                } catch (RuntimeException rollback) { error.addSuppressed(rollback); }
            }
            throw error;
        }
    }
    @Override public void close() { closed = true; ready = false; snapshot = new Snapshot(Map.of()); if (hook != null) hook.close(); }
    private static Class<?> type(String name) {
        try { return Class.forName(name); } catch (ClassNotFoundException error) { throw new IllegalStateException(error); }
    }
    private static Method method(Class<?> type, String name, Class<?>... arguments) {
        try { return type.getMethod(name, arguments); } catch (ReflectiveOperationException error) { throw new IllegalStateException("Missing native tree API " + name, error); }
    }
    private static Object call(Method method, Object target, Object... args) {
        try { return method.invoke(target, args); } catch (ReflectiveOperationException error) { throw new IllegalStateException("Native tree API failed: " + method.getName(), error); }
    }
}
