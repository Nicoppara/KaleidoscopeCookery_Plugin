package net.kaleidoscope.lib.bukkit;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.recipe.RecipeMenuService;
import org.bukkit.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Recipe lists with an optional side-by-side ingredient preview. */
final class SharedRecipeMenus implements Listener, AutoCloseable {
    private static final int[] INGREDIENT_SLOTS = {15, 16, 17, 24, 25, 26, 33, 34, 35};
    private record Registration(RecipeMenuService.Category category, BooleanSupplier active) { }
    private final JavaPlugin plugin;
    private final Map<String, Registration> categories = new ConcurrentHashMap<>();
    private final Set<View> views=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    SharedRecipeMenus(JavaPlugin plugin) { this.plugin = plugin; }
    AutoCloseable register(String owner, RecipeMenuService.Category category, BooleanSupplier active) {
        if(closed)throw new IllegalStateException("Recipe menus closed");
        if (!category.id().startsWith(owner + ":")) throw new IllegalArgumentException("Recipe category must belong to " + owner);
        Registration value = new Registration(category, active);
        if (categories.putIfAbsent(category.id(), value) != null) throw new IllegalArgumentException("Recipe category already exists: " + category.id());
        return () -> {categories.remove(category.id(),value);for(var view:List.copyOf(views))if(view.registration==value)retire(view);};
    }
    void open(Player player, String id, boolean editing) {
        open(player, id, editing, null);
    }
    boolean canBrowse(Player player, String id) {
        Registration value = categories.get(id);
        return !closed && value != null && value.active().getAsBoolean() && permitted(player, value.category(), false);
    }
    void open(Player player, String id, boolean editing, Consumer<Player> back) {
        if(closed)throw new IllegalStateException("Recipe menus closed");
        Registration value = categories.get(id);
        if (value == null || !value.active().getAsBoolean()) throw new IllegalArgumentException("Recipe category unavailable: " + id);
        if (!permitted(player, value.category(), editing)) { player.sendMessage("你没有查看或编辑这些配方的权限。"); return; }
        List<RecipeMenuService.Entry> entries = List.copyOf(value.category().entries().apply(player));
        show(player, value, entries, editing, 0, back);
    }
    private void show(Player player, Registration value, List<RecipeMenuService.Entry> entries, boolean editing,
                      int requestedPage, Consumer<Player> back) {
        if (categories.get(value.category().id()) != value || !value.active().getAsBoolean() || !permitted(player, value.category(), editing)) return;
        boolean split = !editing && entries.stream().anyMatch(entry -> entry.preview() != null);
        int pageSize = split ? 20 : 28;
        int pages = Math.max(1, (entries.size() + pageSize - 1) / pageSize);
        int page = Math.clamp(requestedPage, 0, pages - 1);
        View view = new View(player, value, entries, editing, page, back, split);
        view.inventory = Bukkit.createInventory(view, split ? 45 : 54, Component.text(value.category().title(),TextColor.color(0x3D3025))
                .append(Component.text("  ·  "+(page+1)+" / "+pages,TextColor.color(0x32645B))));
        ItemStack filler = button(Material.GRAY_STAINED_GLASS_PANE, " ");
        if (split) {
            var divider=button(Material.CYAN_STAINED_GLASS_PANE,"配方预览","左侧选择成品，右侧查看用料");
            for (int row = 0; row < 5; row++) view.inventory.setItem(row * 9 + 5, divider);
            for(int i=36;i<45;i++)if(i!=41)view.inventory.setItem(i,filler);
            view.inventory.setItem(37,button(Material.BOOK,"配方目录","共 "+entries.size()+" 道配方","发光图标为当前选择"));
            view.inventory.setItem(39,button(Material.MAP,"第 "+(page+1)+" / "+pages+" 页","点击两侧箭头翻页"));
            view.inventory.setItem(42,button(Material.WRITABLE_BOOK,"制作说明","上方依次为容器、成品、工艺","点击容器或原料切换可选项"));
        } else {
            for (int slot = 0; slot < 54; slot++) {
                int row = slot / 9, column = slot % 9;
                if (row == 0 || row == 5 || column == 0 || column == 8) view.inventory.setItem(slot, filler);
            }
        }
        int start = page * pageSize;
        for (int i = 0; i < pageSize && start + i < entries.size(); i++) {
            ItemStack icon = entries.get(start + i).icon().apply(player);
            int slot = split ? (i / 5) * 9 + i % 5 : contentSlot(i);
            if (icon != null) view.inventory.setItem(slot, icon.clone());
        }
        view.inventory.setItem(split ? 38 : 45, button(back==null?Material.BARRIER:Material.OAK_DOOR,back==null?"关闭":"返回食谱首页"));
        view.inventory.setItem(split ? 36 : 47, page > 0 ? button(Material.ARROW, "← 上一页") : filler);
        view.inventory.setItem(split ? 40 : 51, page + 1 < pages ? button(Material.ARROW, "下一页 →") : filler);
        if (split && start < entries.size()) select(view, entries.get(start),0);
        if (!split) view.inventory.setItem(53, button(Material.BOOK, editing ? "编辑配方" : "浏览配方"));
        var opened=player.openInventory(view.inventory);if(opened!=null&&opened.getTopInventory()==view.inventory)views.add(view);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof View view)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !view.viewer.equals(player.getUniqueId())) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= view.inventory.getSize()) return;
        player.getScheduler().run(plugin, task -> {
            if (player.getOpenInventory().getTopInventory() != view.inventory) return;
            Registration value = view.registration;
            if(value==null)return;
            if (categories.get(value.category().id()) != value || !value.active().getAsBoolean() || !permitted(player, value.category(), view.editing)) {
                player.closeInventory(); return;
            }
            if (slot == (view.split ? 38 : 45)) {
                player.closeInventory();
                if (view.back != null) view.back.accept(player);
                return;
            }
            int previous = view.split ? 36 : 47, next = view.split ? 40 : 51;
            if (slot == previous || slot == next) {
                int page = view.page + (slot == previous ? -1 : 1);
                int pageSize = view.split ? 20 : 28;
                if (page >= 0 && page * pageSize < view.entries.size()) {
                    show(player, value, view.entries, view.editing, page, view.back);
                }
                return;
            }
            int row = slot / 9, column = slot % 9;
            int index;
            if (view.split) {
                if (row >= 4 || column >= 5) {
                    advancePreview(view, slot);
                    return;
                }
                index = view.page * 20 + row * 5 + column;
            } else {
                if (row < 1 || row > 4 || column < 1 || column > 7) return;
                index = view.page * 28 + (row - 1) * 7 + column - 1;
            }
            var entries=view.entries;
            if (index >= entries.size()) return;
            RecipeMenuService.Entry entry = entries.get(index);
            if (view.split && entry.preview() != null) {
                select(view, entry,slot);
                return;
            }
            if (view.editing && entry.edit() == null) { player.sendMessage("此配方没有编辑入口。"); return; }
            (view.editing ? entry.edit() : entry.browse()).accept(player);
        }, null);
    }
    private static void select(View view, RecipeMenuService.Entry entry,int slot) {
        if(view.selected==slot && view.preview!=null)return;
        if(view.selected>=0)view.inventory.setItem(view.selected,view.original);
        view.selected=slot;
        var icon=view.inventory.getItem(slot);
        view.original=icon==null?null:icon.clone();
        if(icon!=null){
            var selected=icon.clone();
            selected.editMeta(meta->meta.setEnchantmentGlintOverride(true));
            view.inventory.setItem(slot,selected);
        }
        view.preview = entry.preview() == null ? null : entry.preview().apply(view.player);
        view.ingredientPage = 0;
        RecipeMenuService.Preview preview = view.preview;
        view.inventory.setItem(6, preview == null || preview.containers().isEmpty() ? null : preview.containers().getFirst());
        view.inventory.setItem(7, preview == null ? null : preview.result());
        view.inventory.setItem(8, preview == null ? null : preview.process());
        renderIngredients(view);
    }

    private static void renderIngredients(View view) {
        var ingredients = view.preview == null ? List.<List<ItemStack>>of() : view.preview.ingredients();
        int start = view.ingredientPage * INGREDIENT_SLOTS.length;
        for (int i = 0; i < INGREDIENT_SLOTS.length; i++) {
            var options = start + i < ingredients.size() ? ingredients.get(start + i) : List.<ItemStack>of();
            view.inventory.setItem(INGREDIENT_SLOTS[i], options.isEmpty() ? null : options.getFirst());
        }
        int pages=Math.max(1,(ingredients.size()+INGREDIENT_SLOTS.length-1)/INGREDIENT_SLOTS.length);
        long choices=ingredients.stream().filter(list->list.size()>1).count();
        view.inventory.setItem(43,button(Material.BUNDLE,"原料 · "+ingredients.size()+" 项",
                choices==0?"按上方用量准备":choices+" 项可点击切换替代材料"));
        view.inventory.setItem(44,pages>1?button(Material.ARROW,"原料 "+(view.ingredientPage+1)+" / "+pages+" →","点击循环翻页")
                : button(Material.GRAY_STAINED_GLASS_PANE," "));
    }

    private static void advancePreview(View view, int slot) {
        if (view.preview == null) return;
        var ingredients = view.preview.ingredients();
        if (slot == 44 && ingredients.size() > INGREDIENT_SLOTS.length) {
            int pages = (ingredients.size() + INGREDIENT_SLOTS.length - 1) / INGREDIENT_SLOTS.length;
            view.ingredientPage = (view.ingredientPage + 1) % pages;
            renderIngredients(view);
        } else if (slot == 6) {
            cycle(view, slot, view.preview.containers());
        } else {
            for (int i = 0; i < INGREDIENT_SLOTS.length; i++) {
                int index = view.ingredientPage * INGREDIENT_SLOTS.length + i;
                if (slot == INGREDIENT_SLOTS[i] && index < ingredients.size()) {
                    cycle(view, slot, ingredients.get(index));
                    return;
                }
            }
        }
    }

    private static void cycle(View view, int slot, List<ItemStack> options) {
        if (options.size() < 2) return;
        int index = options.indexOf(view.inventory.getItem(slot));
        view.inventory.setItem(slot, options.get((index + 1) % options.size()));
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }
    private static boolean permitted(Player player, RecipeMenuService.Category category, boolean editing) {
        String permission = editing ? category.editPermission() : category.browsePermission();
        return !permission.isBlank() && player.hasPermission(permission);
    }
    private static int contentSlot(int index) { return (index / 7 + 1) * 9 + index % 7 + 1; }
    private static ItemStack button(Material material,String name,String... lines){
        var item=new ItemStack(material);
        item.editMeta(meta->{
            int color=switch(material){
                case ARROW,OAK_DOOR -> 0x7CE3CF;
                case BARRIER -> 0xF59887;
                default -> 0xFFD58A;
            };
            meta.displayName(Component.text(name,TextColor.color(color)).decoration(TextDecoration.ITALIC,false));
            if(lines.length>0)meta.lore(Arrays.stream(lines).map(line->Component.text(line,TextColor.color(0xCCD6DB))
                    .decoration(TextDecoration.ITALIC,false)).toList());
        });
        return item;
    }
    private void retire(View view){
        view.registration=null;view.entries=List.of();
        Runnable release=()->{try{if(view.player.getOpenInventory().getTopInventory()==view.inventory)view.player.closeInventory();}finally{forget(view);}};
        if(Bukkit.isOwnedByCurrentRegion(view.player))release.run();
        else try{if(view.player.getScheduler().run(plugin,task->release.run(),()->forget(view))==null)forget(view);}
        catch(org.bukkit.plugin.IllegalPluginAccessException stopped){forget(view);}
    }
    private void forget(View view){views.remove(view);if(closed&&views.isEmpty())HandlerList.unregisterAll(this);}
    @EventHandler public void closed(InventoryCloseEvent event){if(event.getInventory().getHolder() instanceof View view)forget(view);}
    @Override public void close() { closed=true;categories.clear();for(var view:List.copyOf(views))retire(view);if(views.isEmpty())HandlerList.unregisterAll(this); }
    private static final class View implements InventoryHolder {
        final UUID viewer;
        final Player player;
        volatile Registration registration;
        volatile List<RecipeMenuService.Entry> entries;
        final boolean editing;
        final int page;
        final Consumer<Player> back;
        final boolean split;
        RecipeMenuService.Preview preview;
        int selected=-1;
        ItemStack original;
        int ingredientPage;
        Inventory inventory;
        View(Player player, Registration registration, List<RecipeMenuService.Entry> entries, boolean editing, int page,
             Consumer<Player> back, boolean split) {
            this.player=player;this.viewer=player.getUniqueId(); this.registration = registration; this.entries = entries; this.editing = editing; this.page = page;
            this.back = back;
            this.split = split;
        }
        @Override public Inventory getInventory() { return inventory; }
    }
}
