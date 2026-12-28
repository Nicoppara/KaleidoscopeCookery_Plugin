package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;

public abstract class LivingEffects implements Listener, AutoCloseable, net.kaleidoscope.lib.api.effect.CustomEffectService.Provider {
    protected final EffectModule plugin;
    private final long activation;
    private volatile boolean closed;
    private final Set<UUID> restoring=ConcurrentHashMap.newKeySet();
    private final Set<UUID> invalidReported=ConcurrentHashMap.newKeySet();
    private NativeEffectParticles particles;
    private volatile Map<String, EffectPolicy.Rule> policies = Map.of();

    protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection config) { return () -> {}; }

    /** Validate effect settings before publishing either configuration. */
    public final synchronized void reloadSettings(Runnable reloadConfig) {
        var config = EffectPolicy.load(plugin);
        var next = EffectPolicy.rules(config, supported(), plugin.owner().getConfig().getBoolean("effects.enabled", true));
        var apply = prepareEffects(config);
        reloadConfig.run();
        apply.run();
        policies = next;
    }

    protected static double limit(org.bukkit.configuration.ConfigurationSection config, String id,
                                  String field, double fallback, double min, double max) {
        return EffectPolicy.limit(config, id, field, fallback, min, max);
    }

    private EffectPolicy.Rule policy(String id) {
        return policies.getOrDefault(id, EffectPolicy.Rule.DEFAULT);
    }
    private final NamespacedKey dataKey;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Set<String> unsupported = ConcurrentHashMap.newKeySet();

    private static final class Session {
        final LivingEntity player;
        final EffectClock clock;
        final EffectFrame frame=new EffectFrame();
        volatile Map<String, Integer> active;
        Map<String, EffectPolicy.Rule> checked;
        ScheduledTask task;
        int ticks;
        boolean reported;
        Session(LivingEntity player, EffectClock clock) { this.player = player; this.clock = clock; this.active = clock.active(); }
    }

    protected LivingEffects(EffectModule plugin) {
        this(plugin, new NamespacedKey(plugin.namespace(), "active_effects"));
    }

    protected LivingEffects(EffectModule plugin, NamespacedKey key) {
        this.plugin = plugin;
        this.dataKey = key;
        this.activation=plugin.activation();
    }
    private boolean inactive(){return closed||!plugin.isEnabled()||plugin.activation()!=activation;}
    private static boolean currentEntity(LivingEntity entity){if(!entity.isValid())return false;if(entity instanceof Player player){var current=Bukkit.getPlayer(player.getUniqueId());if(current!=null&&current!=player)return false;}return true;}
    private Session session(LivingEntity entity){var session=sessions.get(entity.getUniqueId());if(session==null&&!inactive()&&Bukkit.isOwnedByCurrentRegion(entity)&&currentEntity(entity)&&!restoring.contains(entity.getUniqueId())&&entity.getPersistentDataContainer().has(dataKey)){restore(entity);session=sessions.get(entity.getUniqueId());}return session!=null&&session.player==entity?session:null;}

    protected abstract Set<String> supported();
    public Set<String> supportedIds() { return supported(); }
    /** Registration alone does not prove support for every entity type. */
    public Set<String> fullySupportedIds() { return supported(); }
    /** Only inspect identity/type here: region dispatch happens after this test. */
    protected boolean supports(LivingEntity entity,String id) { return supported().contains(id); }
    protected String unsupportedReason(LivingEntity entity,String id) { return "Effect has no server implementation: "+id; }
    protected void added(LivingEntity actor,String id,boolean first) {}
    protected abstract void changed(LivingEntity player);
    protected abstract void tick(LivingEntity player, int tick);
    protected void ended(LivingEntity player, String id, boolean expired) { }
    protected boolean instant(String id) { return false; }
    protected void performInstant(LivingEntity player, String id, int amplifier) { }
    protected boolean curable(String id) { return true; }
    protected void departed(LivingEntity player) { }
    protected void restored(LivingEntity player) { }
    protected int effectColor(String id){return -1;}
    private void project(LivingEntity entity){if(entity instanceof Player player)plugin.refreshEffectHud(player);if(particles==null)return;var session=sessions.get(entity.getUniqueId());var colors=new ArrayList<Integer>();if(!inactive()&&session!=null&&session.player==entity)for(String id:session.active.keySet()){int color=effectColor(id);if(color>=0)colors.add(color);}particles.update(entity,colors);}

    public void start() {
        if(inactive())throw new IllegalStateException("Cannot restart an inactive effect service");
        reloadSettings(() -> {});
        if(supported().stream().anyMatch(id->effectColor(id)>=0))particles=new NativeEffectParticles(plugin);
        CEEffectFunctions.register(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        for (Player player : Bukkit.getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> restore(player), null);
        com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner.scan(plugin,entity->{
            if(!inactive()&&entity instanceof LivingEntity living&&!(living instanceof Player)&&living.getPersistentDataContainer().has(dataKey))restore(living);
        });
    }

    public boolean apply(LivingEntity player, String id, int ticks, int amplifier) {
        if (inactive()) return false;
        if (!supports(player,id)) {
            if (unsupported.add(id)) plugin.getLogger().warning(unsupportedReason(player,id));
            return false;
        }
        if (!Bukkit.isOwnedByCurrentRegion(player)) {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin, task -> apply(player, id, ticks, amplifier), null);
            return true;
        }
        if(!currentEntity(player))return false;
        var rule = policy(id);
        if (!rule.enabled() || rule.chance() == 0) return false;
        int effective = rule.amplifier(amplifier);
        if (instant(id)) {
            if (!rule.accepts()) return false;
            performInstant(player, id, effective);
            return true;
        }
        EffectClock.validate(id,ticks,amplifier);
        if(!restore(player))return false;
        Session session;
        synchronized(sessions){if(inactive())return false;session=sessions.computeIfAbsent(player.getUniqueId(),uuid->new Session(player,new EffectClock()));}
        if(session.frame.active()){session.frame.defer(()->apply(player,id,ticks,amplifier));return true;}
        if (!rule.accepts()) {
            if (session.task == null && session.clock.isEmpty()) sessions.remove(player.getUniqueId(), session);
            return false;
        }
        boolean first=!session.active.containsKey(id);
        boolean refreshed=session.active.getOrDefault(id,-1)==effective&&ticks>session.clock.remaining(id);
        session.clock.addValidated(id, ticks, effective);
        if (!publish(session) && refreshed) refreshDuration(player);
        added(player,id,first);
        save(session);
        schedule(session);
        return true;
    }

    public boolean has(UUID uuid, String id) {
        Session session = sessions.get(uuid);
        return !inactive() && policy(id).enabled() && session != null && session.active.containsKey(id);
    }
    @Override public Map<String, Integer> durations(LivingEntity entity) {
        if (!Bukkit.isOwnedByCurrentRegion(entity)) throw new IllegalStateException("Effect snapshots require the entity region");
        Session session = session(entity); return inactive()||session==null ? Map.of() : session.clock.durations();
    }
    @Override public void boostNew(LivingEntity entity, Map<String, Integer> before) {
        if (!Bukkit.isOwnedByCurrentRegion(entity)) throw new IllegalStateException("Hot-food effects require the entity region");
        Session session = session(entity);
        if(inactive()||session==null)return;
        if(session.frame.active()){var snapshot=Map.copyOf(before);session.frame.defer(()->boostNew(entity,snapshot));return;}
        if (session.clock.boostNew(before)) {if(!publish(session))refreshDuration(entity);save(session);}
    }

    public boolean has(LivingEntity player, String id) {var session=session(player);return !inactive()&&policy(id).enabled()&&session!=null&&session.active.containsKey(id);}
    public int amplifier(LivingEntity player, String id) {
        Session session = session(player);
        return inactive()||!policy(id).enabled()||session==null ? -1 : session.active.getOrDefault(id, -1);
    }
    public int remaining(LivingEntity player,String id){if(!Bukkit.isOwnedByCurrentRegion(player))throw new IllegalStateException("Effect duration requires the entity owner");var session=session(player);return inactive()||!policy(id).enabled()||session==null?0:session.clock.remaining(id);}

    @Override public boolean clear(LivingEntity target, String id) {
        if (inactive()) return false;
        if (!Bukkit.isOwnedByCurrentRegion(target)) {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(target).run(plugin, task -> clear(target,id), null);
            return true;
        }
        if (!has(target,id)) return false;
        remove(target,id);
        return true;
    }

    protected void remove(LivingEntity player, String id) {
        Session session = session(player);
        if (inactive()||session==null||!session.active.containsKey(id)) return;
        if(session.frame.active()){session.frame.defer(()->remove(player,id));return;}
        session.clock.remove(id);
        ended(player, id, false);
        publish(session);
        save(session);
    }

    protected void spend(LivingEntity player, String id, int ticks) {
        Session session = session(player);
        if (inactive()||session==null) return;
        if(session.frame.active()){session.frame.defer(()->spend(player,id,ticks));return;}
        session.clock.spend(id, ticks);
        if (!publish(session) && player instanceof Player human) plugin.refreshEffectHud(human);
        save(session);
    }

    protected void heal(LivingEntity player, double amount) {
        heal(player,amount,EntityRegainHealthEvent.RegainReason.MAGIC);
    }
    protected void heal(LivingEntity player,double amount,EntityRegainHealthEvent.RegainReason reason) {
        if (!Bukkit.isOwnedByCurrentRegion(player)||!player.isValid()||player.isDead()||player.getHealth()<=0||amount<=0) return;
        EntityRegainHealthEvent event = new EntityRegainHealthEvent(player, amount, reason);
        if (event.callEvent()&&Bukkit.isOwnedByCurrentRegion(player)&&player.isValid()&&!player.isDead()&&Double.isFinite(event.getAmount())&&event.getAmount()>0)player.setHealth(Math.min(player.getAttribute(com.dirges.kaleidoscope.runtime.util.Attributes.get("max_health")).getValue(),player.getHealth()+event.getAmount()));
    }

    private void schedule(Session session) {
        if (inactive()||session.task!=null) return;
        Runnable runTick=()->tick(session.player,++session.ticks);
        Runnable decay=()->{
            if(sessions.get(session.player.getUniqueId())!=session)return;
            Set<String> expired=session.clock.tick();
            try {
                if (!publish(session) && session.ticks % 20 == 0 && session.player instanceof Player player) {
                    plugin.heartbeatEffectHud(player);
                }
                for (String id : expired) ended(session.player, id, true);
            } finally {
                if (session.ticks % 20 == 0 || !expired.isEmpty()) save(session);
            }
        };
        java.util.function.BooleanSupplier valid=()->!inactive()&&sessions.get(session.player.getUniqueId())==session;
        java.util.function.Consumer<RuntimeException> errors=error->{if(!session.reported){session.reported=true;plugin.getLogger().log(java.util.logging.Level.SEVERE,"Custom effect tick failed; durations continue to expire",error);}};
        try{session.task = net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(session.player).runAtFixedRate(plugin, task -> {
            if(inactive()||sessions.get(session.player.getUniqueId())!=session){task.cancel();return;}
            // Apply policy changes on the owning region before the next effect tick.
            var current = policies;
            if (session.checked != current) {
                for (String id : session.active.keySet()) {
                    if (!current.getOrDefault(id, EffectPolicy.Rule.DEFAULT).enabled()) remove(session.player, id);
                }
                session.checked = current;
            }
            if (session.clock.isEmpty()) {
                task.cancel();
                sessions.remove(session.player.getUniqueId(), session);
                return;
            }
            session.frame.run(runTick,decay,valid,errors);
        }, () -> sessions.remove(session.player.getUniqueId(), session), 1, 1);}catch(org.bukkit.plugin.IllegalPluginAccessException disabled){if(!inactive())throw disabled;}
    }

    private void refreshDuration(LivingEntity entity) {
        if (entity instanceof Player player) plugin.refreshEffectHud(player);
        changed(entity);
    }

    private boolean publish(Session session) {
        Map<String, Integer> active = session.clock.active();
        if (!session.active.equals(active)) {
            session.active = active;
            project(session.player);
            changed(session.player);
            return true;
        }
        return false;
    }

    private void save(Session session) {
        if (session.clock.isEmpty()) session.player.getPersistentDataContainer().remove(dataKey);
        else session.player.getPersistentDataContainer().set(dataKey, PersistentDataType.STRING, session.clock.encode());
    }

    private boolean restore(LivingEntity player) {
        if(inactive()||!Bukkit.isOwnedByCurrentRegion(player)||!currentEntity(player))return false;
        Session existing = sessions.get(player.getUniqueId());
        if (existing != null && existing.player == player) return true;
        if (existing != null) {
            if(!sessions.remove(player.getUniqueId(), existing))return false;
            if (existing.task != null) existing.task.cancel();
        }
        if(!restoring.add(player.getUniqueId()))return false;
        try {
            if(player.getPersistentDataContainer().has(dataKey)&&!player.getPersistentDataContainer().has(dataKey,PersistentDataType.STRING))throw new IllegalArgumentException("Saved effect data is not a string");
            String stored = player.getPersistentDataContainer().getOrDefault(dataKey, PersistentDataType.STRING, "");
            EffectClock clock = EffectClock.decode(stored);
            for (String id : clock.active().keySet()) {
                var rule = policy(id);
                if (!supports(player,id) || !rule.enabled()) clock.remove(id);
                else if (rule.level() > 0) clock.forceLevel(id, rule.level() - 1);
            }
            if (!clock.isEmpty()) {
                Session session = new Session(player, clock);
                Session previous;
                synchronized(sessions){if(inactive())return false;previous=sessions.put(player.getUniqueId(),session);}
                if (previous != null && previous.task != null) previous.task.cancel();
                save(session);
                schedule(session);
            } else player.getPersistentDataContainer().remove(dataKey);
            changed(player);
            restored(player);
            project(player);
            invalidReported.remove(player.getUniqueId());
            return true;
        } catch (IllegalArgumentException error) {
            if(invalidReported.add(player.getUniqueId()))plugin.getLogger().warning("Cannot restore custom effects for " + player.getUniqueId() + ": " + error.getMessage());
            changed(player);
            project(player);
            return false;
        }finally{restoring.remove(player.getUniqueId());
        }
    }

    @EventHandler public void added(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof Player)) {
            // A loaded mob already has its saved data. Do not queue one task per module for ordinary spawns.
            if (inactive() || (Bukkit.isOwnedByCurrentRegion(living) && !living.getPersistentDataContainer().has(dataKey))) return;
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(living).run(plugin, task -> {
                if (!inactive() && living.getPersistentDataContainer().has(dataKey)) restore(living);
            }, null);
        }
    }

    @EventHandler public void unloading(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) if (entity instanceof LivingEntity living && !(living instanceof Player)) detach(living);
    }

    @EventHandler public void removed(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof Player)) detach(living);
    }

    private void detach(LivingEntity entity) {
        if(particles!=null)particles.remove(entity);
        Session session = sessions.get(entity.getUniqueId());
        if (session != null && session.player == entity && sessions.remove(entity.getUniqueId(), session)) {
            if (Bukkit.isOwnedByCurrentRegion(entity)) save(session);
            if (session.task != null) session.task.cancel();
        }
        if (!sessions.containsKey(entity.getUniqueId())){invalidReported.remove(entity.getUniqueId());departed(entity);}
    }

    @EventHandler public void join(PlayerJoinEvent event) { net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getPlayer()).run(plugin, task -> restore(event.getPlayer()), null); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void quit(PlayerQuitEvent event) {
        detach(event.getPlayer());
        plugin.clearEffectHud(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void death(EntityDeathEvent event) {
        var actor=event.getEntity();Session session = sessions.get(actor.getUniqueId());
        if(inactive()||session!=null&&session.player!=actor)return;
        if(actor instanceof Player player){var current=Bukkit.getPlayer(player.getUniqueId());if(current!=null&&current!=player)return;}
        if(session==null){if(!actor.getPersistentDataContainer().has(dataKey))return;}
        else{if(!sessions.remove(actor.getUniqueId(),session))return;if(session.task!=null)session.task.cancel();session.clock.clear();session.active=Map.of();}
        invalidReported.remove(actor.getUniqueId());
        event.getEntity().getPersistentDataContainer().remove(dataKey);
        project(event.getEntity());
        changed(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void milk(PlayerItemConsumeEvent event) {
        if (event.getItem().getType() != Material.MILK_BUCKET) return;
        cure(event.getPlayer());
    }
    public void cure(LivingEntity entity) {
        if(inactive())return;
        if (!Bukkit.isOwnedByCurrentRegion(entity)) {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(plugin, task -> cure(entity), null); return;
        }
        Session session = session(entity);
        if (session != null) for (String id : session.active.keySet()) if (curable(id)) remove(entity, id);
    }

    protected void attribute(LivingEntity player, Attribute attribute, String name, double value) {
        attribute(player, attribute, name, value, AttributeModifier.Operation.ADD_NUMBER);
    }

    protected void attribute(LivingEntity player, Attribute attribute, String name, double value, AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        NamespacedKey key = new NamespacedKey(plugin.namespace(), name);
        AttributeModifier old = instance.getModifier(key);
        if (old != null && old.getAmount() == value && old.getOperation() == operation) return;
        if (old != null) instance.removeModifier(old);
        if (value != 0) instance.addTransientModifier(new AttributeModifier(key, value, operation));
    }

    /** Visit loaded chunks on their own regions, then operate only on entities owned by that callback. */
    protected void nearby(Location origin, double radius, Consumer<Entity> action) {
        nearby(origin, radius, radius, Entity.class, action);
    }

    protected <T extends Entity> void nearby(Location origin, double horizontal, double vertical,
                                             Class<T> type, Consumer<T> action) {
        World world = origin.getWorld();
        double ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        int maxX = (int) Math.floor((ox + horizontal) / 16);
        int maxZ = (int) Math.floor((oz + horizontal) / 16);
        for (int cx = (int) Math.floor((ox - horizontal) / 16); cx <= maxX; cx++) {
            for (int cz = (int) Math.floor((oz - horizontal) / 16); cz <= maxZ; cz++) {
                int x = cx, z = cz;
                if (!world.isChunkLoaded(x, z)) continue;
                net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin, world, x, z, () -> {
                    if (inactive() || !Bukkit.isOwnedByCurrentRegion(world, x, z) || !world.isChunkLoaded(x, z)) return;
                    Chunk chunk = world.getChunkAt(x, z);
                    if (!chunk.isEntitiesLoaded()) return;
                    for (Entity entity : chunk.getEntities()) {
                        if (!type.isInstance(entity) || !Bukkit.isOwnedByCurrentRegion(entity) || !entity.isValid()) continue;
                        if (Math.abs(entity.getX() - ox) <= horizontal && Math.abs(entity.getY() - oy) <= vertical
                                && Math.abs(entity.getZ() - oz) <= horizontal) action.accept(type.cast(entity));
                    }
                });
            }
        }
    }

    public void close() {
        List<Session> retiring;
        synchronized(sessions){if(closed)return;closed=true;retiring=new ArrayList<>(sessions.values());sessions.clear();}
        invalidReported.clear();
        RuntimeException failure=null;
        try{if(particles!=null)particles.close();}catch(RuntimeException error){failure=error;}
        org.bukkit.plugin.Plugin owner = net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
        for (Session session : retiring) {
            if (session.task != null) session.task.cancel();
            Runnable cleanup=()->{
                var current=net.kaleidoscope.lib.api.runtime.ModulePlugin.find(plugin.getName());
                if(plugin.activation()!=activation||current!=null&&current!=plugin||!Bukkit.isOwnedByCurrentRegion(session.player)||!currentEntity(session.player))return;
                save(session);
                session.active = Map.of();
                changed(session.player);
            };
            try{
                if(Bukkit.isOwnedByCurrentRegion(session.player))cleanup.run();
                else if(owner!=null&&owner.isEnabled())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(session.player).run(owner,task->cleanup.run(),null);
            }catch(RuntimeException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
        }
        org.bukkit.event.HandlerList.unregisterAll(this);
        if(failure!=null)throw failure;
    }
}
