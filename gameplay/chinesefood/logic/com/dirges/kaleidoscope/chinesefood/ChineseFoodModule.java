package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.ExtensionShapes;
import com.dirges.kaleidoscope.runtime.effect.EffectHud;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Key;
import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import com.dirges.kaleidoscope.runtime.plugin.EffectModule;
import net.kaleidoscope.lib.api.KaleidoscopeModule;
import net.kaleidoscope.lib.api.ModuleContext;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import java.util.Set;
import com.dirges.kaleidoscope.runtime.plugin.RecipePreviews;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class ChineseFoodModule implements KaleidoscopeModule {
    private static final String LAVA="kaleidoscope_chinesefood:lava_swim";
    private Host host;

    @Override public void onEnable(ModuleContext context) { host=new Host(context); }
    @Override public void onActivate() {
        var furniture = host.context().own(new ExtensionShapes());
        host.context().registerListener(furniture);
        BlockBehaviors.register(Key.of("kaleidoscope_chinesefood:freezer"),
                (block, section) -> new ColdStorageBehavior(block, section, host));
        BlockBehaviors.register(Key.of("kaleidoscope_chinesefood:bowl_stack"),
                (block, section) -> new BowlStandBehavior(block, host));
        furniture.register("kaleidoscope_chinesefood:bowl_stack", BowlStandBehavior::shape, true);
        host.context().registerListener(host.context().own(new SkyLanterns(host, furniture)));
        host.context().registerListener(new StrawBeds(host));
        var gifts = new MidAutumn(host);
        host.context().registerListener(gifts);
        com.dirges.kaleidoscope.runtime.plugin.NativeDefinitions.advancements(host.context(), gifts::advancement);
        var previews = RecipePreviews.catalog(host.context(), Arrays.stream(ColdRecipe.values())
                .map(r -> new RecipePreviews.Conversion(
                        "kaleidoscope_chinesefood:freezer/" + r.name().toLowerCase(Locale.ROOT),
                        r.upper ? "冰箱 · 上层冷藏" : "冰箱 · 下层冷冻", r.input, r.output,
                        List.of("每格整堆加工，产量等于放入数量",
                                "首件 " + r.ticks(1) + " 刻，每多一件加 " + (r.ticks(2) - r.ticks(1)) + " 刻")))
                .toList());
        host.context().recipeMenus().register(new net.kaleidoscope.lib.api.recipe.RecipeMenuService.Category(
                "chinesefood:recipes", "国味配方", "kaleidoscopecookery.recipe.browse",
                "", viewer -> previews.get(), org.bukkit.Material.BOWL));
        host.context().registerCommand("kscf", List.of(), "kaleidoscopecookery.recipe.browse", (sender, command, label, args) -> {
            if (args.length != 1 || !args[0].equalsIgnoreCase("recipes")) sender.sendMessage("/kscf recipes");
            else if (sender instanceof Player player) host.context().recipeMenus().open(player, "chinesefood:recipes", false);
            else sender.sendMessage("请在游戏内打开配方菜单。");
            return true;
        }, (sender, command, label, args) -> args.length == 1 && "recipes".startsWith(args[0].toLowerCase(Locale.ROOT))
                ? List.of("recipes") : List.of());
        host.context().own(new Festival(host));
        var shapes=new JarShape();
        host.context().registerListener(shapes);
        host.context().own(shapes);
        host.context().registerListener(new FoodEvents(host.context().inventories()));
        host.context().registerListener(new YellowCroaker(host));
        var cats = new CroakerCats(host);
        host.context().own(cats);
        host.context().registerListener(cats);
        host.hud=new EffectHud(host);
        host.effects=new LavaSwim(host);
        host.context().registerCustomEffects(Set.of(LAVA),host.effects);
        host.effects.start();
    }
    @Override public void onReloadConfig() { host.effects.reloadSettings(host::reloadConfig); }

    @Override public void onDisable() {
        if(host!=null)try(var hud=host.hud; var effects=host.effects){} finally { host=null; }
    }

    private static final class Host extends EffectModule {
        private EffectHud hud;
        private LavaSwim effects;
        Host(ModuleContext context){super(context,"KaleidoscopeChineseFood",context.moduleVersion());}
        @Override public String namespace(){return "kaleidoscope_chinesefood";}
        @Override public long activation(){return 1;}
        @Override public void refreshEffectHud(Player player){hud.update(player,effects,null);}
        @Override public void heartbeatEffectHud(Player player){hud.heartbeat(player,effects,null);}
        @Override public void clearEffectHud(Player player){hud.remove(player);}
    }

    private static final class LavaSwim extends LivingEffects {
        LavaSwim(Host host){super(host);}
        @Override protected Set<String> supported(){return Set.of(LAVA);}
        @Override protected int effectColor(String id){return 0xff6600;}
        @Override protected void changed(LivingEntity entity){}
        @Override protected void tick(LivingEntity entity,int tick){
            if (!entity.isInLava() || !has(entity, LAVA)) return;
            if (entity.getFireTicks() > 0) entity.setFireTicks(0);
            if (entity.getFreezeTicks() > 0) entity.setFreezeTicks(0);
            if (!(entity instanceof Player player) || player.isInsideVehicle() || player.isFlying()
                    || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
            if (player.isSprinting() && !player.isSwimming()) player.setSwimming(true);
            if (player.isSwimming()) {
                var api = plugin.context().advancements();
                if (api.available() && !api.completed(player,LAVA)) api.awardCriterion(player,LAVA,"lava_swim");
            }
        }
        @EventHandler(ignoreCancelled=true)
        public void combust(EntityCombustEvent event) {
            if (event.getEntity() instanceof LivingEntity target && target.isInLava() && has(target, LAVA))
                event.setCancelled(true);
        }
        @EventHandler(ignoreCancelled=true)
        public void protect(EntityDamageEvent event){
            if(!(event.getEntity() instanceof LivingEntity target))return;
            if((event.getCause()==EntityDamageEvent.DamageCause.LAVA
                    || event.getCause()==EntityDamageEvent.DamageCause.FIRE_TICK && target.isInLava())
                    && has(target,LAVA))event.setCancelled(true);
        }
    }
}
