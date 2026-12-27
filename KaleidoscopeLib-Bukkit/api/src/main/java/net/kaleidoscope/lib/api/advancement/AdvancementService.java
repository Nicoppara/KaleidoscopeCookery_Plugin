package net.kaleidoscope.lib.api.advancement;

import java.util.*;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Integration is owned by Lib; modules supply only their definitions and gameplay conditions. */
public interface AdvancementService {
    enum Frame { TASK, GOAL, CHALLENGE }
    record Node(String id, String parent, ItemStack icon, String title, String description,
                String titleKey, String descriptionKey, Frame frame, boolean toast,
                boolean announce, boolean hidden, int groups, float x, float y) {
        public Node {
            Objects.requireNonNull(id); Objects.requireNonNull(icon); Objects.requireNonNull(title);
            Objects.requireNonNull(description); Objects.requireNonNull(frame);
            if (!id.matches("[a-z0-9_./-]+") || groups < 1) throw new IllegalArgumentException("Invalid advancement node");
            icon = icon.clone();
        }
        @Override public ItemStack icon() { return icon.clone(); }
    }
    boolean available();
    Session register(String namespace, List<Node> nodes, Consumer<Player> ready);
    /** Source definitions are decoded by Lib's UltimateAdvancementAPI integration. */
    default Session registerDefinitions(String namespace, Map<String,String> definitions, Consumer<Player> ready) { throw new UnsupportedOperationException("Advancement definitions unavailable"); }
    default boolean completed(Player player,String id) { return false; }
    /** Award an UltimateAdvancementAPI criterion. Caller must own the player's entity thread. */
    boolean awardCriterion(Player player, String id, String criterion);
    interface Session extends AutoCloseable {
        boolean loaded(Player player);
        void show(Player player);
        void grant(Player player, String id, int group);
        @Override void close();
    }
}
