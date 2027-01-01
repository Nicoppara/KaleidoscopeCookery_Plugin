package net.kaleidoscope.lib.integration.advancement;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import com.fren_gor.ultimateAdvancementAPI.*;
import com.fren_gor.ultimateAdvancementAPI.advancement.*;
import com.fren_gor.ultimateAdvancementAPI.advancement.display.*;
import com.fren_gor.ultimateAdvancementAPI.advancement.tasks.*;
import com.fren_gor.ultimateAdvancementAPI.database.TeamProgression;
import com.fren_gor.ultimateAdvancementAPI.events.PlayerLoadingCompletedEvent;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.advancement.*;
import net.md_5.bungee.api.chat.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;

/** No module depends on UAA types. Each session owns exactly one namespace. */
public final class UltimateProvider implements AdvancementProvider {
    @Override public AdvancementService bind(ModuleContext context) {
        UltimateAdvancementAPI api = UltimateAdvancementAPI.getInstance(context.owner());
        Map<String,Tree> trees=new ConcurrentHashMap<>();
        context.own(()->{for(var tree:List.copyOf(trees.values()))tree.close();trees.clear();});
        return new AdvancementService() {
            public boolean available() { return context.owner().getServer().getPluginManager().isPluginEnabled("UltimateAdvancementAPI"); }
            public boolean awardCriterion(Player p, String id, String criterion) {
                int separator=id.indexOf(':');if(separator<1)return false;
                var tree=trees.get(id.substring(0,separator));return tree!=null&&tree.award(p,id.substring(separator+1),criterion);
            }
            public boolean completed(Player player,String id){int separator=id.indexOf(':');var tree=separator<1?null:trees.get(id.substring(0,separator));return tree!=null&&tree.completed(player,id.substring(separator+1));}
            public Session register(String namespace, List<Node> nodes, Consumer<Player> ready) {
                return create(namespace,new SourceAdvancements.Plan(nodes,Map.of(),Map.of(),Set.of()),ready);
            }
            public Session registerDefinitions(String namespace,Map<String,String> definitions,Consumer<Player> ready){
                var plan=SourceAdvancements.parse(namespace,definitions,id->context.craftEngine().createItem(id).orElseGet(()->new org.bukkit.inventory.ItemStack(org.bukkit.Material.PAPER)));
                return create(namespace,plan,ready);
            }
            private Session create(String namespace,SourceAdvancements.Plan plan,Consumer<Player> ready){
                if (!available()) throw new IllegalStateException("UltimateAdvancementAPI is unavailable");
                if (api.isAdvancementTabRegistered(namespace)) throw new IllegalArgumentException("Advancement namespace already owned: " + namespace);
                Tree tree = new Tree(api, context, namespace, plan, ready,value->trees.remove(namespace,value));trees.put(namespace,tree);
                return tree;
            }
        };
    }
    private static final class Tree implements AdvancementService.Session, Listener {
        final UltimateAdvancementAPI api;
        final ModuleContext context;
        final String namespace;
        final AdvancementTab tab;
        final Map<String, Advancement> targets = new HashMap<>();
        final Map<String,Advancement> nodes=new LinkedHashMap<>();
        final SourceAdvancements.Plan plan;
        final Consumer<Tree> removed;
        final Map<UUID, Set<String>> pending = new ConcurrentHashMap<>();
        final Consumer<Player> ready;
        volatile boolean closed;
        Tree(UltimateAdvancementAPI api, ModuleContext context, String namespace, SourceAdvancements.Plan plan, Consumer<Player> ready,Consumer<Tree> removed) {
            this.api=api; this.context=context; this.namespace=namespace; this.ready=ready;this.plan=plan;this.removed=removed;
            if (!namespace.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Invalid advancement namespace");
            tab=api.createAdvancementTab(namespace);
            try {
                Set<BaseAdvancement> children = new LinkedHashSet<>(); RootAdvancement root=null;
                for (var definition : plan.nodes()) {
                    if (nodes.containsKey(definition.id())) throw new IllegalArgumentException("Duplicate advancement " + definition.id());
                    Advancement parent=definition.parent()==null?null:nodes.get(definition.parent());
                    if (definition.parent()!=null && parent==null) throw new IllegalArgumentException("Parent must precede advancement: " + definition.id());
                    var display=new Display(definition);
                    Consumer<Player> reward=player->reward(player,definition.id());
                    Advancement node;
                    if (parent==null) {
                        if (root!=null || definition.groups()!=1) throw new IllegalArgumentException("Expected one single-group root");
                        root=new RootAdvancement(tab,definition.id(),display,"minecraft:textures/block/bricks.png"){
                            @Override public void giveReward(Player player){reward.accept(player);}
                        }; node=root;
                    } else if (definition.groups()>1) {
                        MultiTasksAdvancement multi=new Multi(definition.id(),display,parent,definition.groups()){
                            @Override public boolean isVisible(TeamProgression progression){return !plan.invisible().contains(definition.id())&&(definition.hidden()?isGranted(progression):super.isVisible(progression));}
                            @Override public void giveReward(Player player){reward.accept(player);}
                        };
                        Set<TaskAdvancement> tasks=new LinkedHashSet<>();
                        for(int group=0;group<definition.groups();group++) {
                            TaskAdvancement task=new TaskAdvancement(definition.id()+"__group_"+group,multi);
                            targets.put(key(definition.id(),group),task); tasks.add(task);
                        }
                        multi.registerTasks(tasks); node=multi;
                    } else if(definition.hidden()) node=new BaseAdvancement(definition.id(),display,parent) {
                        @Override public boolean isVisible(TeamProgression progression) { return !plan.invisible().contains(definition.id())&&isGranted(progression); }
                        @Override public void giveReward(Player player){reward.accept(player);}
                    };
                    else node=new BaseAdvancement(definition.id(),display,parent){@Override public void giveReward(Player player){reward.accept(player);}};
                    if(definition.groups()==1) targets.put(key(definition.id(),0),node);
                    nodes.put(definition.id(),node); if(node instanceof BaseAdvancement child)children.add(child);
                }
                if(root==null)throw new IllegalArgumentException("Missing advancement root");
                tab.registerAdvancements(root,children); if(plan.hasDisplay())tab.automaticallyShowToPlayers();
                context.registerListener(this);
                context.owner().getServer().getOnlinePlayers().forEach(player -> context.scheduler().entity(player, () -> loadedPlayer(player), null));
            } catch(Throwable error) { close(); throw error; }
        }
        private static String key(String id,int group){return id+"#"+group;}
        boolean completed(Player player,String id){var node=nodes.get(id);return !closed&&api.isLoaded(player)&&node!=null&&node.isGranted(player);}
        boolean award(Player player,String id,String criterion){
            var group=plan.criteria().getOrDefault(id,Map.of()).get(criterion);if(group==null||closed||!context.active())return false;
            if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)){context.scheduler().entity(player,()->award(player,id,criterion),null);return false;}
            boolean changed=false;
            for(int index:group){String key=key(id,index);var target=targets.get(key);if(target==null)continue;
                if(!api.isLoaded(player)){pending.computeIfAbsent(player.getUniqueId(),unused->ConcurrentHashMap.newKeySet()).add(key);continue;}
                if(!target.isGranted(player)){target.grant(player);changed=true;}}
            return changed;
        }
        private void reward(Player player,String id){
            var reward=plan.rewards().get(id);if(reward==null)return;
            if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)){context.scheduler().entity(player,()->reward(player,id),null);return;}
            if(reward.experience()>0)player.giveExp(reward.experience());
            for(String recipe:reward.recipes()){var key=org.bukkit.NamespacedKey.fromString(recipe);if(key!=null)player.discoverRecipe(key);}
        }
        public boolean loaded(Player player) { return !closed && api.isLoaded(player); }
        public void show(Player player) { if(!closed && loaded(player)&&plan.hasDisplay()) tab.showTab(player); }
        public void grant(Player player,String id,int group) {
            if(closed || !context.active())return;
            String key=key(id,group);
            if(!targets.containsKey(key))throw new IllegalArgumentException("Unknown advancement target: "+key);
            context.scheduler().entity(player,()->{
                if(closed)return;
                if(!api.isLoaded(player)){pending.computeIfAbsent(player.getUniqueId(),unused->ConcurrentHashMap.newKeySet()).add(key);return;}
                Advancement target=targets.get(key);if(target!=null&&!target.isGranted(player))target.grant(player);
            },null);
        }
        private void loadedPlayer(Player player) {
            if(closed||!context.active()||!api.isLoaded(player))return;
            if(!plan.criteria().isEmpty()){var root=nodes.get("root");if(root!=null&&!root.isGranted(player))root.grant(player,false);}
            show(player);Set<String> queued=pending.remove(player.getUniqueId());
            if(queued!=null)for(String key:queued){var target=targets.get(key);if(target!=null&&!target.isGranted(player))target.grant(player);}
            if(ready!=null)ready.accept(player);
        }
        @EventHandler public void loaded(PlayerLoadingCompletedEvent event) { context.scheduler().entity(event.getPlayer(),()->loadedPlayer(event.getPlayer()),null); }
        @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event){pending.remove(event.getPlayer().getUniqueId());}
        @Override public void close() {
            if(closed)return;closed=true;pending.clear();HandlerList.unregisterAll(this);
            if(api.isAdvancementTabRegistered(namespace)&&api.getAdvancementTab(namespace)==tab)api.unregisterAdvancementTab(namespace);
            removed.accept(this);
        }
    }
    private static final class Display extends AdvancementDisplay {
        final AdvancementService.Node definition;
        Display(AdvancementService.Node node) {
            super(node.icon(),node.title(),AdvancementFrameType.valueOf(node.frame().name()),node.toast(),node.announce(),node.x(),node.y(),node.description());definition=node;
        }
        public boolean usesComponentDisplay(){return true;}
        @Override public BaseComponent[] getChatTitle(){
            if(definition.titleKey()==null||definition.titleKey().isBlank()){
                BaseComponent[] text=TextComponent.fromLegacyText(definition.title());
                for(BaseComponent component:text) component.setColor(frameColor(definition.frame()));
                return text;
            }
            TranslatableComponent text=new TranslatableComponent(definition.titleKey());
            text.setFallback(definition.title());
            text.setColor(frameColor(definition.frame()));
            return new BaseComponent[]{text};
        }
        private static net.md_5.bungee.api.ChatColor frameColor(AdvancementService.Frame frame) {
            return switch (frame) {
                case TASK -> net.md_5.bungee.api.ChatColor.GREEN;
                case GOAL -> net.md_5.bungee.api.ChatColor.YELLOW;
                case CHALLENGE -> net.md_5.bungee.api.ChatColor.LIGHT_PURPLE;
            };
        }
        @Override public BaseComponent[] getChatDescription(){
            if(definition.descriptionKey()==null||definition.descriptionKey().isBlank())return super.getChatDescription();
            TranslatableComponent text=new TranslatableComponent(definition.descriptionKey());text.setFallback(definition.description());return new BaseComponent[]{text};
        }
    }
    private static class Multi extends MultiTasksAdvancement {
        Multi(String id,AdvancementDisplay display,Advancement parent,int groups){super(id,display,parent,groups);}
        @Override protected void reloadTasks(TeamProgression progression,Player player,boolean rewards){
            int total=0;for(TaskAdvancement task:getTasks())total+=progression.getProgression(task);
            advancementTab.getDatabaseManager().updateProgression(getKey(),progression,total);super.reloadTasks(progression,player,rewards);
        }
    }
}
