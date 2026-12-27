package com.dirges.kaleidoscope.cookery.milestones;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import com.dirges.kaleidoscope.cookery.kitchen.ItemTags;
import net.kaleidoscope.lib.api.advancement.AdvancementService;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Kitchen conditions; Lib owns the advancement backend and localization. */
public final class UltimateAdvancementIntegration implements AdvancementTracker, Listener {
    public static final String NAMESPACE = "kaleidoscopecookery";
    private final KaleidoscopeCookeryPlugin plugin;
    private final AdvancementService api;
    private final AdvancementCatalog catalog = AdvancementCatalog.load();
    private final Map<UUID, Set<AdvancementCatalog.Match>> pending = new ConcurrentHashMap<>();
    private final Map<UUID, Attack> attacks = new ConcurrentHashMap<>();
    private volatile State state;
    private volatile boolean closed;
    private record Attack(UUID target, boolean knife, long time) {}

    private record State(AdvancementService.Session tab, Set<AdvancementCatalog.Match> targets,
                         Map<String, List<AdvancementCatalog.Match>> inventory,
                         Map<String, List<AdvancementCatalog.Match>> events,
                         Map<String, List<AdvancementCatalog.Match>> kills, Set<String> knives) {}

    public UltimateAdvancementIntegration(KaleidoscopeCookeryPlugin plugin) {
        this.plugin = plugin;
        this.api = plugin.context().advancements();
        plugin.context().registerListener(this);
    }

    @Override
    public synchronized void reload() {
        if (closed) return;
        Set<String> available = new HashSet<>();
        CraftEngineItems.loadedItems().keySet().forEach(key -> available.add(key.asString()));
        for (Material material : Material.values()) {
            if (!material.isLegacy() && material.isItem()) available.add(material.getKey().toString());
        }
        AdvancementCatalog.Plan plan = catalog.plan(available,
                Set.copyOf(plugin.getConfig().getStringList("advancements.disabled")));
        State old = state;
        state = null;
        if (old != null) old.tab().close();
        if (plan.definitions().isEmpty()) {
            plugin.getLogger().warning("成就入口所需物品未加载，跳过注册森罗厨房成就。");
            return;
        }
        Map<String, Integer> depths = new HashMap<>();
        Set<String> knives = new HashSet<>();
        Set<AdvancementCatalog.Match> targets = new HashSet<>();
        List<AdvancementService.Node> nodes = new ArrayList<>();
        int row = 0;
        for (AdvancementCatalog.Definition definition : plan.definitions().values()) {
            String id=definition.id(), parent=plan.parents().get(id);
            int depth=parent==null?0:depths.get(parent)+1; depths.put(id,depth);
            String iconId=available.contains(definition.icon())?definition.icon():definition.criteria().values().stream()
                    .flatMap(c->c.items().stream()).filter(available::contains).findFirst().orElse("minecraft:paper");
            nodes.add(new AdvancementService.Node(id,parent,icon(iconId),definition.title(),definition.description(),
                    definition.titleKey(),definition.descriptionKey(),AdvancementService.Frame.valueOf(definition.frame().toUpperCase(java.util.Locale.ROOT)),
                    definition.showToast(),definition.announceChat(),definition.hidden(),definition.groups(),depth,row++));
            for(int group=0;group<definition.groups();group++)targets.add(new AdvancementCatalog.Match(id,group));
            definition.criteria().values().stream().filter(c->c.type().equals("kill")).forEach(c->knives.addAll(c.items()));
        }
        var session=api.register(NAMESPACE,nodes,this::loadPlayer);
        plugin.getLogger().info("Registered "+nodes.size()+" UltimateAdvancementAPI definitions.");
        state=new State(session,Set.copyOf(targets),AdvancementCatalog.index(plan,"inventory"),
                AdvancementCatalog.index(plan,"event"),AdvancementCatalog.index(plan,"kill"),Set.copyOf(knives));
        plugin.getServer().getOnlinePlayers().forEach(this::loadPlayer);
    }

