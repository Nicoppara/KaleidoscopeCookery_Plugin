package net.kaleidoscope.cookery.menu;

import net.kaleidoscope.cookery.message.CookeryMessages;
import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.kaleidoscope.cookery.recipe.RecipeStation;
import net.kaleidoscope.cookery.render.IngredientTicker;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.momirealms.craftengine.core.util.Key;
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
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

public final class RecipeMenu {
    private static final MiniMessage TEXT = MiniMessage.miniMessage();
    private final Plugin plugin;
    private final CookeryMessages messages;
    private static final Key EMPTY_HAND = Key.minecraft("air");
    private final Map<String, CookingRecipe> recipes;
    private final RecipeMenuLayout layout;
    private final NamespacedKey favoritesKey;
    private final IngredientTicker ticker;
    private final List<CookingRecipe> catalog;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public RecipeMenu(Plugin plugin, CookeryMessages messages, Map<String, CookingRecipe> recipes, RecipeMenuLayout layout,
               IngredientTicker ticker, String potType) {
        this.plugin = plugin;
        this.messages = messages;
        this.recipes = recipes;
        this.layout = layout;
        this.ticker = ticker;
        this.favoritesKey = new NamespacedKey(plugin, potType + "_favorites");
        catalog = List.copyOf(recipes.values());
    }

