package com.dirges.kaleidoscope.tavern.drinking;

import com.dirges.kaleidoscope.runtime.effect.LivingEffects;
import net.kaleidoscope.lib.api.client.TipsyMotion;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import java.util.*;

public final class TavernEffects extends LivingEffects implements AutoCloseable {
    public static final double HIGH_HEELS_HEIGHT=.5;
    private static final String PREFIX = "kaleidoscope_tavern:";
    private static final String TIPSY = TipsyMotion.EFFECT;
    private static final Set<String> IDS = Set.of(TIPSY, PREFIX + "high_heels", PREFIX + "grass_stealth",
            PREFIX + "vision", PREFIX + "bloody_mary", PREFIX + "ardent_heat", PREFIX + "long_reach", PREFIX + "tomb_raider",
            PREFIX + "xp_drain", PREFIX + "upside_down", PREFIX + "zenith", PREFIX + "shriek_attack");
    private static final Set<String> FULL_IDS=IDS.stream().filter(id->!id.equals(GrassStealth.EFFECT)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private final TipsyCamera camera = new TipsyCamera();
    private final ExperienceDrain experience;
    private final Vision vision;
    private final GrassStealth grass;
    private final ArdentHeat ardent;
    private final BloodyMary bloody;
    private final TombRaider tomb;
    private final Zenith zenith;
    private final InstantWaves waves;

    public void grassVisibility(com.dirges.kaleidoscope.runtime.effect.TrackedLivingEffect.Visibility visibility) {
        grass.visibility(visibility);
    }

    public TavernEffects(AddonPlugin plugin) {
        super(plugin);
        var created=new ArrayList<AutoCloseable>();
        try {
            experience=new ExperienceDrain(plugin,this);created.add(experience);
            vision=new Vision(plugin,this);created.add(vision);
            grass=new GrassStealth(plugin,this);created.add(grass);
            ardent=new ArdentHeat(plugin,this);created.add(ardent);
            bloody=new BloodyMary(plugin,this);created.add(bloody);
            tomb=new TombRaider(plugin,this);created.add(tomb);
            zenith=new Zenith(plugin);created.add(zenith);
            waves=new InstantWaves(plugin);created.add(waves);
        } catch(RuntimeException|Error failure) {
            // A later native binding failure must not leave earlier transformers or listeners active.
            for(var resource:created.reversed())try{resource.close();}catch(Exception|LinkageError cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
    }
    @Override public Set<String> fullySupportedIds(){return FULL_IDS;}
    public boolean grassHidesModel(LivingEntity actor){return actor instanceof Player&&grass.hidden(actor,actor.getWorld());}
    @Override public void start() {grass.start();super.start();}
    int effectLevel(LivingEntity entity,String id) { return amplifier(entity,id); }
    void endArdentHeat(Player player){remove(player,ArdentHeat.EFFECT);}
    @Override protected int effectColor(String id){return color(id);}
    public static int color(String id) {
        return switch (id) {
            case TIPSY -> 0xFFD94A; case PREFIX + "high_heels" -> 0xE85BAA;
            case PREFIX + "grass_stealth" -> 0x71BDE7; case PREFIX + "vision" -> 0x408997;
            case PREFIX + "bloody_mary" -> 0xF73A36; case PREFIX + "ardent_heat" -> 0xFF6B35;
            case PREFIX + "long_reach" -> 0x8B6914; case PREFIX + "tomb_raider" -> 0xDAA520;
            case PREFIX + "xp_drain" -> 0x7CFC00; case PREFIX + "upside_down" -> 0x9B59B6;
            case PREFIX + "zenith" -> 0x87CEEB; case PREFIX + "shriek_attack" -> 0x0D4C4A;
            default -> 0x385DC6;
        };
    }
    protected Set<String> supported() { return IDS; }
    public boolean instant(String id) { return Set.of(PREFIX + "upside_down", PREFIX + "zenith", PREFIX + "shriek_attack").contains(id); }
    protected void departed(LivingEntity player) {
        if (player instanceof Player human) camera.forget(human);
        waves.departed(player);grass.departed(player); vision.departed(player);experience.departed(player);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent event) {
        camera.forget(event.getPlayer());
    }
    @EventHandler public void effectWorld(PlayerChangedWorldEvent event){camera.forget(event.getPlayer());experience.departed(event.getPlayer());vision.departed(event.getPlayer());grass.changedWorld(event.getPlayer());}

    @Override
    protected void changed(LivingEntity player) {
        if (player instanceof Player human && !has(player, TIPSY)) camera.reset(human);
        vision.changed(player);
        grass.changed(player);
        experience.changed(player);
        attribute(player, com.dirges.kaleidoscope.runtime.util.Attributes.get("step_height"), "high_heels", HIGH_HEELS_HEIGHT * (amplifier(player, PREFIX + "high_heels") + 1));
        refreshReach(player);
    }

    private volatile double maxReach = 1.5;
    @Override protected Runnable prepareEffects(org.bukkit.configuration.ConfigurationSection config) {
        double cap = limit(config, PREFIX + "long_reach", "max-extra-reach", 1.5, -1, 64);
        if (cap < 0 && cap != -1) throw new IllegalArgumentException("max-extra-reach must be -1 or non-negative");
        return () -> {
            maxReach = cap == -1 ? Double.POSITIVE_INFINITY : cap;
        };
    }

    public double maxExtraReach() { return maxReach; }

    public void refreshReach(LivingEntity player) {
        double reach = ((com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin)plugin).extraReach(amplifier(player, PREFIX + "long_reach") + 1);
        attribute(player, com.dirges.kaleidoscope.runtime.util.Attributes.get("block_interaction_range"), "long_reach_block", reach);
        attribute(player, com.dirges.kaleidoscope.runtime.util.Attributes.get("entity_interaction_range"), "long_reach_entity", reach);
    }

    @Override
    protected void tick(LivingEntity player, int tick) {
        experience.tick(player);
        if(has(player,Vision.EFFECT))vision.tick(player,remaining(player,Vision.EFFECT));
        if(has(player,GrassStealth.EFFECT))grass.tick(player,remaining(player,GrassStealth.EFFECT));
        if (player instanceof Player human && has(player, ArdentHeat.EFFECT)) ardent.tick(human,remaining(player,ArdentHeat.EFFECT));
        if (player instanceof Player human && has(player, TIPSY)) {
            if (plugin.clientCamera(human)) camera.reset(human);
            else camera.tick(human, remaining(player, TIPSY), plugin.tipsyStrength());
        }
    }

    @Override
    protected void performInstant(LivingEntity player, String id, int amplifier) {
        switch(id){case PREFIX+"zenith"->zenith.apply(player);case PREFIX+"upside_down"->waves.upsideDown(player);case PREFIX+"shriek_attack"->waves.shriek(player);
            default->throw new IllegalArgumentException("Unknown instant tavern effect: "+id);}
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void target(EntityTargetLivingEntityEvent event) {
        if(event.getEntity() instanceof LivingEntity&&Bukkit.isOwnedByCurrentRegion(event.getEntity())&&event.getTarget()!=null&&grass.hidden(event.getTarget(),event.getEntity().getWorld()))event.setCancelled(true);
    }

    @Override public void close() {
        try(var xp=experience;var sight=vision;var stealth=grass;var collision=ardent;var blood=bloody;var disarming=tomb;var summit=zenith;var instant=waves){
            // Preserve shutdown order while attempting every native cleanup after a failure.
        }finally{super.close();}
    }
}
