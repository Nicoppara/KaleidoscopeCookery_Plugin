package net.kaleidoscope.cookery.wok;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.momirealms.craftengine.core.util.Key;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.momirealms.sparrow.ui.item.Item;
import net.momirealms.sparrow.ui.pane.NormalPane;
import net.momirealms.sparrow.ui.pane.Pane;
import net.momirealms.sparrow.ui.window.NormalWindow;
import net.momirealms.sparrow.ui.window.Window;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

final class RecipeMenu {
    private static final MiniMessage TEXT = MiniMessage.miniMessage();
    private final CookeryPlugin plugin;
    private final WokRecipes rules;
    private final WokMenuLayout layout;
    private final NamespacedKey favoritesKey;
    private final List<WokRecipes.MenuRecipe> catalog;
    private final Map<UUID, Session> sessions = new HashMap<>();

    RecipeMenu(CookeryPlugin plugin, WokRecipes rules, WokMenuLayout layout) {
        this.plugin = plugin;
        this.rules = rules;
        this.layout = layout;
        this.favoritesKey = new NamespacedKey(plugin, "wok_favorites");
        catalog = List.copyOf(rules.catalog().values());
    }

    void open(Player viewer, PotController pot) {
        String blocked = pot.menuBlockReason(viewer);
        if (blocked != null) {
            plugin.menuNotice(viewer, blocked);
            return;
        }
        Session session = new Session(viewer, pot);
        Session previous = sessions.put(viewer.getUniqueId(), session);
        if (previous != null) {
            previous.window.close();
        }
        session.render();
        session.window.open().whenComplete((status, error) -> {
            if (error == null && (status == Window.OpenResult.OPENED || status == Window.OpenResult.ALREADY_OPEN)) {
                return;
            }
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (sessions.remove(viewer.getUniqueId(), session) && viewer.isOnline()) {
                        plugin.menuNotice(viewer, "menu-open-failed");
                    }
                });
            }
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Cannot open wok recipes", error);
            }
        });
    }

    void close() {
        List<Session> open = List.copyOf(sessions.values());
        sessions.clear();
        open.forEach(session -> session.window.close());
    }

    private final class Session {
        private final Player player;
        private final PotController pot;
        private final int revision;
        private final NormalPane pane = Pane.empty(9, layout.rows());
        private final NormalWindow window;
        private final Item[] frame = new Item[9 * layout.rows()];
        private int generation;
        private int page;
        private WokRecipes.MenuRecipe preview;
        private final LinkedHashSet<String> favorites;
        private final Map<Key, ItemStack> icons = new HashMap<>();
        private List<WokRecipes.MenuRecipe> ordered;
        private Component title;

        Session(Player player, PotController pot) {
            this.player = player;
            this.pot = pot;
            revision = pot.selectionRevision();
            preview = pot.selectedRecipe();
            favorites = new LinkedHashSet<>(player.getPersistentDataContainer()
                    .getOrDefault(favoritesKey, PersistentDataType.LIST.strings(), List.of()));
            favorites.retainAll(rules.catalog().keySet());
            rebuildOrder();
            window = NormalWindow.builder().setTitle(Component.empty())
                    .setUpperPane(pane).addCloseHandler((ignored, reason) -> remove()).build(player);
            window.offhandFrozen(true);
        }

        void remove() {
            sessions.remove(player.getUniqueId(), this);
        }

        private boolean active() {
            return sessions.get(player.getUniqueId()) == this && window.isOpen() && player.isOnline();
        }

        private void rebuildOrder() {
            List<WokRecipes.MenuRecipe> sorted = new ArrayList<>(catalog.size());
            for (String id : favorites) {
                sorted.add(rules.catalog().get(id));
            }
            for (var recipe : catalog) {
                if (!favorites.contains(recipe.id())) {
                    sorted.add(recipe);
                }
            }
            ordered = List.copyOf(sorted);
            page = Math.min(page, pages() - 1);
        }

        private ItemStack icon(Key id) {
            return icons.computeIfAbsent(id, key -> WokItems.build(key, 1)).clone();
        }

        void render() {
            generation++;
            java.util.Arrays.fill(frame, Item.empty());
            int size = layout.recipes().size();
            int start = page * size;
            for (int index = 0; index < size && start + index < ordered.size(); index++) {
                var recipe = ordered.get(start + index);
                ItemStack icon = icon(recipe.dish().item());
                if (!icon.isEmpty()) {
                    icon.editMeta(meta -> meta.setEnchantmentGlintOverride(recipe == preview));
                    int slot = layout.recipes().get(index);
                    put(slot, layout.recipeStyle(), icon, recipe, 1, () -> preview(recipe),
                            () -> toggleFavorite(recipe), true);
                }
            }
            if (preview != null) {
                put(layout.resultSlot(), layout.resultStyle(), icon(preview.dish().item()), preview, 1, null);
                int index = 0;
                for (var ingredient : preview.ingredients()) {
                    ItemStack icon = ingredientIcon(ingredient);
                    if (!icon.isEmpty()) {
                        icon.setAmount(Math.min(ingredient.amount(), icon.getMaxStackSize()));
                        put(layout.ingredients().get(index), layout.ingredientStyle(), icon, preview, ingredient.amount(), null);
                    }
                    index++;
                }
            }
            widget(layout.controls().get("previous"), page > 0, () -> page(page - 1));
            widget(layout.controls().get("next"), page + 1 < pages(), () -> page(page + 1));
            WokMenuLayout.Widget pageWidget = layout.controls().get("page");
            if (pageWidget != null) {
                widget(pageWidget, true, null);
            }
            widget(layout.controls().get("confirm"), preview != null, () -> choose(preview));
            widget(layout.controls().get("clear"), preview != null || pot.selectedRecipe() != null, this::clear);
            layout.extras().forEach(widget -> widget(widget, true, null));

            Component nextTitle = TEXT.deserialize(layout.title(), vars(preview, Component.empty(), 1),
                    Placeholder.component("favorite_overlay", Component.empty()));
            if (!nextTitle.equals(title)) {
                title = nextTitle;
                window.setTitle(title);
            }
            for (int index = 0; index < frame.length; index++) {
                pane.setItem(index, frame[index]);
            }
        }

        private ItemStack ingredientIcon(WokRecipes.Ingredient ingredient) {
            var options = ingredient.accepts();
            ItemStack icon = icon(options.getFirst());
            if (icon.isEmpty() || options.size() == 1) {
                return icon;
            }
            var name = Component.text().append(icon.effectiveName());
            for (int i = 1; i < options.size(); i++) {
                ItemStack alternative = icon(options.get(i));
                if (!alternative.isEmpty()) {
                    name.append(Component.text(" / ")).append(alternative.effectiveName());
                }
            }
            icon.editMeta(meta -> meta.itemName(name.build()));
            return icon;
        }

        private void widget(WokMenuLayout.Widget widget, boolean enabled, Runnable action) {
            var style = widget.style();
            for (int index : widget.slots()) {
                ItemStack icon = icon(style.item());
                if (!enabled) {
                    icon = ItemStack.of(org.bukkit.Material.GRAY_STAINED_GLASS_PANE);
                }
                put(index, style, icon, preview, 1, enabled ? action : null, null, enabled);
            }
        }

        private void put(int slot, WokMenuLayout.Style style, ItemStack icon, WokRecipes.MenuRecipe recipe,
                         int amount, Runnable action) {
            put(slot, style, icon, recipe, amount, action, null, true);
        }

        private void put(int slot, WokMenuLayout.Style style, ItemStack icon, WokRecipes.MenuRecipe recipe,
                         int amount, Runnable action, Runnable rightClick, boolean enabled) {
            if (icon.isEmpty()) {
                return;
            }
            Component name = icon.effectiveName();
            if (style.item() != null && !style.item().asString().equals("minecraft:air") && !icon.isEmpty()
                    && (style == layout.resultStyle() || style == layout.ingredientStyle() || style == layout.recipeStyle())) {
                icon = icon(style.item());
                if (icon.isEmpty()) {
                    return;
                }
            }
            TagResolver vars = vars(recipe, name, amount);
            icon.editMeta(meta -> {
                if (style.name() != null) {
                    meta.itemName(TEXT.deserialize(style.name(), vars).decoration(TextDecoration.ITALIC, false));
                }
                if (style.lore() != null) {
                    meta.lore(style.lore().stream().map(line -> TEXT.deserialize(line, vars)
                            .decoration(TextDecoration.ITALIC, false)).toList());
                }
                if (style.hideTooltip()) {
                    meta.setHideTooltip(true);
                }
            });
            List<WokMenuLayout.Action> commands = enabled ? style.commands() : List.of();
            frame[slot] = button(icon, action == null && commands.isEmpty() ? null : () -> {
                if (action != null) {
                    action.run();
                }
                for (WokMenuLayout.Action command : commands) {
                    execute(command);
                }
            }, rightClick);
        }

        private TagResolver baseVars(WokRecipes.MenuRecipe recipe, Component name, int amount) {
            return TagResolver.resolver(Placeholder.component("name", name),
                    Placeholder.component("favorite", recipe != null && favorites.contains(recipe.id())
                            ? Component.text("★ ", net.kyori.adventure.text.format.NamedTextColor.GOLD) : Component.empty()),
                    Placeholder.unparsed("favorite_count", Integer.toString(favorites.size())),
                    Placeholder.unparsed("amount", Integer.toString(amount)),
                    Placeholder.unparsed("stirs", stirText(recipe)),
                    Placeholder.unparsed("page", Integer.toString(page + 1)),
                    Placeholder.unparsed("pages", Integer.toString(pages())),
                    Placeholder.unparsed("recipe", recipe == null ? "" : recipe.id()));
        }

        private String stirText(WokRecipes.MenuRecipe recipe) {
            if (recipe == null) {
                return "";
            }
            return recipe.stirs() == recipe.maxStirs() ? Integer.toString(recipe.stirs())
                    : recipe.stirs() + "–" + recipe.maxStirs();
        }

        private TagResolver vars(WokRecipes.MenuRecipe recipe, Component name, int amount) {
            TagResolver base = baseVars(recipe, name, amount);
            return TagResolver.resolver(base, TagResolver.resolver("button", (args, context) -> {
                String id = args.popOr("Expected a button ID").value();
                String field = args.popOr("Expected material, name or lore").value();
                var control = layout.controls().get(id);
                if (control == null) {
                    return Tag.inserting(Component.empty());
                }
                var style = control.style();
                TagResolver buttonVars = baseVars(recipe, icon(style.item()).effectiveName(), 1);
                Component value = switch (field) {
                    case "material" -> Component.text(style.item().asString());
                    case "name" -> style.name() == null ? icon(style.item()).effectiveName() : TEXT.deserialize(style.name(), buttonVars);
                    case "lore" -> style.lore() == null ? Component.empty() : Component.join(JoinConfiguration.newlines(),
                            style.lore().stream().map(line -> TEXT.deserialize(line, buttonVars)).toList());
                    default -> Component.empty();
                };
                return Tag.inserting(value);
            }));
        }

        private void execute(WokMenuLayout.Action action) {
            String name = player.getName();
            String command = action.command().replace("{player}", name);
            switch (action.sender()) {
                case PLAYER -> Bukkit.dispatchCommand(player, command);
                case CONSOLE -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                case OP -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "minecraft:execute as " + name + " at @s run " + command);
            }
        }

        private Item button(ItemStack icon, Runnable leftClick, Runnable rightClick) {
            if (leftClick == null && rightClick == null) {
                return Item.simple(icon);
            }
            int viewGeneration = generation;
            return Item.builder().setItemProviderConstant(icon).addClickHandler(click -> {
                Runnable action = switch (click.clickType()) {
                    case LEFT -> leftClick;
                    case RIGHT -> rightClick;
                    default -> null;
                };
                if (action == null) {
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!active() || generation != viewGeneration) {
                        return;
                    }
                    String blocked = pot.menuBlockReason(player);
                    if (blocked == null && pot.selectionRevision() != revision) {
                        blocked = "menu-stale";
                    }
                    if (blocked != null) {
                        plugin.menuNotice(player, blocked);
                        remove();
                        window.close();
                        return;
                    }
                    action.run();
                });
            }).build();
        }

        private void toggleFavorite(WokRecipes.MenuRecipe recipe) {
            if (!favorites.remove(recipe.id())) {
                favorites.add(recipe.id());
            }
            player.getPersistentDataContainer().set(favoritesKey, PersistentDataType.LIST.strings(), List.copyOf(favorites));
            rebuildOrder();
            render();
        }

        private int pages() {
            return Math.max(1, (catalog.size() + layout.recipes().size() - 1) / layout.recipes().size());
        }

        private void preview(WokRecipes.MenuRecipe recipe) {
            if (recipe != preview) {
                preview = recipe;
                render();
            }
        }

        private void page(int next) {
            if (next >= 0 && next < pages() && next != page) {
                page = next;
                render();
            }
        }

        private void clear() {
            if (pot.selectedRecipe() != null) {
                choose(null);
            } else {
                preview = null;
                render();
            }
        }

        private void choose(WokRecipes.MenuRecipe recipe) {
            if (!active()) {
                return;
            }
            boolean accepted = pot.choose(player, revision, recipe);
            plugin.menuNotice(player, accepted ? (recipe == null ? "menu-cleared" : "menu-selected") : "menu-stale");
            remove();
            window.close();
        }
    }
}
