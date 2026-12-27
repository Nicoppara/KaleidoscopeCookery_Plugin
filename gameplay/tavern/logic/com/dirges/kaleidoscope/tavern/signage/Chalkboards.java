package com.dirges.kaleidoscope.tavern.signage;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.SingleItemLootEntryContainer;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** CE owns placement, tracking and drops; three blank boards share a persisted large-board group. */
public final class Chalkboards implements Listener,AutoCloseable {
    private record Cell(UUID world,int x,int y,int z,int facing) {
        Cell along(int distance) {
            if (distance == 0) return this;
            int step = facing < 2 ? -distance : distance;
            return (facing & 1) == 0 ? new Cell(world, x + step, y, z, facing)
                    : new Cell(world, x, y, z + step, facing);
        }
    }

    private static final String GROUP_KEY = "kaleidoscope_tavern:chalkboard_group";
    private record Group(UUID id, Cell center) {}
    private final Map<Cell, Board> boards = new ConcurrentHashMap<>();
    private final KaleidoscopeTavernPlugin plugin;
    private final long activation;
    private volatile boolean closed;

    public Chalkboards(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
        activation = plugin.activation();
    }

    public Furniture textAnchor(Furniture furniture) {
        Board board = furniture.controller.get(Board.class, 0);
        if (board == null || !board.live()) return null;
        Group row = board.scope;
        if (row == null) return furniture;
        Board middle = boards.get(row.center);
        if (middle == null || !row.equals(middle.scope) || !middle.owned()
                || !middle.furniture().currentVariant().name().endsWith("middle")) return null;
        var members = board.members();
        if (members.size() != 3) return null;
        for (Board member : members) if (!member.owned()) return null;
        return middle.furniture();
    }

    public FurnitureBehaviorTemplate template(FurnitureDefinition definition){return new FurnitureBehaviorTemplate(definition){@Override public FurnitureController createController(Furniture furniture){return new Board(furniture);}};}
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breaking(FurnitureBreakEvent event) {
        Board board = event.furniture().controller.get(Board.class, 0);
        if (board == null) return;
        if (!board.live()) {
            event.setCancelled(true);
            return;
        }
        for (Board member : board.members()) {
            if (member.permitted(event.player(), Action.BREAK)) continue;
            event.setCancelled(true);
            break;
        }
    }

    private final class Board extends FurnitureController {
        private Cell cell;
        private UUID group;
        private volatile Group scope;
        private String invalidGroup="";
        private boolean joining=true,removing,pendingPlacement;
        private List<Item> extras=List.of();
        Board(Furniture furniture){super(furniture);}
        private Location location(){return ((BukkitFurniture)furniture).location();}
        private boolean wall(){return furniture.currentVariant().name().startsWith("wall");}
        private Cell currentCell(){
            Location at=location();int facing=Math.floorMod(Math.round(at.getYaw()/90f),4),x=at.getBlockX(),z=at.getBlockZ();
            if(wall()){if(facing==1||facing==3)x=(int)Math.round(at.getX())-(facing==1?1:0);else z=(int)Math.round(at.getZ())-(facing==2?1:0);}
            return new Cell(at.getWorld().getUID(),x,at.getBlockY(),z,facing);
        }
        private boolean owned(){return !closed&&Bukkit.isOwnedByCurrentRegion((Entity)furniture.metaDataEntity.platformEntity());}
        private boolean live(){
            if(!owned()||!furniture.isValid())return false;
            Cell current=currentCell();
            if(!current.equals(cell)){onUnload();register();}else if(boards.get(cell)==null)register();
            return cell!=null&&boards.get(cell)==this;
        }
        private boolean aligned(){float yaw=location().getYaw();return Math.abs(yaw-Math.round(yaw/90f)*90f)<.01f;}
        private void refreshScope() {
            if (group == null || cell == null) {
                scope = null;
                return;
            }
            String variant = furniture.currentVariant().name();
            int offset = variant.endsWith("left") ? -1 : variant.endsWith("right") ? 1 : 0;
            scope = new Group(group, cell.along(offset));
        }

