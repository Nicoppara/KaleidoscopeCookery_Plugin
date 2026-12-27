package com.dirges.kaleidoscope.runtime.plugin;

import com.dirges.kaleidoscope.runtime.block.behavior.WorkstationBehavior;
import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.recipe.RecipeBook;
import com.dirges.kaleidoscope.runtime.recipe.StationRecipe;
import com.dirges.kaleidoscope.runtime.effect.EffectProfiles;
import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.item.NativeConsumptionBridge;
import net.kaleidoscope.lib.api.recipe.RecipeMenuService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipInputStream;

public abstract class AddonPlugin extends EffectModule implements TabCompleter {
    protected AddonPlugin(net.kaleidoscope.lib.api.ModuleContext context, String legacyName) {
        super(context, legacyName, "0.2.0");
    }
    public java.nio.file.Path contentRoot() {
        var ce=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");
        if(ce==null)throw new IllegalStateException("CraftEngine is required");
        return ce.getDataFolder().toPath().resolve("resources").resolve(namespace());
    }
    protected void registerCommand(String name,String description,java.util.List<String> aliases,io.papermc.paper.command.brigadier.BasicCommand command) {
        context().registerCommand(name,aliases,command.permission(),
                (sender, ignored, label, args) -> { try { executeNativeCommand(command,source(sender),args); } catch(com.mojang.brigadier.exceptions.CommandSyntaxException error) { sender.sendMessage(error.getMessage()); } return true; },
                (sender, ignored, label, args) -> java.util.List.copyOf(command.suggest(source(sender),args)));
    }
    private io.papermc.paper.command.brigadier.CommandSourceStack source(CommandSender sender) {
        return (io.papermc.paper.command.brigadier.CommandSourceStack)com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().commandSource(sender);
    }
    private static void executeNativeCommand(io.papermc.paper.command.brigadier.BasicCommand command,io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args)throws com.mojang.brigadier.exceptions.CommandSyntaxException {command.execute(source,args);}