    public void open(Player viewer, RecipeStation pot) {
        String blocked = pot.menuBlockReason(viewer);
        if (blocked != null) {
            messages.actionBar(viewer, blocked);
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
                if (!session.ingredientFrames.isEmpty() && plugin.isEnabled()) {
                    Bukkit.getScheduler().runTask(plugin, session::syncRotation);
                }
                return;
            }
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (sessions.remove(viewer.getUniqueId(), session) && viewer.isOnline()) {
                        messages.actionBar(viewer, "menu-open-failed");
                    }
                });
            }
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Cannot open recipes " + favoritesKey, error);
            }
        });
    }

    public void close() {
        List<Session> open = List.copyOf(sessions.values());
        sessions.clear();
        open.forEach(session -> {
            session.remove();
            session.window.close();
        });
    }

    private record IngredientFrames(int index, int slot, List<Key> choices, Item[] ordinary, Item[] complete) {}

    private final class Session {
        private final Player player;
        private final RecipeStation pot;
        private final int revision;
        private final NormalPane pane = Pane.empty(9, layout.rows());
        private final NormalWindow window;
        private final Item[] frame = new Item[9 * layout.rows()];
        private final List<IngredientFrames> ingredientFrames = new ArrayList<>();
        private final BooleanSupplier rotationPulse = this::rotateIngredients;
        private int phase;
        private int generation;
        private int page;
        private CookingRecipe preview;
        private final LinkedHashSet<String> favorites;
        private final Map<Key, ItemStack> icons = new HashMap<>();
        private List<CookingRecipe> ordered;
        private Component title;

        Session(Player player, RecipeStation pot) {
            this.player = player;
            this.pot = pot;
            revision = pot.selectionRevision();
            preview = pot.selectedRecipe();
            favorites = new LinkedHashSet<>(player.getPersistentDataContainer()
                    .getOrDefault(favoritesKey, PersistentDataType.LIST.strings(), List.of()));
            favorites.retainAll(recipes.keySet());
            rebuildOrder();
            window = NormalWindow.builder().setTitle(Component.empty())
                    .setUpperPane(pane).addCloseHandler((ignored, reason) -> remove()).build(player);
            window.offhandFrozen(true);
        }

        void remove() {
            sessions.remove(player.getUniqueId(), this);
            ticker.stop(rotationPulse);
        }

        private boolean active() {
            return sessions.get(player.getUniqueId()) == this && window.isOpen() && player.isOnline();
        }

        private void rebuildOrder() {
            List<CookingRecipe> sorted = new ArrayList<>(catalog.size());
            for (String id : favorites) {
                sorted.add(recipes.get(id));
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
            return icons.computeIfAbsent(id, key -> MenuItems.build(key, 1)).clone();
        }

        void render() {
            generation++;
            java.util.Arrays.fill(frame, Item.empty());
            ingredientFrames.clear();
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
                ItemStack result = icon(preview.dish().item());
                ItemStack carrier = preview.dish().carrier().equals(EMPTY_HAND)
                        ? icon(Key.minecraft("gray_dye")) : icon(preview.dish().carrier());
                if (preview.dish().carrier().equals(EMPTY_HAND)) {
                    carrier.editMeta(meta -> meta.itemName(Component.text(messages.text(player, "menu-empty-hand"))));
                }
                ItemStack liquid = preview.liquid() == null ? null : icon(preview.liquid());
                List<Component> details = new ArrayList<>(2);
                detail(layout.carrier(), carrier, details);
                if (liquid != null) {
                    detail(layout.liquid(), liquid, details);
                }
                frame[layout.resultSlot()] = styledItem(layout.resultStyle(), result, preview, 1,
                        null, null, true, false, details);
                int index = 0;
                for (var ingredient : preview.ingredients()) {
                    renderIngredient(index, ingredient);
                    index++;
                }
            }
            widget(layout.controls().get("previous"), page > 0, () -> page(page - 1));
            widget(layout.controls().get("next"), page + 1 < pages(), () -> page(page + 1));
            RecipeMenuLayout.Widget pageWidget = layout.controls().get("page");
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
            syncRotation();
        }

        private void detail(RecipeMenuLayout.Detail detail, ItemStack icon, List<Component> fallback) {
            if (detail == null) {
                if (!icon.isEmpty()) {
                    fallback.add(icon.effectiveName().color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
                }
                return;
            }
            put(detail.slot(), detail.style(), icon, preview, 1, null);
        }

        private void renderIngredient(int index, CookingRecipe.Ingredient ingredient) {
            int slot = layout.ingredients().get(index);
            List<Key> choices = ingredient.accepts();
            if (choices.size() == 1) {
                frame[slot] = ingredientFrame(choices.getFirst(), ingredient.amount(), null, false);
                return;
            }
            List<Component> names = new ArrayList<>(choices.size());
            for (Key key : choices) {
                ItemStack option = icon(key);
                if (!option.isEmpty()) {
                    names.add(option.effectiveName());
                }
            }
            Component name = Component.join(JoinConfiguration.separator(Component.text(" / ")), names);
            Item[] ordinary = new Item[choices.size()];
            Item[] complete = new Item[choices.size()];
            for (int i = 0; i < choices.size(); i++) {
                ordinary[i] = ingredientFrame(choices.get(i), ingredient.amount(), name, false);
                complete[i] = ingredientFrame(choices.get(i), ingredient.amount(), null, true);
            }
            var frames = new IngredientFrames(index, slot, choices, ordinary, complete);
            ingredientFrames.add(frames);
            frame[slot] = chooseFrame(frames);
        }

        private Item ingredientFrame(Key key, int amount, Component name, boolean complete) {
            ItemStack icon = icon(key);
            if (icon.isEmpty()) {
                return Item.empty();
            }
            if (name != null) {
                icon.editMeta(meta -> meta.itemName(name));
            }
            icon.setAmount(Math.min(amount, icon.getMaxStackSize()));
            return styledItem(layout.ingredientStyle(), icon, preview, amount, null, null, true, complete);
        }

        private Item chooseFrame(IngredientFrames frames) {
            int index = frames.index();
            if (preview == pot.selectedRecipe() && pot.selectedCount(index) >= preview.ingredients().get(index).amount()) {
                int chosen = frames.choices().indexOf(pot.latestIngredientIn(index));
                if (chosen >= 0) {
                    return frames.complete()[chosen];
                }
            }
            return frames.ordinary()[phase % frames.ordinary().length];
        }

        private void syncRotation() {
            if (!ingredientFrames.isEmpty() && active()) {
                ticker.start(rotationPulse);
            } else {
                ticker.stop(rotationPulse);
            }
        }

        private boolean rotateIngredients() {
            if (ingredientFrames.isEmpty() || !active()) {
                return false;
            }
            phase = (phase + 1) & Integer.MAX_VALUE;
            for (int i = 0; i < ingredientFrames.size(); i++) {
                IngredientFrames frames = ingredientFrames.get(i);
                int slot = frames.slot();
                Item next = chooseFrame(frames);
                if (frame[slot] != next) {
                    frame[slot] = next;
                    pane.setItem(slot, next);
                }
            }
            return true;
        }

        private void widget(RecipeMenuLayout.Widget widget, boolean enabled, Runnable action) {
            var style = widget.style();
            for (int index : widget.slots()) {
                ItemStack icon = icon(style.item());
                if (!enabled) {
                    icon = ItemStack.of(org.bukkit.Material.GRAY_STAINED_GLASS_PANE);
                }
                put(index, style, icon, preview, 1, enabled ? action : null, null, enabled);
            }
        }

        private void put(int slot, RecipeMenuLayout.Style style, ItemStack icon, CookingRecipe recipe,
                         int amount, Runnable action) {
            put(slot, style, icon, recipe, amount, action, null, true);
        }

        private void put(int slot, RecipeMenuLayout.Style style, ItemStack icon, CookingRecipe recipe,
                         int amount, Runnable action, Runnable rightClick, boolean enabled) {
            frame[slot] = styledItem(style, icon, recipe, amount, action, rightClick, enabled, false);
        }

        private Item styledItem(RecipeMenuLayout.Style style, ItemStack icon, CookingRecipe recipe,
                                int amount, Runnable action, Runnable rightClick, boolean enabled, boolean complete) {
            return styledItem(style, icon, recipe, amount, action, rightClick, enabled, complete, List.of());
        }

        private Item styledItem(RecipeMenuLayout.Style style, ItemStack icon, CookingRecipe recipe, int amount,
                                Runnable action, Runnable rightClick, boolean enabled, boolean complete,
                                List<Component> extraLore) {
            if (icon.isEmpty()) {
                return Item.empty();
            }
            Component name = icon.effectiveName();
            if (style.item() != null && !style.item().asString().equals("minecraft:air") && !icon.isEmpty()
                    && (style == layout.resultStyle() || style == layout.ingredientStyle() || style == layout.recipeStyle()
                    || layout.carrier() != null && style == layout.carrier().style()
                    || layout.liquid() != null && style == layout.liquid().style())) {
                icon = icon(style.item());
                if (icon.isEmpty()) {
                    return Item.empty();
                }
            }
            TagResolver vars = vars(recipe, name, amount);
            icon.editMeta(meta -> {
                if (style.name() != null) {
                    Component rendered = TEXT.deserialize(style.name(), vars).decoration(TextDecoration.ITALIC, false);
                    meta.itemName(complete ? gray(rendered) : rendered);
                } else if (complete) {
                    meta.itemName(gray(name).decoration(TextDecoration.ITALIC, false));
                }
                if (style.lore() != null) {
                    meta.lore(style.lore().stream().map(line -> TEXT.deserialize(line, vars)
                            .decoration(TextDecoration.ITALIC, false)).toList());
                }
                if (!extraLore.isEmpty()) {
                    List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                    lore.addAll(extraLore);
                    meta.lore(lore);
                }
                if (style.hideTooltip()) {
                    meta.setHideTooltip(true);
                }
            });
            List<RecipeMenuLayout.Action> commands = enabled ? style.commands() : List.of();
            return button(icon, action == null && commands.isEmpty() ? null : () -> {
                if (action != null) {
                    action.run();
                }
                for (RecipeMenuLayout.Action command : commands) {
                    execute(command);
                }
            }, rightClick);
        }

        private TagResolver baseVars(CookingRecipe recipe, Component name, int amount) {
            return TagResolver.resolver(Placeholder.component("name", name),
                    Placeholder.component("favorite", recipe != null && favorites.contains(recipe.id())
                            ? Component.text("★ ", net.kyori.adventure.text.format.NamedTextColor.GOLD) : Component.empty()),
                    Placeholder.unparsed("favorite_count", Integer.toString(favorites.size())),
                    Placeholder.unparsed("amount", Integer.toString(amount)),
                    Placeholder.unparsed("stirs", stirText(recipe)),
                    Placeholder.unparsed("seconds", recipe == null || recipe.cookTicks() == 0 ? "" : Integer.toString((recipe.cookTicks() - 1) / 20 + 1)),
                    Placeholder.unparsed("page", Integer.toString(page + 1)),
                    Placeholder.unparsed("pages", Integer.toString(pages())),
                    Placeholder.unparsed("recipe", recipe == null ? "" : recipe.id()));
        }

        private String stirText(CookingRecipe recipe) {
            if (recipe == null) {
                return "";
            }
            return recipe.stirs() == recipe.maxStirs() ? Integer.toString(recipe.stirs())
                    : recipe.stirs() + "–" + recipe.maxStirs();
        }

        private TagResolver vars(CookingRecipe recipe, Component name, int amount) {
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

        private void execute(RecipeMenuLayout.Action action) {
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
                        messages.actionBar(player, blocked);
                        remove();
                        window.close();
                        return;
                    }
                    action.run();
                });
            }).build();
        }

        private void toggleFavorite(CookingRecipe recipe) {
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

        private void preview(CookingRecipe recipe) {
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

        private void choose(CookingRecipe recipe) {
            if (!active()) {
                return;
            }
            boolean accepted = pot.choose(player, revision, recipe);
            messages.actionBar(player, accepted ? (recipe == null ? "menu-cleared" : "menu-selected") : "menu-stale");
            remove();
            window.close();
        }
    }

    private static Component gray(Component text) {
        return text.color(NamedTextColor.GRAY).children(text.children().stream().map(RecipeMenu::gray).toList());
    }
}
