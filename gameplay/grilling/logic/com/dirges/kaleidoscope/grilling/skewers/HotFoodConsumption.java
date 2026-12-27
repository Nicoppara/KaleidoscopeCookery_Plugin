package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.consumption.BowlFoods;
import com.dirges.kaleidoscope.grilling.consumption.GrillingListener;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningData;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.effect.HotFoodRules;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerQuitEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;

/** Start-side snapshots survive native stop during completion; only an actual native finish commits. */
public final class HotFoodConsumption implements Listener, AutoCloseable {
    private record Before(Map<String, Integer> vanilla, Map<String, Integer> custom, Float saturation) { }
    private static final class Frame {
        final LivingEntity actor; final Before before; int nativeDepth; ItemStack food;
        Frame(LivingEntity actor, Before before) { this.actor = actor; this.before = before; }
    }
    private record NativeFinish(Frame frame, ItemStack food,LivingEntity actor,Object input,String eatingToken) { }
    private final Map<UUID, Before> starting = new ConcurrentHashMap<>();
    private final ThreadLocal<Deque<Frame>> completing = ThreadLocal.withInitial(ArrayDeque::new);
    private final KaleidoscopeGrillingPlugin plugin;
    private final BiConsumer<LivingEntity, ItemStack> effects;
    private HotFoodUseBridge bridge;
    private volatile boolean closed;
    public HotFoodConsumption(KaleidoscopeGrillingPlugin plugin, BiConsumer<LivingEntity, ItemStack> effects) { this.plugin = plugin; this.effects = effects; }
    public void install() { bridge = new HotFoodUseBridge(plugin, this::handle);plugin.skewerEating().bindClock(bridge.clock());plugin.skewerEating().installSounds(); net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this); }
    private Frame frame(LivingEntity actor) { for (Frame value : completing.get()) if (value.actor == actor) return value; return null; }
    private boolean refreshingSettledSkewer(LivingEntity actor, boolean force, boolean wasUsing) {
        // LivingEntity.completeUsingItem calls startUsingItem(hand, true) on the item it is
        // already finishing. Let vanilla refresh the item without ending/restarting its HUD and sound.
        return force && wasUsing && frame(actor) != null && plugin.skewerEating().itemToken(actor.getActiveItem()) != null;
    }
    public Object handle(String operation, Object[] values) {
        if (closed && !operation.equals("end") && !operation.equals("native_exit")&&!operation.equals("eat_result")) return null;
        try {
            return switch (operation) {
                case "prepare" -> {
                    LivingEntity actor = (LivingEntity) values[0]; boolean force = (boolean) values[2], used = (boolean) values[3];
                    yield !refreshingSettledSkewer(actor, force, used) && plugin.skewerEating().prepare(actor, (String) values[1], force, used);
                }
                case "start" -> {
                    LivingEntity actor = (LivingEntity) values[0]; boolean used = (boolean) values[1], force = (boolean) values[2];
                    if(values[4]!=null){plugin.seasoningUse().stop(actor);plugin.skewerEating().stop(actor);yield null;}
                    if (refreshingSettledSkewer(actor, force, used)) yield null;
                    if (frame(actor) == null && (!used || force)) {
                        starting.remove(actor.getUniqueId());
                        if (actor.hasActiveItem() && hot(actor, actor.getActiveItem())) starting.put(actor.getUniqueId(), snapshot(actor));
                    }
                    if(!used||force)plugin.seasoningUse().started(actor);
                    yield !used||force?plugin.skewerEating().started(actor,(int)values[3]):null;
                }
                case "before_release" -> {LivingEntity actor=(LivingEntity)values[0];if(frame(actor)==null)plugin.skewerEating().beforeRelease(actor);yield null;}
                case "stop" -> { LivingEntity actor = (LivingEntity) values[0]; if (frame(actor) == null) starting.remove(actor.getUniqueId());plugin.seasoningUse().stop(actor);plugin.skewerEating().stop(actor); yield null; }
                case "begin" -> {
                    LivingEntity actor = (LivingEntity) values[0];
                    Frame value = new Frame(actor, starting.remove(actor.getUniqueId())); completing.get().push(value); yield value;
                }
                case "end" -> {
                    Frame value = (Frame) values[0];
                    if (value != null) {
                        Deque<Frame> stack = completing.get(); stack.removeFirstOccurrence(value); if (stack.isEmpty()) completing.remove();
                        if (values[1] == null && value.food != null) settle(value.actor, value.food, value.before);
                    }
                    yield null;
                }
                case "native_enter" -> {
                    LivingEntity actor = (LivingEntity) values[0];
                    if (Bukkit.isOwnedByCurrentRegion(actor)) BowlFoods.hydrate(ItemStackUtils.asCraftMirror(values[1]));
                    Frame value = frame(actor);
                    if(value!=null&&value.food!=null)value=null;
                    ItemStack stack=ItemStackUtils.asCraftMirror(values[1]);ItemStack food = value!=null&&value.nativeDepth++ == 0 ? stack.asOne() : null;
                    yield new NativeFinish(value, food,actor,values[1],plugin.skewerEating().itemToken(stack));
                }
                case "eat_result" -> {var token=(NativeFinish)values[0];if(token!=null)plugin.skewerEating().finished(token.actor,token.input,values[1],(boolean)values[2],token.eatingToken);yield null;}
                case "native_exit" -> {
                    NativeFinish token = (NativeFinish) values[0];
                    if (token != null&&token.frame!=null && --token.frame.nativeDepth == 0 && values[1] == null) token.frame.food = token.food;
                    yield null;
                }
                default -> throw new IllegalArgumentException("Unknown food use hook: " + operation);
            };
        } catch (RuntimeException error) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Hot-food use hook failed: " + operation, error); return operation.equals("prepare")?Boolean.TRUE:null;
        }
    }
    public void nonPlayerFinished(LivingEntity actor, ItemStack food) {
        Frame frame = frame(actor);
        if (frame != null) frame.food = food.asOne();
        else settle(actor, food, null);
    }
    public ItemStack finishNested(LivingEntity actor, ItemStack food, Supplier<ItemStack> finish) {
        if (!Bukkit.isOwnedByCurrentRegion(actor)) throw new IllegalStateException("Plate consumption requires the entity region");
        Before before = hot(actor, food) ? snapshot(actor) : null;
        ItemStack result = finish.get();
        if (result != null) {finishHeat(actor, food, before);plugin.advancements().food(actor,food);}
        return result;
    }
    private boolean hot(LivingEntity actor, ItemStack food) { return GrillingListener.isHot(food, actor); }
    private Before snapshot(LivingEntity actor) {
        if (!Bukkit.isOwnedByCurrentRegion(actor)) throw new IllegalStateException("Food use snapshot outside entity region");
        Map<String, Integer> vanilla = new HashMap<>();
        for (var effect : actor.getActivePotionEffects()) vanilla.put(effect.getType().getKey().asString(), effect.getDuration());
        var custom = plugin.context().customEffects().durations(actor);
        return new Before(Map.copyOf(vanilla), custom, actor instanceof Player player ? player.getSaturation() : null);
    }
    private void settle(LivingEntity actor, ItemStack food, Before before) {
        if (closed || !plugin.isEnabled()) return;
        if (!Bukkit.isOwnedByCurrentRegion(actor)) { net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin, task -> settle(actor, food, before), null); return; }
        plugin.seasoningUse().finished(actor,food);
        effects.accept(actor, food);
        finishHeat(actor, food, before);
        plugin.advancements().food(actor,food);
    }
    private void finishHeat(LivingEntity actor, ItemStack food, Before before) {
        if (!hot(actor, food)) return;
        if (before != null) {
            for (var effect : List.copyOf(actor.getActivePotionEffects())) {
                int duration = HotFoodRules.duration(before.vanilla.getOrDefault(effect.getType().getKey().asString(), 0), effect.getDuration());
                if (duration == effect.getDuration()) continue;
                actor.removePotionEffect(effect.getType());
                actor.addPotionEffect(new PotionEffect(effect.getType(), duration, effect.getAmplifier(), effect.isAmbient(), effect.hasParticles(), effect.hasIcon()));
            }
            plugin.context().customEffects().boostNew(actor, before.custom);
            if (before.saturation != null && actor instanceof Player player) player.setSaturation(HotFoodRules.saturation(before.saturation, player.getSaturation(), player.getFoodLevel(),
                    plugin.getConfig().getInt("hot-food.saturation-percent", 125)));
        }
        SeasoningData.apply(actor, food, plugin);
    }
    @EventHandler public void quit(PlayerQuitEvent event) { starting.remove(event.getPlayer().getUniqueId()); }
    @EventHandler public void removed(EntityRemoveFromWorldEvent event) { starting.remove(event.getEntity().getUniqueId()); }
    @Override public void close() { closed = true; if (bridge != null) { bridge.close(); bridge = null; } starting.clear(); completing.remove(); }
}
