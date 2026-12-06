package net.kaleidoscope.cookery.decoration;

import net.kaleidoscope.cookery.plugin.KaleidoscopeCookeryPlugin;
import net.kaleidoscope.cookery.util.InteractGuard;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class LanternStrings implements Listener {
    private static final String DISPLAY_TAG = "kaleidoscopecookery.lantern_string";
    private static final Key STRING = Key.of("kaleidoscopecookery:red_lantern_string");
    private static final Key LAMP = Key.of("show:red_lantern_hanging");
    private static final Key KNOT = Key.of("show:red_lantern_knot");
    private static final NamespacedKey ANCHOR = new NamespacedKey("kaleidoscopecookery", "lantern_anchor");
    private static final NamespacedKey MARK =
            new NamespacedKey("kaleidoscopecookery", "lantern_start");
    private final KaleidoscopeCookeryPlugin plugin;
    private final Path file;
    private final Map<UUID, Link> links = new LinkedHashMap<>();
    private final Map<ChunkKey, List<Entity>> visible = new ConcurrentHashMap<>();

    private record End(UUID world, int x, int y, int z, BlockFace face) {
        Block support(World level) {
            return level.getBlockAt(x, y, z);
        }

        Vector grid() {
            return new Vector(x + face.getModX(), y + face.getModY(), z + face.getModZ());
        }

        Vector point() {
            return new Vector(
                    x + .5 + face.getModX() * .53,
                    y + .5 + face.getModY() * .53,
                    z + .5 + face.getModZ() * .53);
        }

        String write() {
            return world + "," + x + "," + y + "," + z + "," + face.name();
        }

        static End read(String value) {
            String[] t = value.split(",");
            return new End(
                    UUID.fromString(t[0]),
                    Integer.parseInt(t[1]),
                    Integer.parseInt(t[2]),
                    Integer.parseInt(t[3]),
                    BlockFace.valueOf(t[4]));
        }

        boolean on(Block b) {
            return world.equals(b.getWorld().getUID())
                    && x == b.getX()
                    && y == b.getY()
                    && z == b.getZ();
        }
    }

    private record ChunkKey(UUID world, int x, int z) {}

    private record Link(UUID id, End first, End last) {
        boolean touches(ChunkKey k) {
            if (!first.world.equals(k.world)) return false;
            return k.x >= (Math.min(first.x, last.x) - 1 >> 4)
                    && k.x <= (Math.max(first.x, last.x) + 1 >> 4)
                    && k.z >= (Math.min(first.z, last.z) - 1 >> 4)
                    && k.z <= (Math.max(first.z, last.z) + 1 >> 4);
        }

        boolean joins(End a, End b) {
            return first.equals(a) && last.equals(b) || first.equals(b) && last.equals(a);
        }
    }

    public LanternStrings(KaleidoscopeCookeryPlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("lantern-strings.tsv");
        try {
            if (Files.exists(file))
                for (String row : Files.readAllLines(file)) {
                    String[] p = row.split("\t");
                    Link link = new Link(UUID.fromString(p[0]), End.read(p[1]), End.read(p[2]));
                    links.put(link.id, link);
                }
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot load lantern connections", e);
        }
        for (Link link : links.values()) refresh(link);
    }

    private synchronized void save() {
        try {
            Path temp = Files.createTempFile(file.getParent(), "lanterns-", ".tmp");
            try {
                Files.write(
                        temp,
                        links.values().stream()
                                .map(l -> l.id + "\t" + l.first.write() + "\t" + l.last.write())
                                .toList());
                Files.move(
                        temp,
                        file,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot save lantern connections", e);
        }
    }

    private boolean accessible(Player p, End end) {
        World w = p.getWorld();
        if (!w.getUID().equals(end.world)
                || !w.isChunkLoaded(end.x >> 4, end.z >> 4)
                || !Bukkit.isOwnedByCurrentRegion(w, end.x >> 4, end.z >> 4)) return false;
        Block b = end.support(w);
        Block space = b.getRelative(end.face);
        if (!Bukkit.isOwnedByCurrentRegion(space)
                || !w.isChunkLoaded(space.getX() >> 4, space.getZ() >> 4)) return false;
        var player = BukkitAdaptor.adapt(p);
        var world = BukkitAdaptor.adapt(w);
        return b.getBlockData().isFaceSturdy(end.face, org.bukkit.block.BlockSupport.CENTER)
                && space.isPassable()
                && InteractGuard.canInteract(player, world, new BlockPos(end.x, end.y, end.z))
                && InteractGuard.canInteract(
                        player, world, new BlockPos(space.getX(), space.getY(), space.getZ()));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void use(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (block == null || e.useInteractedBlock() == Event.Result.DENY) return;
        Player p = e.getPlayer();
        End end =
                new End(
                        block.getWorld().getUID(),
                        block.getX(),
                        block.getY(),
                        block.getZ(),
                        e.getBlockFace());
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && p.isSneaking() && accessible(p, end)) {
            if (remove(block, end, p.getGameMode() != GameMode.CREATIVE)) e.setCancelled(true);
            return;
        }
        ItemStack held = e.getItem();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK
                || held == null
                || e.useItemInHand() == Event.Result.DENY
                || !STRING.equals(CraftEngineItems.getCustomItemId(held))) return;
        e.setCancelled(true);
        connect(p, end, held, e.getHand());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void useAnchor(PlayerInteractEntityEvent event) {
        End end = anchor(event.getRightClicked());
        if (end == null) return;
        ItemStack held = event.getPlayer().getInventory().getItem(event.getHand());
        if (held == null || !STRING.equals(CraftEngineItems.getCustomItemId(held))) return;
        event.setCancelled(true);
        connect(event.getPlayer(), end, held, event.getHand());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void breakAnchor(EntityDamageByEntityEvent event) {
        End end = anchor(event.getEntity());
        if (end == null || !(event.getDamager() instanceof Player player)) return;
        event.setCancelled(true);
        if (accessible(player, end)) remove(end.support(player.getWorld()), end, player.getGameMode() != GameMode.CREATIVE);
    }

    private static End anchor(Entity entity) {
        if (!(entity instanceof Interaction)) return null;
        String value = entity.getPersistentDataContainer().get(ANCHOR, PersistentDataType.STRING);
        return value == null ? null : End.read(value);
    }

    private void connect(Player p, End end, ItemStack held, EquipmentSlot hand) {
        if (!accessible(p, end)) return;
        var meta = held.getItemMeta();
        String marker = meta.getPersistentDataContainer().get(MARK, PersistentDataType.STRING);
        End start = null;
        try {
            if (marker != null) start = End.read(marker);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {
        }
        if (start == null || !start.world.equals(end.world) || !accessible(p, start)) {
            meta.getPersistentDataContainer().set(MARK, PersistentDataType.STRING, end.write());
            held.setItemMeta(meta);
            p.getInventory().setItem(hand, held);
            p.sendActionBar(
                    net.kyori.adventure.text.Component.translatable(
                            "kaleidoscopecookery.lantern.second"));
            return;
        }
        double distance = start.grid().distanceSquared(end.grid());
        if (distance < 1 || distance > 256) {
            p.sendActionBar(
                    net.kyori.adventure.text.Component.translatable(
                            "kaleidoscopecookery.lantern.distance"));
            return;
        }
        Link link = new Link(UUID.randomUUID(), start, end);
        synchronized (this) {
            for (Link existing : links.values()) if (existing.joins(start, end)) return;
            links.put(link.id, link);
            try {
                save();
            } catch (RuntimeException failure) {
                links.remove(link.id);
                throw failure;
            }
        }
        meta.getPersistentDataContainer().remove(MARK);
        held.setItemMeta(meta);
        if (p.getGameMode() != GameMode.CREATIVE) held.setAmount(held.getAmount() - 1);
        p.getInventory().setItem(hand, held);
        refresh(link);
        p.getWorld().playSound(end.support(p.getWorld()).getLocation(), "minecraft:entity.leash_knot.place", 1, 1);
    }

    private boolean remove(Block support, End exact, boolean drop) {
        List<Link> removed;
        synchronized (this) {
            removed =
                    links.values().stream()
                            .filter(
                                    l ->
                                            exact == null
                                                    ? l.first.on(support) || l.last.on(support)
                                                    : l.first.equals(exact) || l.last.equals(exact))
                            .toList();
            if (removed.isEmpty()) return false;
            removed.forEach(l -> links.remove(l.id));
            try {
                save();
            } catch (RuntimeException failure) {
                removed.forEach(l -> links.put(l.id, l));
                throw failure;
            }
        }
        for (Link l : removed) {
            refresh(l);
            var string = InventoryUtils.createOrEmpty(STRING);
            if (drop && !string.isEmpty())
                support.getWorld()
                        .dropItemNaturally(
                                support.getLocation().add(.5, .8, .5),
                                ItemStackUtils.getBukkitStack(string));
        }
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broken(BlockBreakEvent e) {
        remove(e.getBlock(), null, e.getPlayer().getGameMode() != GameMode.CREATIVE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void blown(EntityExplodeEvent e) {
        e.blockList().forEach(b -> remove(b, null, true));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void blown(BlockExplodeEvent e) {
        e.blockList().forEach(b -> remove(b, null, true));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void pushed(BlockPistonExtendEvent e) {
        e.getBlocks().forEach(b -> remove(b, null, true));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void pulled(BlockPistonRetractEvent e) {
        e.getBlocks().forEach(b -> remove(b, null, true));
    }

    @EventHandler
    public void loaded(ChunkLoadEvent e) {
        Chunk c = e.getChunk();
        ChunkKey key = new ChunkKey(c.getWorld().getUID(), c.getX(), c.getZ());
        synchronized (this) {
            if (links.values().stream().noneMatch(l -> l.touches(key))) return;
        }
        schedule(c.getWorld(), key);
    }

    @EventHandler
    public void unloaded(ChunkUnloadEvent e) {
        clear(new ChunkKey(e.getWorld().getUID(), e.getChunk().getX(), e.getChunk().getZ()));
    }

    private void refresh(Link link) {
        World w = Bukkit.getWorld(link.first.world);
        if (w == null) return;
        for (int x = (Math.min(link.first.x, link.last.x) - 1) >> 4;
                x <= (Math.max(link.first.x, link.last.x) + 1) >> 4;
                x++) {
            for (int z = (Math.min(link.first.z, link.last.z) - 1) >> 4;
                    z <= (Math.max(link.first.z, link.last.z) + 1) >> 4;
                    z++) {
                if (w.isChunkLoaded(x, z)) schedule(w, new ChunkKey(w.getUID(), x, z));
            }
        }
    }

    private void schedule(World w, ChunkKey key) {
        Bukkit.getRegionScheduler()
                .run(
                        plugin,
                        w,
                        key.x,
                        key.z,
                        task -> {
                            if (!w.isChunkLoaded(key.x, key.z)) return;
                            clear(key);
                            for (Entity entity : w.getChunkAt(key.x, key.z).getEntities()) {
                                if (entity.getScoreboardTags().contains(DISPLAY_TAG))
                                    entity.remove();
                            }
                            List<Link> snapshot;
                            synchronized (this) {
                                snapshot =
                                        links.values().stream()
                                                .filter(l -> l.touches(key))
                                                .toList();
                            }
                            if (snapshot.isEmpty()) return;
                            List<Entity> rendered = new ArrayList<>();
                            Set<End> ends = new LinkedHashSet<>();
                            for (Link link : snapshot) {
                                ends.add(link.first());
                                ends.add(link.last());
                                draw(w, key, link, rendered);
                            }
                            for (End end : ends) drawAnchor(w, key, end, rendered);
                            visible.put(key, rendered);
                        });
    }

    private void clear(ChunkKey key) {
        List<Entity> entities = visible.remove(key);
        if (entities != null) entities.forEach(Entity::remove);
    }

    public void close() {
        for (var group : visible.values())
            for (var display : group) {
                if (Bukkit.isOwnedByCurrentRegion(display)) display.remove();
                // Nonpersistent displays on another region disappear when it unloads.
                // A subsequent enable removes marked remnants before rendering the saved
                // connections.
            }
        visible.clear();
    }

    private static boolean in(ChunkKey key, Vector pos) {
        return (pos.getBlockX() >> 4) == key.x && (pos.getBlockZ() >> 4) == key.z;
    }

    private void drawAnchor(World world, ChunkKey chunk, End end, List<Entity> out) {
        var model = InventoryUtils.createOrEmpty(KNOT);
        if (model.isEmpty()) return;
        Vector normal = new Vector(end.face().getModX(), end.face().getModY(), end.face().getModZ());
        Vector center = end.point().add(normal.clone().multiply(.065));
        if (!in(chunk, center)) return;
        var location = center.toLocation(world);
        var rotation = new Quaternionf().rotationTo(0, 1, 0, normal.toVector3f().x, normal.toVector3f().y, normal.toVector3f().z);
        out.add(world.spawn(location, ItemDisplay.class, display -> {
            display.setPersistent(false);
            display.addScoreboardTag(DISPLAY_TAG);
            display.setItemStack(ItemStackUtils.getBukkitStack(model));
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setTransformationMatrix(new Matrix4f().rotate(rotation).translate(0, .40625f, 0));
        }));
        out.add(world.spawn(location.clone().subtract(0, .14, 0), Interaction.class, hitbox -> {
            hitbox.setPersistent(false);
            hitbox.setInteractionHeight(.28f);
            hitbox.setInteractionWidth(.28f);
            hitbox.setResponsive(true);
            hitbox.addScoreboardTag(DISPLAY_TAG);
            hitbox.getPersistentDataContainer().set(ANCHOR, PersistentDataType.STRING, end.write());
        }));
    }

    private void draw(World w, ChunkKey key, Link l, List<Entity> out) {
        Vector start = l.first.point(), delta = l.last.point().subtract(start);
        double h = Math.hypot(delta.getX(), delta.getZ()),
                sag = h < .05 ? 0 : Math.min(2.4, h * .12 + .15);
        int segments = Math.clamp((int) Math.ceil(delta.length() * 3), 8, 48);
        List<Vector> points = new ArrayList<>();
        double length = 0;
        for (int i = 0; i <= segments; i++) {
            double t = (double) i / segments;
            Vector p =
                    start.clone()
                            .add(delta.clone().multiply(t))
                            .add(new Vector(0, -4 * sag * t * (1 - t), 0));
            points.add(p);
            if (i > 0) length += p.distance(points.get(i - 1));
        }
        int lamps = Math.max(1, (int) (length / 1.25));
        double next = (length - (lamps - 1) * 1.25) * .5, walked = 0;
        var hanging = InventoryUtils.createOrEmpty(LAMP);
        var model = hanging.isEmpty() ? InventoryUtils.createOrEmpty(Key.of("kaleidoscopecookery:red_lantern")) : hanging;
        for (int i = 1; i < points.size(); i++) {
            Vector a = points.get(i - 1), direction = points.get(i).clone().subtract(a);
            float distance = (float) direction.length();
            Vector middle = a.clone().add(direction.clone().multiply(.5));
            if (in(key, middle))
                out.add(
                        w.spawn(
                                middle.toLocation(w),
                                BlockDisplay.class,
                                display -> {
                                    display.setPersistent(false);
                                    display.addScoreboardTag(DISPLAY_TAG);
                                    display.setBlock(Material.DARK_OAK_WOOD.createBlockData());
                                    display.setTransformationMatrix(
                                            new Matrix4f()
                                                    .rotateTowards(
                                                            direction.toVector3f().normalize(),
                                                            Math.abs(direction.getY() / distance)
                                                                            > .99
                                                                    ? new Vector3f(1, 0, 0)
                                                                    : new Vector3f(0, 1, 0))
                                                    .scale(.035f, .035f, distance + .005f)
                                                    .translate(-.5f, -.5f, -.5f));
                                }));
            while (next <= walked + distance && !model.isEmpty()) {
                Vector p =
                        a.clone()
                                .add(direction.clone().multiply((next - walked) / distance))
                                .subtract(new Vector(0, .23, 0));
                if (in(key, p))
                    out.add(
                            w.spawn(
                                    p.toLocation(w),
                                    ItemDisplay.class,
                                    display -> {
                                        display.setPersistent(false);
                                        display.addScoreboardTag(DISPLAY_TAG);
                                        display.setItemStack(ItemStackUtils.getBukkitStack(model));
                                        display.setItemDisplayTransform(
                                                ItemDisplay.ItemDisplayTransform.NONE);
                                        display.setBrightness(new Display.Brightness(15, 15));
                                        display.setTransformationMatrix(new Matrix4f().scale(.6f));
                                    }));
                next += 1.25;
            }
            walked += distance;
        }
    }
}