        private void register() {
            if (!owned()) return;
            cell = currentCell();
            refreshScope();
            synchronized (boards) {
                if (!closed) boards.put(cell, this);
            }
        }

        @Override public void onLoad() {
            register();
            if (scope != null) ModuleTasks.entity((Entity) furniture.metaDataEntity.platformEntity())
                    .runDelayed(plugin, task -> repairGroup(), null, 20);
        }

        @Override public void onUnload() {
            if (cell != null) boards.remove(cell, this);
        }

        @Override public void onPlace(Player player){
            pendingPlacement=true;
            joining=player==null||!((org.bukkit.entity.Player)player.platformPlayer()).isSneaking();
            ModuleTasks.entity((Entity)furniture.metaDataEntity.platformEntity()).run(plugin,task->{if(live()){pendingPlacement=false;join(player);}},null);
        }
        @Override public void loadCustomDataFromItem(Item item){pendingPlacement=false;register();}
        private boolean blank(){var current=TextBoards.board(furniture);if(current!=null&&!current.data().text().isBlank())return false;Item item=furniture.sourceItem();if(item==null)return true;Object text=item.getTagAsJava("text"),blockText=item.getTagAsJava("BlockEntityTag","text");return empty(text)&&empty(blockText);}
        private boolean empty(Object text){return text==null||text instanceof String value&&value.isBlank();}
        // Resolve the three possible positions directly. An unloaded board cannot leave a
        // stale membership in a second, independently updated index.
        private List<Board> members() {
            Group row = scope;
            if (row == null) return List.of(this);
            List<Board> result = new ArrayList<>(3);
            for (int offset = 1; offset >= -1; offset--) {
                Board member = boards.get(row.center.along(offset));
                if (member != null && row.equals(member.scope)) result.add(member);
            }
            return result;
        }

        private boolean permitted(org.bukkit.entity.Player actor, Action action) {
            return owned() && (actor == null || ProtectionAccess.instance().test(actor, action, location()));
        }

        private Board candidate(Cell position, org.bukkit.entity.Player actor) {
            Board board = boards.get(position);
            if (board == null || !board.live() || !position.equals(board.cell)) return null;
            if (board.group != null || !board.invalidGroup.isEmpty() || !board.aligned() || !board.blank()) return null;
            return board.permitted(actor, Action.PLACE) ? board : null;
        }

        private void join(Player player) {
            if (!joining || !live() || group != null) return;
            var actor = player == null ? null : (org.bukkit.entity.Player) player.platformPlayer();
            if (actor != null && (!Bukkit.isOwnedByCurrentRegion(actor) || !actor.isValid()
                    || actor.getWorld() != location().getWorld())) return;
            Cell origin = cell;
            var row = BoardRow.choose(offset -> candidate(origin.along(offset), actor));
            if (row == null) return;
            var parts = List.of(row.left(), row.middle(), row.right());
            var key = new Group(UUID.randomUUID(), row.middle().cell);
            var undo = new ArrayDeque<Runnable>(3);
            try {
                change(row.left(), "left", undo);
                change(row.middle(), "middle", undo);
                change(row.right(), "right", undo);
                synchronized (boards) {
                    if (closed) return;
                    for (Board member : parts) {
                        if (boards.get(member.cell) != member || member.group != null) return;
                    }
                    for (Board member : parts) {
                        member.group = key.id;
                        member.scope = key;
                    }
                    undo.clear();
                }
                for (Board member : parts) member.furniture.setUnsaved();
            } catch (RuntimeException failure) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Chalkboard assembly failed", failure);
            } finally {
                while (!undo.isEmpty()) {
                    try { undo.pop().run(); }
                    catch (RuntimeException failure) {
                        plugin.getLogger().log(java.util.logging.Level.SEVERE, "Chalkboard rollback failed", failure);
                    }
                }
            }
        }

        private void change(Board board, String role, Deque<Runnable> undo) {
            Furniture display = board.furniture;
            String before = display.currentVariant().name();
            String next = board.wall() ? "wall_" + role : role;
            if (!display.setVariant(next, true)) throw new IllegalStateException("Missing variant " + next);
            undo.push(() -> display.setVariant(before, true));
        }

