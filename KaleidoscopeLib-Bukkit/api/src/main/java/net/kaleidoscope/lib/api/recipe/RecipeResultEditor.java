package net.kaleidoscope.lib.api.recipe;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Construct once per module during activation. Open on the player's region thread. */
public final class RecipeResultEditor {
    @FunctionalInterface public interface Save {
        /** Runs asynchronously. Empty restores defaults. Validate the revision atomically with the write. */
        void commit(Optional<String> output) throws Exception;
    }

    private final ModuleContext context;
    private final String menuId;

    public RecipeResultEditor(ModuleContext context) {
        this.context = context;
        menuId = context.id() + ":result_editor";
        context.gui().register(new net.kaleidoscope.lib.api.gui.MenuSchema(menuId,
                "<dark_gray>配方管理 · 成品", 4, Map.of("current",List.of(4), "previous",List.of(11),
                "result",List.of(13), "next",List.of(15), "cancel",List.of(27), "reset",List.of(30), "save",List.of(35))));
    }

    public void open(Player player, String category, String recipe, String current, List<String> choices,
                     Function<String, ItemStack> item, BooleanSupplier valid, Save save) {
        var options = List.copyOf(choices);
        if (!category.startsWith(context.id() + ":")) throw new IllegalArgumentException("Foreign category");
        new Session(player, category, recipe, current, options, item, valid, save).show(options.indexOf(current));
    }

    private final class Session {
        private final Player player;
        private final String category, recipe, current;
        private final List<String> options;
        private final Function<String, ItemStack> item;
        private final BooleanSupplier valid;
        private final Save save;

        Session(Player player, String category, String recipe, String current, List<String> options,
                Function<String, ItemStack> item, BooleanSupplier valid, Save save) {
            this.player = player;
            this.category = category;
            this.recipe = recipe;
            this.current = current;
            this.options = options;
            this.item = item;
            this.valid = valid;
            this.save = save;
        }

        boolean allowed() {
            return context.active() && context.recipeMenus().canEdit(player, category);
        }

        void show(int index) {
            if (!allowed()) return;
            if (index < 0 || !valid.getAsBoolean()) {
                player.closeInventory();
                player.sendMessage("配方已更新，请重新打开管理菜单。");
                return;
            }
            String selected = options.get(index);
            var window = context.gui().create(menuId, player, Map.of());
            window.item("current", icon(current, "当前成品 · " + recipe), click -> {});
            window.item("result", icon(selected, "新成品 " + (index+1) + " / " + options.size()), click -> {});
            window.item("previous", button(Material.ARROW, "上一个成品"), click -> show(Math.floorMod(index-1, options.size())));
            window.item("next", button(Material.ARROW, "下一个成品"), click -> show((index+1) % options.size()));
            window.item("cancel", button(Material.OAK_DOOR, "取消并返回"), click -> {
                if (allowed()) context.recipeMenus().open(player, category, true);
            });
            window.item("reset", button(Material.MILK_BUCKET, "恢复默认成品"), click -> commit(Optional.empty()));
            window.item("save", button(Material.LIME_DYE, "保存成品"), click -> commit(Optional.of(selected)));
            window.open();
        }

        ItemStack icon(String id, String caption) {
            var stack = item.apply(id);
            var icon = stack == null || stack.isEmpty() ? new ItemStack(Material.PAPER) : stack.clone();
            icon.editMeta(meta -> meta.lore(List.of(Component.text(caption), Component.text(id))));
            return icon;
        }

        void commit(Optional<String> selected) {
            if (!allowed()) return;
            if (!valid.getAsBoolean()) {
                player.closeInventory();
                player.sendMessage("配方已更新，本次修改未保存。");
                return;
            }
            if (selected.isPresent()) {
                String id = selected.get();
                var stack = item.apply(id);
                if (!options.contains(id) || stack == null || stack.isEmpty()) {
                    player.sendMessage("此成品当前不可用。");
                    return;
                }
            }
            player.closeInventory();
            var author = player.getUniqueId();
            context.scheduler().async(() -> {
                if (!context.active()) return;
                String message;
                try {
                    save.commit(selected);
                    context.logger().info(author + " updated " + recipe + " -> " + selected.orElse("default"));
                    message = "已保存配方 " + recipe;
                } catch (IllegalStateException stale) {
                    message = "配方已更新，本次修改未保存，请重新打开管理菜单。";
                } catch (Exception failure) {
                    context.logger().log(java.util.logging.Level.WARNING, "Cannot save " + recipe, failure);
                    message = "配方保存失败，请查看控制台。";
                }
                String feedback = message;
                context.scheduler().entity(player, () -> player.sendMessage(feedback), () -> {});
            });
        }
    }

    private static ItemStack button(Material material, String label) {
        var stack = new ItemStack(material);
        stack.editMeta(meta -> meta.displayName(Component.text(label)));
        return stack;
    }
}
