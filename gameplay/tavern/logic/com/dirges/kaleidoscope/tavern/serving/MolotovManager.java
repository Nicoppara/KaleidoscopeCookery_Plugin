package com.dirges.kaleidoscope.tavern.serving;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Native throwable physics plus an owned display passenger, without vanilla snowball hit damage. */
public final class MolotovManager implements Listener, AutoCloseable {
    private static final NamespacedKey MARKER = key("molotov_projectile"), ALLOWED = key("molotov_hit_allowed"), DONE = key("molotov_detonated");
    private static final NamespacedKey PLAYER = key("molotov_player"), BODY = key("molotov_body"), ORIGINAL = key("molotov_original");
    public record Launch(boolean launched, boolean consume) { }
    private static final class Flight {
        final Snowball projectile;
        volatile ItemDisplay body;
        volatile ScheduledTask task;
        Flight(Snowball projectile) { this.projectile = projectile; }
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final MolotovFire fire;
    private NativeMolotovHitBridge nativeHit;
    private final Map<UUID, Flight> flights = new ConcurrentHashMap<>();
    private final Object lifecycle = new Object();
    private volatile boolean closed;
    public MolotovManager(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; fire = new MolotovFire(plugin); }
    private static NamespacedKey key(String path) { return new NamespacedKey("kaleidoscope_tavern", path); }
    public static boolean marked(Entity entity) { return entity instanceof Snowball && entity.getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE); }
    private static UUID player(Snowball projectile) {
        String value = projectile.getPersistentDataContainer().get(PLAYER, PersistentDataType.STRING);
        return value == null ? null : UUID.fromString(value);
    }
    public void start() {
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
        nativeHit = new NativeMolotovHitBridge(projectile -> { if (!closed && plugin.isEnabled()) nativeHit(projectile); });
        com.dirges.kaleidoscope.runtime.util.LoadedEntityScanner.scan(plugin,entity->{if(!closed&&(entity instanceof Snowball||entity instanceof ItemDisplay))restore(entity);});
    }
    public Launch launch(LivingEntity player, ItemStack original) {
        return launch(player, original, () -> true);
    }
    public Launch launch(LivingEntity player, ItemStack original, java.util.function.BooleanSupplier unchanged) {
        if (closed) return new Launch(false, false);
        if (!Items.id(original).equals("kaleidoscope_tavern:molotov")) throw new IllegalArgumentException("A molotov launch requires its original item");
        if (!Bukkit.isOwnedByCurrentRegion(player)) throw new IllegalStateException("Launch molotovs on the shooter's entity scheduler");
        Location location = player.getEyeLocation().subtract(0, .1, 0);
        if (!TavernProtection.allowed(player,player.getLocation()) || !TavernProtection.allowed(player,location))
            return new Launch(false,false);
        Snowball projectile = create(location, original, player instanceof Player ? player.getUniqueId() : null, player);
        if (projectile == null) return new Launch(false, false);
        if (!unchanged.getAsBoolean()) { discard(projectile); return new Launch(false, false); }
        boolean consume = true;
        if (player instanceof Player human) {
            var event = new PlayerLaunchProjectileEvent(human, original.asOne(), projectile);
            if (!event.callEvent()) { discard(projectile); return new Launch(false, false); }
            consume = event.shouldConsume();
        }
        if (!projectile.isValid() || closed || !unchanged.getAsBoolean()
                || !Bukkit.isOwnedByCurrentRegion(player) || !Bukkit.isOwnedByCurrentRegion(projectile)
                || !TavernProtection.allowed(player,player.getLocation()) || !TavernProtection.allowed(player,projectile.getLocation())
                || !ensureBody(projectile) || !unchanged.getAsBoolean()) { discard(projectile); return new Launch(false, false); }
        track(projectile);
        return new Launch(true, consume);
    }
    public void stationary(Location location, ProjectileSource actor) {
        if (!TavernProtection.allowed(actor,location)) return;
        ItemStack original = Items.create("kaleidoscope_tavern:molotov", 1);
        Snowball projectile = original == null ? null : create(location, original, actor instanceof Player player ? player.getUniqueId() : null, null);
        if (projectile == null) return;
        if (closed || !ensureBody(projectile)) { discard(projectile); return; }
        track(projectile);
    }
    public boolean launchFromBlock(Location location,ItemStack original,org.bukkit.util.Vector velocity,java.util.function.BooleanSupplier unchanged) {
        if(closed||!Bukkit.isOwnedByCurrentRegion(location)||!unchanged.getAsBoolean()||!Items.id(original).equals("kaleidoscope_tavern:molotov"))return false;
        if(!TavernProtection.allowed(null,location))return false;
        Snowball projectile=create(location,original,null,null,velocity);
        if(projectile==null)return false;
        if(closed||!unchanged.getAsBoolean()||!ensureBody(projectile)||!unchanged.getAsBoolean()){discard(projectile);return false;}
        track(projectile);return true;
    }
    private Snowball create(Location location, ItemStack original, UUID owner, LivingEntity shooter) {
        return create(location,original,owner,shooter,null);
    }
    private Snowball create(Location location,ItemStack original,UUID owner,LivingEntity shooter,org.bukkit.util.Vector velocity) {
        ItemStack blank = Items.create("show:kaleidoscope_tavern/molotov_carrier", 1);
        ItemStack model = Items.create("show:kaleidoscope_tavern/drink/molotov/1", 1);
        if (blank == null || model == null) { plugin.getLogger().warning("Molotov CE render helpers are unavailable; reload the updated content pack."); return null; }
        byte[] stored = original.asOne().serializeAsBytes();
        if (stored.length > 2_097_152) throw new IllegalArgumentException("Molotov item data is too large");
        Snowball projectile = location.getWorld().spawn(location, Snowball.class, snowball -> {
            var data = snowball.getPersistentDataContainer(); data.set(MARKER, PersistentDataType.BYTE, (byte) 1);
            data.set(ORIGINAL, PersistentDataType.BYTE_ARRAY, stored);
            if (owner != null) data.set(PLAYER, PersistentDataType.STRING, owner.toString());
            snowball.setItem(blank); snowball.setSilent(true); snowball.setPersistent(true);
            if (shooter != null) { snowball.setShooter(shooter); NativeMolotov.shoot(snowball, shooter); }
            else if(velocity!=null)snowball.setVelocity(velocity);
        });
        return projectile.isValid() ? projectile : null;
    }
    private boolean ensureBody(Snowball projectile) {
        if (closed) return false;
        for (Entity passenger : projectile.getPassengers()) if (passenger instanceof ItemDisplay body && Bukkit.isOwnedByCurrentRegion(body) && belongs(body, projectile)) {
            Flight flight = flights.get(projectile.getUniqueId()); if (flight != null) flight.body = body;
            return true;
        }
        ItemStack model = Items.create("show:kaleidoscope_tavern/drink/molotov/1", 1);
        if (model == null) return false;
        Location location = projectile.getLocation(); location.setYaw(0); location.setPitch(0);
        ItemDisplay body = location.getWorld().spawn(location, ItemDisplay.class, display -> {
            display.getPersistentDataContainer().set(BODY, PersistentDataType.STRING, projectile.getUniqueId().toString());
            display.setItemStack(model); display.setPersistent(true); display.setGravity(false); display.setInvulnerable(true);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setInterpolationDuration(1); display.setInterpolationDelay(0); display.setTeleportDuration(1);
            display.setViewRange(1); display.setDisplayWidth(1); display.setDisplayHeight(1);
            pose(projectile, display);
        });
        if (!body.isValid() || closed || !projectile.addPassenger(body)) { if (body.isValid()) body.remove(); return false; }
        Flight flight = flights.get(projectile.getUniqueId()); if (flight != null) flight.body = body;
        return true;
    }
    private static void pose(Snowball projectile, ItemDisplay body) {
        float angle = (projectile.getTicksLived() % 180) * (float) Math.PI / 180;
        var rotation = new Quaternionf().rotateY(angle * 20).rotateX(angle * 14);
        body.setRotation(0, 0);
        // Source block rendering raises the rotation center by half of its 0.5 scale.
        body.setTransformation(new Transformation(new Vector3f(0,.25f,0), rotation, new Vector3f(.5f), new Quaternionf()));
        body.setInterpolationDelay(0);
    }
    private static boolean belongs(ItemDisplay body, Snowball projectile) { return projectile.getUniqueId().toString().equals(body.getPersistentDataContainer().get(BODY, PersistentDataType.STRING)); }
    private void track(Snowball projectile) {
        synchronized (lifecycle) {
            if (closed || !projectile.isValid()) return;
            flights.computeIfAbsent(projectile.getUniqueId(), id -> {
                Flight flight = new Flight(projectile);
                flight.task = net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(projectile).runAtFixedRate(plugin, task -> {
                    if (closed || !projectile.isValid()) { task.cancel(); return; }
                    if (!ensureBody(projectile)) return;
                    for (Entity passenger : projectile.getPassengers()) if (passenger instanceof ItemDisplay body && Bukkit.isOwnedByCurrentRegion(body)
                            && belongs(body, projectile)) { flight.body = body; pose(projectile, body); }
                }, null, 1, 1);
                return flight.task == null ? null : flight;
            });
        }
    }
    private void restore(Entity entity) {
        if (closed || !(entity instanceof Snowball || entity instanceof ItemDisplay)) return;
        if (!Bukkit.isOwnedByCurrentRegion(entity)) { net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity).run(plugin, task -> restore(entity), null); return; }
        if (marked(entity)) track((Snowball) entity);
        else if (entity instanceof ItemDisplay body && body.getPersistentDataContainer().has(BODY)) {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(body).runDelayed(plugin, task -> {
                if (!body.isValid()) return;
                Entity vehicle = body.getVehicle();
                if (vehicle instanceof Snowball snowball && marked(snowball) && belongs(body, snowball)) track(snowball);
                else body.remove();
            }, null, 2);
        }
    }
    @EventHandler(priority = EventPriority.MONITOR) public void added(EntityAddToWorldEvent event) { restore(event.getEntity()); }
    @EventHandler(priority = EventPriority.MONITOR) public void loaded(EntitiesLoadEvent event) { for (Entity entity : event.getEntities()) restore(entity); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void collision(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Snowball ball) || !marked(ball)) return;
        var target=event.getHitBlock()!=null ? event.getHitBlock().getLocation()
                : event.getHitEntity()!=null ? event.getHitEntity().getLocation() : ball.getLocation();
        boolean permit=!event.isCancelled() && TavernProtection.allowedOwner(player(ball),target);
        ball.getPersistentDataContainer().set(ALLOWED,PersistentDataType.BYTE,(byte)(permit?1:0));
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void removed(EntityRemoveEvent event) {
        if (!marked(event.getEntity()) || event.getCause() == EntityRemoveEvent.Cause.HIT && !closed) return;
        Flight flight = flights.remove(event.getEntity().getUniqueId());
        if (flight == null) return;
        if (flight.task != null) flight.task.cancel();
        if (event.getCause() != EntityRemoveEvent.Cause.UNLOAD && flight.body != null) {
            var owner = closed ? net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine") : plugin;
            if (owner != null && owner.isEnabled()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(flight.body).run(owner, task -> { if (flight.body.isValid()) flight.body.remove(); }, null);
        }
    }
    /** Called after native onHit finishes, so projectile block behaviors and cancellation already ran. */
    public void nativeHit(Projectile raw) {
        if (closed || !(raw instanceof Snowball projectile) || !marked(projectile)) return;
        var data = projectile.getPersistentDataContainer();
        boolean allowed = data.getOrDefault(ALLOWED, PersistentDataType.BYTE, (byte) 0) == 1 && !data.has(DONE);
        data.set(DONE, PersistentDataType.BYTE, (byte) 1);
        Flight flight = flights.remove(projectile.getUniqueId());
        if (flight != null) {
            if (flight.task != null) flight.task.cancel();
            if (flight.body != null && flight.body.isValid() && Bukkit.isOwnedByCurrentRegion(flight.body)) flight.body.remove();
        }
        if (allowed) fire.ignite(projectile, player(projectile), NativeMolotov.facing(projectile), projectile.getLocation());
    }
    private void discard(Snowball projectile) {
        for (Entity passenger : projectile.getPassengers()) if (passenger instanceof ItemDisplay && passenger.getPersistentDataContainer().has(BODY) && Bukkit.isOwnedByCurrentRegion(passenger)) passenger.remove();
        if (projectile.isValid()) projectile.remove();
    }
    @Override public void close() {
        List<Flight> closing;
        synchronized (lifecycle) {
            if (closed) return;
            closed = true; closing = List.copyOf(flights.values()); flights.clear();
        }
        fire.close();
        var schedulerOwner = net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
        for (Flight flight : closing) {
            if (flight.task != null) flight.task.cancel();
            if (schedulerOwner != null && schedulerOwner.isEnabled()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(flight.projectile).run(schedulerOwner, task -> {
                if (!flight.projectile.isValid()) return;
                byte[] stored = flight.projectile.getPersistentDataContainer().get(ORIGINAL, PersistentDataType.BYTE_ARRAY);
                ItemStack returned = null;
                try { if (stored != null && stored.length > 0 && stored.length <= 2_097_152) returned = ItemStack.deserializeBytes(stored).asOne(); }
                catch (RuntimeException error) { plugin.getLogger().warning("Invalid saved molotov stack during disable; returning the default item."); }
                if (returned == null || !Items.id(returned).equals("kaleidoscope_tavern:molotov")) returned = Items.create("kaleidoscope_tavern:molotov", 1);
                Location location = flight.projectile.getLocation();
                discard(flight.projectile);
                if (returned != null) location.getWorld().dropItem(location, returned);
            }, null);
            if (schedulerOwner != null && schedulerOwner.isEnabled() && flight.body != null)
                net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(flight.body).run(schedulerOwner, task -> { if (flight.body.isValid()) flight.body.remove(); }, null);
        }
        if (nativeHit != null) nativeHit.close();
    }
}