    protected void registerCommand(String name,String description,io.papermc.paper.command.brigadier.BasicCommand command) {
        registerCommand(name,description,java.util.List.of(),command);
    }
    private volatile long activation;
    public final long activation(){return activation;}
    private volatile long contentGeneration;
    public long contentGeneration(){return contentGeneration;}
    private RecipeBook recipes;
    private EffectProfiles effectProfiles;
    private com.dirges.kaleidoscope.runtime.effect.EffectHud effectHud;
    public final void refreshEffectHud(Player player){if(effectHud!=null)effectHud.update(player,effects(),null);}
    public final void heartbeatEffectHud(Player player) {
        if (effectHud != null) effectHud.heartbeat(player, effects(), null);
    }
    public final boolean clientCamera(Player player) {
        return effectHud != null && effectHud.clientCamera(player);
    }
    public float tipsyStrength() { return net.kaleidoscope.lib.api.client.TipsyMotion.DEFAULT_STRENGTH; }
    public final void clearEffectHud(Player player){if(effectHud!=null)effectHud.remove(player);}
    private volatile NativeConsumptionBridge nativeConsumption;
    private java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> nestedFood;
    public final java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> nestedFoodHandler() { return isEnabled() ? nestedFood : null; }
    public final java.util.function.Function<org.bukkit.entity.LivingEntity, AutoCloseable> nativeConsumptionNesting() { return nativeConsumption == null ? null : nativeConsumption.nativeNesting(); }
    public final java.util.function.BiFunction<org.bukkit.entity.LivingEntity, ItemStack, Boolean> nativeConsumptionGate() { return nativeConsumption == null ? null : nativeConsumption.nativeGate(); }
    public final java.util.function.Function<org.bukkit.entity.LivingEntity, Map<String, Integer>> effectDurations() {
        return !isEnabled() || effects() == null ? null : actor -> {
            Map<String, Integer> snapshot = new HashMap<>(effects().durations(actor));
            return Map.copyOf(snapshot);
        };
    }
    public final java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, Map<String, Integer>> boostNewEffects() {
        return !isEnabled() || effects() == null ? null : (actor, before) -> { effects().boostNew(actor, before); };
    }
    public final java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> nativeConsumptionDispatcher() {
        return nativeConsumption == null ? null : nativeConsumption.nativeDispatcher();
    }
    public final java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> nativeConsumptionHandler() {
        return nativeConsumption == null ? null : nativeConsumption.nativeHandler();
    }
    public abstract String namespace();
    public abstract String commandName();
    public abstract LivingEffects effects();
    private LivingEffects effectService(String id){var primary=effects();if(primary!=null&&primary.supportedIds().contains(id))return primary;return null;}
    public final boolean applyCustomEffect(org.bukkit.entity.LivingEntity actor,String id,int ticks,int amplifier){var service=effectService(id);return isEnabled()&&service!=null&&service.apply(actor,id,ticks,amplifier);}
    public final boolean hasCustomEffect(org.bukkit.entity.LivingEntity actor,String id){var service=effectService(id);return isEnabled()&&service!=null&&service.has(actor,id);}
    public WorkstationController createController(BlockEntity entity, String station) {
        throw new IllegalArgumentException("Unknown workstation: "+station);
    }
    protected final <T extends AutoCloseable> T manage(T service) {
        context().own(service);
        return service;
    }
    protected final void registerManagedParser(RetainingSectionParser parser) {
        var manager = CraftEngine.instance().packManager();
        manager.registerConfigSectionParser(parser);
        context().own(() -> manager.unregisterConfigSectionParser(parser));
    }
    private com.dirges.kaleidoscope.runtime.block.ExtensionShapes extensionShapes;
    protected final void registerBlockShape(String id, java.util.function.Function<net.momirealms.craftengine.core.block.ImmutableBlockState,double[][]> shape, boolean solid) {
        if(extensionShapes==null) {
            extensionShapes=manage(new com.dirges.kaleidoscope.runtime.block.ExtensionShapes());
            context().registerListener(extensionShapes);
        }
        extensionShapes.register(id,shape,solid);
    }
    public RecipeBook recipes() { return recipes; }
    public EffectProfiles effectProfiles() { return effectProfiles; }
    protected Set<String> additionalStations() { return Set.of(); }
    protected List<String> additionalRecipeDescriptions(String station) { return List.of(); }
    protected List<RecipeMenuService.Entry> additionalRecipeEntries() { return List.of(); }
    protected void additionalStatus(CommandSender sender) { }
    protected void registerNativeConsumption(java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> callback) {
        registerNativeConsumption(callback, callback);
    }
    protected void registerNativeConsumption(java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> callback,
                                             java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> nested) {
        registerNativeConsumption(callback, nested, null);
    }
    protected void registerNativeConsumption(java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> callback,
                                             java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> nested,
                                             java.util.function.BiPredicate<org.bukkit.entity.LivingEntity, ItemStack> permission) {
        if (nativeConsumption != null) throw new IllegalStateException("Native consumption already registered");
        nestedFood = consumptionCallback(nested);
        nativeConsumption = NativeConsumptionBridge.register(this, consumptionCallback(callback), nestedFood, permission);
    }
    private java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> consumptionCallback(java.util.function.BiConsumer<org.bukkit.entity.LivingEntity, ItemStack> callback) {
        return (actor, food) -> {
            if (food.getType() == org.bukkit.Material.MILK_BUCKET) {
                effects().cure(actor);
            }
            callback.accept(actor, food);
        };
    }

    protected EffectProfiles.LegacySecondProfile legacySecondProfiles() { return (path, item, profile) -> false; }

    @Override
    public void onLoad() { ManualContentPack.require(contentRoot());try{com.dirges.kaleidoscope.runtime.item.PortableItemData.restore(contentRoot(),namespace());}catch(IOException failure){throw new IllegalStateException("Cannot restore module item configuration for migration",failure);} }

