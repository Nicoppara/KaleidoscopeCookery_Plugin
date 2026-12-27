package com.dirges.kaleidoscope.cookery.menus;

import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.FlexFoodRecipe;
import com.dirges.kaleidoscope.cookery.cooking.SourceCookbook;
import com.dirges.kaleidoscope.cookery.menus.navigation.RecipeMenuHooks;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.editor.AccurateRecipeDraft;
import com.dirges.kaleidoscope.cookery.editor.ChoppingRecipeDraft;
import com.dirges.kaleidoscope.cookery.editor.FlexRecipeDraft;
import com.dirges.kaleidoscope.cookery.editor.TeapotRecipeDraft;
import java.util.*;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.gui.*;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import com.dirges.kaleidoscope.cookery.menus.navigation.MenuScreen;
import com.dirges.kaleidoscope.cookery.menus.navigation.RecipeMenuStyle;
import net.momirealms.craftengine.core.util.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Common configurable GUI front end; kitchen-specific detail/edit behavior stays in this module. */
public final class SharedKitchenMenus {
    private static ModuleContext context;
    private record Row(java.util.function.Supplier<ItemStack> icon, Consumer<Player> action,
                       FlexFoodRecipe preview, List<SourceCookbook.Variant> variants) {
        Row(java.util.function.Supplier<ItemStack> icon, Consumer<Player> action, FlexFoodRecipe preview) {
            this(icon, action, preview, List.of());
        }
    }
    private static final int PREVIEW_PAGE_SIZE = 20;
    private SharedKitchenMenus() { }
    public static void register(ModuleContext owner) {
        context = owner;
        owner.recipeMenus().register(new net.kaleidoscope.lib.api.recipe.RecipeMenuService.Category(
                "cookery:recipes", "厨房配方", "kaleidoscopecookery.recipe.browse", "kaleidoscopecookery.recipe.edit",
                player -> List.of(new net.kaleidoscope.lib.api.recipe.RecipeMenuService.Entry(
                        "cookery:stations", p -> new ItemStack(Material.CAMPFIRE),
                        p -> openHome(p, false), p -> openHome(p, true)))));
        owner.gui().register(KitchenHomeLayout.prepare(owner.dataDirectory(), template(MenuScreen.HOME_BROWSE)));
        owner.gui().register(new MenuSchema("cookery:home_edit", template(MenuScreen.HOME_EDIT), 3,
                Map.of("appliances", List.of(10,11,12,13,14,15,16), "soup", List.of(21), "groups", List.of(23))));
        owner.gui().register(new MenuSchema("cookery:list", template(MenuScreen.LIST_BROWSE), 6,
                Map.of("recipes", contentSlots(), "back", List.of(45), "previous", List.of(47), "next", List.of(51), "create", List.of(53))));
        owner.gui().register(new MenuSchema("cookery:list_edit", template(MenuScreen.LIST_EDIT), 6,
                Map.of("recipes", contentSlots(), "back", List.of(45), "previous", List.of(47), "next", List.of(51), "create", List.of(53))));
        owner.gui().register(new MenuSchema("cookery:recipe_preview", "<dark_gray>{appliance} ({page}/{pages})", 5,
                Map.of("recipes", rectangle(0, 0, 4, 3), "divider", rectangle(5, 0, 5, 4),
                        "ingredients", rectangle(6, 1, 8, 3), "carrier", List.of(6), "result", List.of(7),
                        "liquid", List.of(8), "previous", List.of(36), "back", List.of(38), "next", List.of(40),
                        "details", List.of(43))));
    }
    public static void openHome(Player player, boolean editing) {
        if (!allowed(player, editing)) return;
        GuiWindow window = context.gui().create(editing ? "cookery:home_edit" : "cookery:home", player, Map.of());
        var viewer = RecipeMenus.adapt(player);
        for (int i = 0; i < RecipeMenus.SUPPORTED.size(); i++) {
            ApplianceType cook = RecipeMenus.SUPPORTED.get(i);
            ItemStack icon = (ItemStack)MenuIcons.nativePreview(MenuIcons.iconOf(cook), viewer).platformItem();
            icon = icon.clone();
            var meta = icon.getItemMeta();
            meta.displayName(context.gui().render("<gold>{appliance}", Map.of("appliance", MenuIcons.displayName(cook))));
            icon.setItemMeta(meta);
            window.item("appliances", i, icon, click -> { if (allowed(player, editing)) RecipeListMenu.open(player, cook, editing); });
        }
        if (editing) {
            window.item("soup", new ItemStack(Material.WATER_BUCKET), click -> { if (allowed(player, true)) SoupBaseMenu.open(player); });
            window.item("groups", new ItemStack(Material.WHEAT), click -> { if (allowed(player, true)) FoodGroupMenu.open(player); });
        } else {
            addRecipeCategory(window, player, "chinesefood", "chinesefood:recipes", Material.BOWL, "国味配方");
            addRecipeCategory(window, player, "nether", "nether:recipes", Material.NETHERRACK, "下界配方");
            addRecipeCategory(window, player, "end", "end:recipes", Material.END_STONE, "末地配方");
            addRecipeCategory(window, player, "worldliquor", "worldliquor:recipes", Material.HONEY_BOTTLE, "世界名酒配方");
            addRecipeCategory(window, player, "soup", "tavern:recipes", Material.POTION, "酒馆配方");
            addRecipeCategory(window, player, "groups", "grilling:recipes", Material.CAMPFIRE, "烟火配方");
        }
        window.open();
    }