    private static ItemStack icon(String id) {
        if (id.startsWith("minecraft:")) {
            Material material = Material.matchMaterial(id);
            if (material == null) throw new IllegalArgumentException("Unknown icon " + id);
            return new ItemStack(material);
        }
        var item = InventoryUtils.createOrEmpty(Key.of(id));
        if (item.isEmpty()) throw new IllegalStateException("Missing custom icon " + id);
        return ItemStackUtils.getBukkitStack(item.minecraftItem());
    }

    @Override
    public void recordEvent(Player player, String event) {
        State current = state;
        if (current != null) award(player, current.events().getOrDefault(event, List.of()));
    }

    private void award(Player player, List<AdvancementCatalog.Match> matches) {
        if (matches.isEmpty() || closed) return;
        FoliaUtil.runEntity(player, () -> awardOnPlayerThread(player, matches));
    }

    private synchronized void awardOnPlayerThread(Player player, List<AdvancementCatalog.Match> matches) {
        State current = state;
        if (current == null || closed || !player.isOnline()) return;
        if (!current.tab().loaded(player)) {
            pending.computeIfAbsent(player.getUniqueId(), ignored -> ConcurrentHashMap.newKeySet()).addAll(matches);
            return;
        }
        for (AdvancementCatalog.Match match : matches) {
            // A third-party progression listener may rebuild the tree during a grant.
            State latest = state;
            if (latest == null) return;
            if (latest.targets().contains(match)) latest.tab().grant(player,match.advancement(),match.group());
        }
    }

    private void inspectItem(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        State current = state;
        if (current == null) return;
        Key customId = CraftEngineItems.getCustomItemId(stack);
        String id = customId == null ? stack.getType().getKey().toString() : customId.asString();
        award(player, current.inventory().getOrDefault(id, List.of()));
    }

    private void loadPlayer(Player player) {
        FoliaUtil.runEntity(player, () -> {
            State current = state;
            if (current == null || closed || !player.isOnline() || !current.tab().loaded(player)) return;
            synchronized (this) {
                if (state != current || closed) return;
                current.tab().show(player);
            }
            for (ItemStack stack : player.getInventory().getContents()) inspectItem(player, stack);
            Set<AdvancementCatalog.Match> queued = pending.remove(player.getUniqueId());
            if (queued != null) award(player, new ArrayList<>(queued));
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventory(PlayerInventorySlotChangeEvent event) { inspectItem(event.getPlayer(), event.getNewItemStack()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        State current = state;
        if (current == null) return;
        if (!event.willAttack()) {
            attacks.remove(event.getPlayer().getUniqueId());
            return;
        }
        // Capture the weapon on the attacker's region; a later weapon swap cannot affect the kill.
        ItemStack weapon = event.getPlayer().getInventory().getItemInMainHand();
        Key id = CraftEngineItems.getCustomItemId(weapon);
        boolean knife = (id != null && current.knives().contains(id.asString()))
                || ItemTags.instance().matches(Key.of("kaleidoscopecookery:kitchen_knife"), BukkitItemManager.instance().wrap(weapon));
        attacks.put(event.getPlayer().getUniqueId(), new Attack(event.getAttacked().getUniqueId(), knife, System.nanoTime()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        State current = state;
        if (killer == null || current == null || !(event.getEntity().getLastDamageCause() instanceof EntityDamageByEntityEvent damage)
                || damage.getDamager() != killer) return;
        String entityType = event.getEntity().getType().getKey().toString();
        List<AdvancementCatalog.Match> matches = current.kills().getOrDefault(entityType, List.of());
        if (matches.isEmpty()) return;
        Attack attack = attacks.get(killer.getUniqueId());
        if (attack != null && attack.knife() && System.nanoTime() - attack.time() < java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
                && (attack.target().equals(event.getEntity().getUniqueId())
                || damage.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK)) {
            award(killer, matches);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
        attacks.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public synchronized void close() {
        closed = true;
        State old = state;
        state = null;
        pending.clear();
        attacks.clear();
        HandlerList.unregisterAll(this);
        if (old != null) old.tab().close();
    }
}