    @Override
    public void onEnable() {
        activation++;
        context().registerPermission(namespace()+".admin",org.bukkit.permissions.PermissionDefault.OP);
        context().registerPermission(namespace()+".recipe.browse",org.bukkit.permissions.PermissionDefault.TRUE);
        context().messages().defaults(java.util.Map.of(
                "command.denied", "<red>没有管理员权限</red>",
                "recipe.empty", "<gray>暂无可用配方</gray>",
                "recipe.detail", "<gold>{id}</gold><newline><gray>{details}</gray>"));
        com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup.install(this);
        effectHud=new com.dirges.kaleidoscope.runtime.effect.EffectHud(this);
        saveDefaultConfig();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
            public void quit(org.bukkit.event.player.PlayerQuitEvent event) { ItemDisplaySlots.forget(event.getPlayer().getUniqueId(), event.getPlayer()); }
            @org.bukkit.event.EventHandler
            public void registered(org.bukkit.event.player.PlayerRegisterChannelEvent event) {
                effectHud.channelChanged(event.getPlayer(), event.getChannel());
            }
            @org.bukkit.event.EventHandler
            public void unregistered(org.bukkit.event.player.PlayerUnregisterChannelEvent event) {
                effectHud.channelChanged(event.getPlayer(), event.getChannel());
            }
            @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
            public void reload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event){contentGeneration++;}
        });
        recipes = new RecipeBook(this);
        boolean editableStations = Set.of("grilling", "tavern").contains(context().id());
        if (editableStations) context().gui().register(new net.kaleidoscope.lib.api.gui.MenuSchema(context().id()+":result_editor",
                "<dark_gray>配方管理 · 成品", 4, Map.of("current",List.of(4), "previous",List.of(11),
                "result",List.of(13), "next",List.of(15), "cancel",List.of(27), "reset",List.of(30), "save",List.of(35))));
        var previews = RecipePreviews.catalog(context(), List.of());
        context().recipeMenus().register(new net.kaleidoscope.lib.api.recipe.RecipeMenuService.Category(
                context().id()+":recipes", switch(context().id()) {
                    case "grilling" -> "烟火配方";
                    case "end" -> "末地配方";
                    case "nether" -> "下界配方";
                    case "worldliquor" -> "世界名酒配方";
                    default -> "酒馆配方";
                },
                namespace()+".recipe.browse",
                editableStations ? namespace()+".admin" : "",viewer->recipeEntries(previews.get())));
        effectProfiles = new EffectProfiles(this, legacySecondProfiles());
        CraftEngine.instance().packManager().registerConfigSectionParser(recipes);
        CraftEngine.instance().packManager().registerConfigSectionParser(effectProfiles);
        BlockBehaviors.register(Key.of(namespace() + ":workstation"),
                (block, section) -> new WorkstationBehavior(block, this, section.getString("station", "")));
        registerCommands();
        getLogger().info("Registered CE recipe/effect parsers and workstation behavior; data loads through /ce reload all.");
    }
    protected void registerCommands() {context().registerCommand(commandName(),List.of(),null,this,this);}

    @Override public void onDisable() {
        try(var hud=effectHud;var consumption=nativeConsumption){
            try{if(recipes!=null)CraftEngine.instance().packManager().unregisterConfigSectionParser(recipes);}
            finally{try{if(effectProfiles!=null)CraftEngine.instance().packManager().unregisterConfigSectionParser(effectProfiles);}
                finally{ItemDisplaySlots.close(this);}}
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return executeCommand(sender,label,args);
    }
    public final void reloadSettings() {
        effects().reloadSettings(this::reloadConfig);
        afterSettingsReload();
    }
    protected void afterSettingsReload() {}

    protected boolean executeCommand(CommandSender sender,String label,String[] args) {
        if (args.length == 0) {
            sender.sendMessage("/" + label + " recipes [设备] [页码] | status | give <玩家> <物品ID> [数量] | reload");
            return true;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "recipes" -> {
                    String station = args.length > 1 ? args[1] : "all";
                    if(sender instanceof Player player && station.equals("all")) {
                        context().recipeMenus().open(player,context().id()+":recipes",false);
                        return true;
                    }
                    int page = args.length > 2 ? Math.max(1, Integer.parseInt(args[2])) : 1;
                    List<String> list = new ArrayList<>(recipes.all().stream().filter(recipe -> station.equals("all") || recipe.station().equals(station))
                            .map(recipe -> recipe.station() + ": " + String.join(" + ", recipe.ingredients().stream().map(group -> String.join("/", group)).toList())
                                    + " → " + recipe.result() + " ×" + recipe.count()).toList());
                    list.addAll(additionalRecipeDescriptions(station));
                    sender.sendMessage("配方 " + station + " 第 " + page + "/" + Math.max(1, (list.size() + 5) / 6) + " 页");
                    list.stream().skip((long) (page - 1) * 6).limit(6).forEach(sender::sendMessage);
                }
                case "status" -> {
                    long items = CraftEngineItems.loadedItems().keySet().stream().filter(key -> key.namespace().equals(namespace())).count();
                    Set<String> missing = new TreeSet<>();
                    for (StationRecipe recipe : recipes.all()) {
                        if (Items.create(recipe.result(), 1) == null) missing.add(recipe.result());
                        for (Set<String> group : recipe.ingredients()) {
                            if (group.stream().noneMatch(id -> Items.create(id, 1) != null)) missing.add(String.join("|", group));
                        }
                    }
                    sender.sendMessage(getName() + ": CE物品=" + items + ", 通用设备配方=" + recipes.all().size() + ", 未解析引用=" + missing.size());
                    if (!missing.isEmpty()) sender.sendMessage(String.join(", ", missing));
                    Set<String> full=effects().fullySupportedIds();Set<String> partial=new HashSet<>(effects().supportedIds());partial.removeAll(full);
                    Set<String> unsupported = effectProfiles.unimplemented(full,partial);
                    sender.sendMessage("CE效果配置中未完整支持的自定义效果=" + unsupported.size());
                    if (!unsupported.isEmpty()) sender.sendMessage(String.join(", ", unsupported));
                    additionalStatus(sender);
                }
                case "reload" -> {
                    if (!admin(sender)) return true;
                    if (args.length != 1) throw new IllegalArgumentException("用法 /" + label + " reload");
                    reloadSettings();
                    sender.sendMessage("已重载 config.yml 和 effects.yml，CE 内容请用 /ce reload all");
                }
                case "give" -> {
                    if (!admin(sender)) return true;
                    if (args.length < 3) throw new IllegalArgumentException("用法：give <玩家> <物品ID> [数量]");
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) throw new IllegalArgumentException("玩家未在线");
                    String id = args[2].contains(":") ? args[2] : namespace() + ":" + args[2];
                    int count = args.length > 3 ? Integer.parseInt(args[3]) : 1;
                    if (count < 1 || count > 64) throw new IllegalArgumentException("数量必须为 1~64");
                    net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(target).run(this, task -> {
                        ItemStack item = Items.create(id, count);
                        if (item == null) target.sendMessage("物品未注册：" + id);
                        else Items.give(target, item);
                    }, null);
                    sender.sendMessage("已提交发放：" + id + " ×" + count);
                }
                default -> sender.sendMessage("未知子命令");
            }
        } catch (IllegalArgumentException error) { sender.sendMessage(error.getMessage()); }
        return true;
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission(namespace() + ".admin")) return true;
        context().messages().send(sender,"command.denied");
        return false;
    }

    private List<RecipeMenuService.Entry> recipeEntries(List<RecipeMenuService.Entry> previews) {
        List<RecipeMenuService.Entry> entries = new ArrayList<>(previews);
        var snapshot = recipes.all();
        for (StationRecipe recipe : snapshot) {
            String method = switch (recipe.station()) {
                case "shaker" -> "摇壶调酒";
                case "grill" -> "烧烤架烤制";
                case "oil_press" -> "榨油机压榨";
                default -> recipe.station().replace('_', ' ');
            };
            List<String> instructions = switch (recipe.station()) {
                case "shaker" -> List.of("装入三份原料，空手拿起雪克杯", "手持雪克杯摇制，再倒入放好的空酒杯");
                case "grill" -> List.of("放上烧烤架，按烤制阶段翻面和调味");
                default -> List.of();
            };
            Set<String> containers = recipe.carrier().isBlank() ? Set.of() : Set.of(recipe.carrier());
            if (recipe.station().equals("shaker") && containers.isEmpty()) {
                containers = Set.of("kaleidoscope_tavern:empty_glassware");
            }
            var entry = recipeEntry(recipe.id(), method, recipe.ingredients(), containers,
                    recipe.result(), recipe.count(), instructions);
            if (com.dirges.kaleidoscope.runtime.recipe.StationOverrides.supported(recipe)) {
                var preview = entry.preview();
                entry = new RecipeMenuService.Entry(recipe.id(),
                        p -> recipeIcon(recipe.result(), 1, List.of(method, recipe.id(), "原料 · "+recipe.ingredients().stream()
                                .map(group -> group.stream().sorted().findFirst().orElse("?")).collect(java.util.stream.Collectors.joining(" + ")))), entry.browse(),
                        p -> editResult(p, snapshot, recipe, recipe.result()), preview);
            }
            entries.add(entry);
        }
        entries.addAll(additionalRecipeEntries());
        return List.copyOf(entries);
    }

    private void editResult(Player player, List<StationRecipe> snapshot, StationRecipe recipe, String selected) {
        if (!context().active() || !player.hasPermission(namespace()+".admin")) return;
        var choices = recipes.overrides().choices(recipe);
        int index = choices.indexOf(selected);
        if (snapshot != recipes.all() || index < 0) {
            player.closeInventory();
            player.sendMessage("配方已更新，请重新打开管理菜单。");
            return;
        }
        var window = context().gui().create(context().id()+":result_editor", player, Map.of());
        window.item("current", recipeIcon(recipe.result(), 1, List.of("当前成品", recipe.id())), click -> {});
        window.item("result", recipeIcon(selected, 1, List.of("新成品 "+(index+1)+" / "+choices.size(), selected)), click -> {});
        var arrow = new ItemStack(org.bukkit.Material.ARROW);
        window.item("previous", recipeLabel(arrow.clone(), "上一个成品", List.of()), click ->
                editResult(player, snapshot, recipe, choices.get(Math.floorMod(index - 1, choices.size()))));
        window.item("next", recipeLabel(arrow, "下一个成品", List.of()), click ->
                editResult(player, snapshot, recipe, choices.get((index + 1) % choices.size())));
        window.item("cancel", recipeLabel(new ItemStack(org.bukkit.Material.OAK_DOOR), "取消并返回", List.of()),
                click -> player.performCommand("ksrecipes edit"));
        window.item("reset", recipeLabel(new ItemStack(org.bukkit.Material.MILK_BUCKET), "恢复 CE 默认成品", List.of("点击立即恢复")),
                click -> saveResult(player, snapshot, recipe, null));
        window.item("save", recipeLabel(new ItemStack(org.bukkit.Material.LIME_DYE), "保存成品", List.of(selected)),
                click -> saveResult(player, snapshot, recipe, selected));
        window.open();
    }

    private void saveResult(Player player, List<StationRecipe> snapshot, StationRecipe recipe, String selected) {
        if (!context().active() || !player.hasPermission(namespace()+".admin")) return;
        if (selected != null && Items.create(selected, 1) == null) {
            player.sendMessage("此成品当前不可用。");
            return;
        }
        player.closeInventory();
        var author = player.getUniqueId();
        context().scheduler().async(() -> {
            String message;
            try {
                recipes.overrides().save(snapshot, recipe, selected);
                getLogger().info(author+" updated "+recipe.id()+" -> "+Objects.toString(selected, "CE default"));
                message = "已保存配方 "+recipe.id()+"，新制作将使用更新后的成品。";
            } catch (IllegalStateException stale) {
                message = "配方已更新，本次修改未保存，请重新打开管理菜单。";
            } catch (IOException | RuntimeException failure) {
                getLogger().log(java.util.logging.Level.WARNING, "Cannot save "+recipe.id(), failure);
                message = "配方保存失败，请查看控制台。";
            }
            String feedback = message;
            context().scheduler().entity(player, () -> player.sendMessage(feedback), () -> {});
        });
    }

    protected final RecipeMenuService.Entry recipeEntry(String id, String method, List<Set<String>> ingredients,
                                                       Set<String> containers, String result, int count,
                                                       List<String> instructions) {
        return previewEntry(id, method, ingredients, containers, result, count, instructions);
    }

    static RecipeMenuService.Entry previewEntry(String id, String method, List<Set<String>> ingredients,
                                                 Set<String> containers, String result, int count,
                                                 List<String> instructions) {
        return new RecipeMenuService.Entry(id, viewer -> recipeIcon(result, 1, List.of(method)), viewer -> {}, null,
                viewer -> new RecipeMenuService.Preview(
                        ingredients.stream().map(group -> recipeOptions(group, "原料")).toList(),
                        recipeOptions(containers, "容器"),
                        recipeIcon(result, count, List.of("产物 ×" + count)),
                        recipeLabel(new ItemStack(org.bukkit.Material.BOOK), method, instructions)));
    }

    private static List<ItemStack> recipeOptions(Set<String> ids, String label) {
        if (ids.stream().anyMatch(id -> id.startsWith("#"))) {
            Set<String> expanded = new LinkedHashSet<>();
            for (var id : ids) {
                if (!id.startsWith("#")) expanded.add(id);
                else CraftEngine.instance().itemManager().itemIdsByTag(Key.of(id.substring(1)))
                        .forEach(item -> expanded.add(item.key().asString()));
            }
            if (expanded.isEmpty()) return List.of(recipeLabel(new ItemStack(org.bukkit.Material.PAPER),
                    String.join(" / ", ids), List.of(label)));
            ids = expanded;
        }
        List<String> tooltip = ids.size() > 1 ? List.of(label, "点击切换可用选项") : List.of(label);
        return ids.stream().sorted().map(id -> recipeIcon(id, 1, tooltip)).toList();
    }

    private static ItemStack recipeIcon(String id, int count, List<String> tooltip) {
        ItemStack item = Items.create(id, 1);
        boolean missing = item == null;
        if (missing) item = new ItemStack(org.bukkit.Material.PAPER);
        item.setAmount(Math.min(count, item.getMaxStackSize()));
        String fallback = missing ? id.substring(id.indexOf(':') + 1).replace('_', ' ') : null;
        return recipeLabel(item, fallback, tooltip);
    }

    private static ItemStack recipeLabel(ItemStack item, String name, List<String> tooltip) {
        var meta = item.getItemMeta();
        if (name != null) meta.displayName(Component.text(name).decoration(TextDecoration.ITALIC, false));
        meta.lore(tooltip.stream().<Component>map(line -> Component.text(line).decoration(TextDecoration.ITALIC, false)).toList());
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return completeCommand(sender,args);
    }
    protected List<String> completeCommand(CommandSender sender,String[] args) {
        if (args.length == 1) return List.of("recipes", "status", "give", "reload").stream().filter(s -> s.startsWith(args[0])).toList();
        if (args.length == 2 && args[0].equals("recipes")) return java.util.stream.Stream.concat(recipes.all().stream().map(StationRecipe::station), additionalStations().stream()).distinct().toList();
        if (args.length == 3 && args[0].equals("give")) return CraftEngineItems.loadedItems().keySet().stream()
                .filter(key -> key.namespace().equals(namespace())).map(Key::asString).filter(id -> id.startsWith(args[2])).toList();
        return List.of();
    }
}