    private static void addRecipeCategory(GuiWindow window, Player player, String role, String category,
                                          Material material, String title) {
        var menus = context.recipeMenus();
        if (window.capacity(role) == 0 || !menus.canBrowse(player, category)) return;
        window.item(role, named(material, title), click -> {
            if (allowed(player, false) && menus.canBrowse(player, category)) {
                menus.open(player, category, false, viewer -> RecipeMenus.openHome(viewer, false));
            }
        });
    }
    public static void openList(Player player, ApplianceType cook, boolean editing) {
        if (!allowed(player, editing)) return;
        var registry = FoodRecipeRegistry.instance(); var viewer = RecipeMenus.adapt(player);
        List<Row> rows = new ArrayList<>();
        for (var recipe : editing ? registry.menuAccurateRecipes(cook) : registry.accurateRecipes(cook)) {
            rows.add(new Row(() -> (ItemStack)MenuIcons.nativePreview(recipe.primaryResult(), viewer).platformItem(), p -> {
                if (editing) AccurateEditMenu.open(p, AccurateRecipeDraft.editing(recipe));
                else RecipeDetailMenu.openAccurate(p, recipe, () -> openList(p, cook, false));
            }, null));
        }
        var cookbook = registry.cookbook();
        if (!editing) cookbook.dishes(cook).forEach((result, variants) ->
                rows.add(new Row(() -> previewItem(viewer, result), ignored -> {}, null, variants)));
        for (var recipe : editing ? registry.menuFlexRecipes(cook) : cookbook.additional(cook)) {
            rows.add(new Row(() -> (ItemStack)MenuIcons.nativePreview(recipe.result(), viewer).platformItem(), p -> {
                if (editing) FlexEditMenu.open(p, FlexRecipeDraft.editing(recipe));
                else RecipeDetailMenu.openFlex(p, recipe, () -> openList(p, cook, false));
            }, recipe));
        }
        if (cook == ApplianceType.CHOPPING_BOARD) for (var recipe : editing ? registry.menuChoppingRecipes() : registry.choppingRecipes()) {
            var icon = recipe.results().isEmpty() ? recipe.input() : recipe.results().getFirst().key();
            rows.add(new Row(() -> (ItemStack)MenuIcons.nativePreview(icon, viewer).platformItem(), p -> {
                if (editing) ChoppingEditMenu.open(p, ChoppingRecipeDraft.editing(recipe));
                else RecipeDetailMenu.openChopping(p, recipe, () -> openList(p, cook, false));
            }, null));
        }
        if (cook == ApplianceType.TEAPOT) for (var recipe : editing ? registry.menuTeapotRecipes() : registry.teapotRecipes()) {
            rows.add(new Row(() -> (ItemStack)MenuIcons.nativePreview(recipe.result(), viewer).platformItem(), p -> {
                if (editing) TeapotEditMenu.open(p, TeapotRecipeDraft.editing(recipe));
                else RecipeDetailMenu.openTeapot(p, recipe, () -> openList(p, cook, false));
            }, null));
        }
        var snapshot = List.copyOf(rows);
        if (!editing && cook.usesFlexRecipes()) {
            showPreview(player, cook, snapshot, 0);
        } else {
            show(player, cook, editing, snapshot, 0);
        }
    }