        private void repairGroup() {
            if (!live() || scope == null || members().size() == 3) return;
            World world = location().getWorld();
            for (int offset = -1; offset <= 1; offset++) {
                Cell at = scope.center.along(offset);
                int x = at.x >> 4, z = at.z >> 4;
                if (!Bukkit.isOwnedByCurrentRegion(world, x, z) || !world.isChunkLoaded(x, z)) return;
            }
            reset();
        }

        private void reset() {
            if (!furniture.setVariant(wall() ? "wall" : "ground", true)) return;
            group = null;
            scope = null;
            furniture.setUnsaved();
        }

        @Override public void preRemove(Player player) {
            if (removing || pendingPlacement || !live()) return;
            removing = true;
            if (scope == null) return;
            var drops = new ArrayList<Item>(2);
            for (Board sibling : members()) {
                if (sibling == this || sibling.removing || !sibling.live() || !scope.equals(sibling.scope)) continue;
                Item drop = sibling.single();
                if (drop == null) continue;
                sibling.removing = true;
                try {
                    sibling.furniture.destroy(player);
                } catch (RuntimeException failure) {
                    plugin.getLogger().log(java.util.logging.Level.SEVERE, "Chalkboard removal failed", failure);
                } finally {
                    sibling.removing = !sibling.furniture.isValid();
                    if (sibling.removing) drops.add(drop);
                }
            }
            extras = List.copyOf(drops);
        }

        @Override public void saveCustomData(CompoundTag data) {
            String saved = group == null ? invalidGroup : group.toString();
            if (saved.isEmpty()) data.remove(GROUP_KEY);
            else data.putString(GROUP_KEY, saved);
        }

        @Override public void loadCustomData(CompoundTag data) {
            group = null;
            scope = null;
            invalidGroup = data.getString(GROUP_KEY, "");
            if (invalidGroup.isEmpty()) return;
            try {
                group = UUID.fromString(invalidGroup);
                refreshScope();
                invalidGroup = "";
            } catch (IllegalArgumentException bad) {
                plugin.getLogger().warning("Invalid chalkboard group retained; automatic joining disabled");
            }
        }

        private Item single() {
            Item item = furniture.sourceItem();
            if (item == null) item = furniture.buildNewFurnitureItem();
            return item == null ? null : item.copyWithCount(1);
        }

        @Override public Item getItemToPickup(Player player, FurnitureHitBox hitBox) { return single(); }

        private List<Item> loot() {
            var result = new ArrayList<Item>(3);
            Item main = single();
            if (main != null) result.add(main);
            result.addAll(extras);
            extras = List.of();
            return result;
        }
    }

    public static final class Drops extends SingleItemLootEntryContainer {
        public Drops(ConfigSection section){super(Key.of("kaleidoscope_tavern:chalkboard"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));}
        @Override protected void createItem(Consumer<Item> consumer,LootContext context){var furniture=context.getOptionalParameter(DirectContextParameters.FURNITURE);Board board=furniture.isEmpty()?null:furniture.get().controller.get(Board.class,0);if(board==null){super.createItem(consumer,context);return;}for(Item item:board.loot())consumer.accept(item);}
    }
    @Override public void close(){
        List<Board> retiring;
        synchronized (boards) {
            closed = true;
            retiring = List.copyOf(boards.values());
            boards.clear();
        }
        var owner=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
        for(Board board:retiring){Runnable reset=()->{
            var current=net.kaleidoscope.lib.api.runtime.ModulePlugin.find(plugin.getName());
            if(plugin.activation()!=activation||current!=null&&current!=plugin||!Bukkit.isOwnedByCurrentRegion((Entity)board.furniture().metaDataEntity.platformEntity())||!board.furniture().isValid()||board.group==null)return;
            board.reset();
        };if(Bukkit.isOwnedByCurrentRegion((Entity)board.furniture().metaDataEntity.platformEntity()))reset.run();else if(owner!=null&&owner.isEnabled())ModuleTasks.entity((Entity)board.furniture().metaDataEntity.platformEntity()).run(owner,task->reset.run(),null);}
    }
}