    private static void showPreview(Player player, ApplianceType cook, List<Row> rows, int page) {
        if (!allowed(player, false)) return;
        int pages = Math.max(1, (rows.size() + PREVIEW_PAGE_SIZE - 1) / PREVIEW_PAGE_SIZE);
        GuiWindow window = context.gui().create("cookery:recipe_preview", player,
                Map.of("appliance", MenuIcons.displayName(cook), "page", page + 1, "pages", pages));
        if (window.capacity("recipes") != PREVIEW_PAGE_SIZE) throw new IllegalArgumentException("cookery:recipe_preview requires 20 recipe slots");
        ItemStack divider = named(Material.BROWN_STAINED_GLASS_PANE, " ");
        for (int index = 0; index < window.capacity("divider"); index++) window.item("divider", index, divider, null);
        int start = page * PREVIEW_PAGE_SIZE;
        for (int index = 0; index < PREVIEW_PAGE_SIZE && start + index < rows.size(); index++) {
            Row row = rows.get(start + index);
            window.item("recipes", index, row.icon().get(), click -> {
                if (allowed(player, false)) preview(window, player, row);
            });
        }
        window.item("back", named(Material.BARRIER, "返回"), click -> RecipeMenus.openHome(player, false));
        if (page > 0) window.item("previous", named(Material.ARROW, "上一页"), click -> showPreview(player, cook, rows, page - 1));
        if (page + 1 < pages) window.item("next", named(Material.ARROW, "下一页"), click -> showPreview(player, cook, rows, page + 1));
        if (start < rows.size()) preview(window, player, rows.get(start));
        window.open();
    }

    private static void sourcePreview(GuiWindow window, Player player, List<SourceCookbook.Variant> variants, int at) {
        var variant = variants.get(at);
        var recipe = variant.recipe();
        var viewer = RecipeMenus.adapt(player);
        if (viewer == null) return;
        for (int slot = 0; slot < window.capacity("ingredients"); slot++) {
            if (slot >= recipe.ingredients().size()) window.item("ingredients", slot, null, null);
            else sourceOption(window, player, "ingredients", slot, variant.options(slot), 0);
        }
        var result = previewItem(viewer, recipe.result());
        if (result != null) {
            result.setAmount(Math.min(result.getMaxStackSize(), recipe.count()));
            var meta = result.getItemMeta();
            String amount = variant.proportional() ? "基础份数 ×" + recipe.count() + "，品质可提高产量"
                    : "出锅 ×" + recipe.count();
            meta.lore(List.of(Component.text(amount)));
            result.setItemMeta(meta);
        }
        window.item("result", result, null);
        window.item("carrier", previewItem(viewer, recipe.carrier()), null);
        if (recipe.liquids().isEmpty()) window.item("liquid", null, null);
        else sourceOption(window, player, "liquid", 0, recipe.liquids(), 0);
        var details = named(Material.BOOK, (variant.proportional() ? "比例配方" : "定量配方")
                + " · 做法 " + (at + 1) + " / " + variants.size());
        var description = new ArrayList<Component>();
        description.add(Component.text(variant.proportional()
                ? "每格选一种不同食材，最佳用量随世界种子变化" : "每个格子放入一份食材"));
        if (recipe.cookingTime() > 0) description.add(Component.text("烹饪 " + recipe.cookingTime() + " 刻"));
        if (recipe.stirFryCount() > 0) description.add(Component.text("翻炒 " + recipe.stirFryCount() + " 次"));
        if (variants.size() > 1) description.add(Component.text("左键查看下一种做法，右键返回上一种"));
        var meta = details.getItemMeta();
        meta.lore(description);
        details.setItemMeta(meta);
        window.item("details", details, click -> {
            if (!allowed(player, false) || RecipeMenuHooks.instance().dispatchDetail(player, recipe.cook(), recipe.id())) return;
            if (variants.size() > 1) sourcePreview(window, player, variants,
                    Math.floorMod(at + (click.type().isRightClick() ? -1 : 1), variants.size()));
        });
    }

    private static void sourceOption(GuiWindow window, Player player, String role, int slot, List<Key> options, int at) {
        var item = previewItem(RecipeMenus.adapt(player), options.get(at));
        if (options.size() <= 1 || item == null) {
            window.item(role, slot, item, null);
            return;
        }
        var meta = item.getItemMeta();
        meta.lore(List.of(Component.text("可选材料 " + (at + 1) + " / " + options.size() + " · 点击切换")));
        item.setItemMeta(meta);
        window.item(role, slot, item, click -> {
            if (allowed(player, false)) sourceOption(window, player, role, slot, options,
                    Math.floorMod(at + (click.type().isRightClick() ? -1 : 1), options.size()));
        });
    }

    private static void preview(GuiWindow window, Player player, Row row) {
        if (!row.variants().isEmpty()) {
            sourcePreview(window, player, row.variants(), 0);
            return;
        }
        var viewer = RecipeMenus.adapt(player);
        var recipe = row.preview();
        var ingredients = recipe == null ? List.<Map.Entry<Key, Integer>>of()
                : recipe.perfect().entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(Key::asString))).toList();
        int capacity = window.capacity("ingredients");
        for (int index = 0; index < capacity; index++) {
            ItemStack icon = null;
            if (index < ingredients.size()) {
                var ingredient = ingredients.get(index);
                icon = previewItem(viewer, ingredient.getKey());
                if (icon != null) {
                    var meta = icon.getItemMeta();
                    meta.lore(List.of(Component.text("用量 ×" + ingredient.getValue())));
                    icon.setItemMeta(meta);
                }
            }
            window.item("ingredients", index, icon, null);
        }
        window.item("result", row.icon().get(), null);
        window.item("carrier", recipe == null ? null : previewItem(viewer, recipe.carrier()), null);
        window.item("liquid", recipe == null || recipe.liquids().isEmpty() ? null : previewItem(viewer, recipe.liquids().getFirst()), null);
        String detail = "详细配方";
        if (recipe != null) {
            String process = recipe.cook() == ApplianceType.POT ? "翻炒 " + recipe.stirFryCount() + " 次" : "烹煮 " + recipe.cookingTime() + " tick";
            detail = process + " · " + detail;
        }
        window.item("details", named(Material.BOOK, detail), click -> {
            if (allowed(player, false)) row.action().accept(player);
        });
    }

    private static ItemStack previewItem(net.momirealms.craftengine.core.entity.player.Player viewer, Key key) {
        if (key == null) return null;
        var item = MenuIcons.nativePreview(key, viewer);
        return item.isEmpty() ? null : ((ItemStack) item.platformItem()).clone();
    }

    private static ItemStack named(Material material, String label) {
        ItemStack item = new ItemStack(material);
        var meta = item.getItemMeta();
        meta.displayName(Component.text(label));
        item.setItemMeta(meta);
        return item;
    }

    private static List<Integer> rectangle(int left, int top, int right, int bottom) {
        List<Integer> slots = new ArrayList<>();
        for (int row = top; row <= bottom; row++) {
            for (int column = left; column <= right; column++) slots.add(row * 9 + column);
        }
        return List.copyOf(slots);
    }
    private static void show(Player player, ApplianceType cook, boolean editing, List<Row> rows, int page) {
        if (!allowed(player, editing)) return;
        GuiWindow window = context.gui().create(editing ? "cookery:list_edit" : "cookery:list", player,
                Map.of("appliance", MenuIcons.displayName(cook), "count", rows.size(), "page", page+1, "pages", Math.max(1,(rows.size()+27)/28)));
        int capacity = window.capacity("recipes");
        if (capacity != 28) throw new IllegalArgumentException("cookery:list requires 28 recipe slots");
        for (int i=0; i<capacity && page*capacity+i<rows.size(); i++) {
            Row row=rows.get(page*capacity+i); window.item("recipes",i,row.icon().get(), click -> { if(allowed(player,editing)) row.action().accept(player); });
        }
        window.item("back",new ItemStack(Material.BARRIER),click -> RecipeMenus.openHome(player,editing));
        if (page>0) window.item("previous",new ItemStack(Material.ARROW),click -> show(player,cook,editing,rows,page-1));
        if ((page+1)*capacity<rows.size()) window.item("next",new ItemStack(Material.ARROW),click -> show(player,cook,editing,rows,page+1));
        if (editing) window.item("create",new ItemStack(Material.WRITABLE_BOOK),click -> { if(allowed(player,true)) RecipeMenus.startCreate(player,cook); });
        window.open();
    }
    private static boolean allowed(Player player, boolean editing) {
        if (!context.active()) return false;
        return player.hasPermission(editing ? "kaleidoscopecookery.recipe.edit" : "kaleidoscopecookery.recipe.browse");
    }
    private static List<Integer> contentSlots() {
        List<Integer> slots = new ArrayList<>(); for(int row=1;row<=4;row++) for(int col=1;col<=7;col++) slots.add(row*9+col); return List.copyOf(slots);
    }
    private static String template(MenuScreen screen) {
        return RecipeMenuStyle.instance().titleTemplate(screen).replace("<appliance>", "{appliance}")
                .replace("<count>", "{count}").replace("<page>", "{page}").replace("<pages>", "{pages}");
    }
}
