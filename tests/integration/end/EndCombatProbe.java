import java.lang.reflect.Field;
import java.util.*;
import java.util.logging.Level;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.damage.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Run only on an isolated 26.2 test world with the seven shipped modules. */
public final class EndCombatProbe extends JavaPlugin implements CommandExecutor, Listener {
    private final List<Entity> spawned = new ArrayList<>();
    private final Map<UUID,List<Double>> hits = new HashMap<>();
    private UUID veto;
    private World world;

    @Override public void onEnable() {
        getCommand("endcombatprobe").setExecutor(this);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (event.getEntity().getUniqueId().equals(veto)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void record(EntityDamageEvent event) {
        var log = hits.get(event.getEntity().getUniqueId());
        if (log != null) log.add(event.getFinalDamage());
    }

    private void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private <T extends LivingEntity> T mob(int x, int z, Class<T> type, boolean armor) {
        var entity = world.spawn(new Location(world,x+.5,249,z+.5),type, creature -> {
            creature.setGravity(false);
            creature.setAI(false);
            creature.setPersistent(false);
            creature.setSilent(true);
            creature.setRemoveWhenFarAway(false);
            creature.getAttribute(Attribute.MAX_HEALTH).setBaseValue(120);
            creature.setHealth(120);
            if (armor) creature.getAttribute(Attribute.ARMOR).setBaseValue(15);
        });
        spawned.add(entity);
        hits.put(entity.getUniqueId(), new ArrayList<>());
        return entity;
    }

    private void finish() {
        for (var entity : spawned) if (entity.isValid()) entity.remove();
        spawned.clear();
        hits.clear();
        veto = null;
        world.removePluginChunkTicket(0,0,this);
    }

    private void fail(Throwable issue) {
        getLogger().log(Level.SEVERE, "END_COMBAT_FAIL", issue);
        finish();
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        world = Bukkit.getWorlds().getFirst();
        world.getChunkAtAsync(0,0).thenAccept(c -> Bukkit.getRegionScheduler().execute(this,world,0,0,() -> {
            world.addPluginChunkTicket(0,0,this);
            // A chunk future may complete before its entities become active on Folia.
            // Wait for the ticket to take effect before creating the targets for the synchronous hit.
            Bukkit.getRegionScheduler().runDelayed(this, world, 0, 0, ignored -> {
                try {
                    world.getChunkAt(0, 0).getEntities();
                    run();
                } catch (Throwable issue) { fail(issue); }
            }, 5);
        }));
        return true;
    }

    private void run() throws Exception {
        var attacker = mob(1,1,ArmorStand.class,false);
        var equipment = Objects.requireNonNull(attacker.getEquipment());
        var blade = CraftEngineItems.byId(Key.of("kaleidoscope_end:dragon_tooth_knife")).buildBukkitItem();
        var attrs = Objects.requireNonNull(blade.getItemMeta().getAttributeModifiers(Attribute.ATTACK_DAMAGE));
        check(attrs.stream().anyMatch(a -> a.getAmount()==11),"dragon knife base modifier "+attrs);
        var attack = DamageSource.builder(DamageType.MOB_ATTACK).withCausingEntity(attacker)
                .withDirectEntity(attacker).build();
        // Reference sequence uses two unmodified native hits with the same armor and no reset of invulnerability.
        var normal = mob(2,1,Cow.class,false);
        var control = mob(3,1,Enderman.class,false);
        var protectedControl = mob(4,1,Enderman.class,true);
        for (var ref : List.of(control,protectedControl)) {
            ref.damage(12,attack);
            ref.damage(33,attack);
        }
        check(hits.get(control.getUniqueId()).size()==2 && Math.abs(control.getHealth()-87)<.01,
                "unexpected baseline "+hits.get(control.getUniqueId()));
        var actual = mob(5,1,Enderman.class,false);
        var protectedMob = mob(6,1,Enderman.class,true);
        var cancelled = mob(7,1,Enderman.class,false);
        var stronger = mob(8,1,Enderman.class,false);
        veto = cancelled.getUniqueId();
        equipment.setItemInMainHand(blade);
        for (var victim : List.of(normal,actual,protectedMob,cancelled)) victim.damage(12,attack);
        stronger.damage(40,attack);
        veto = null;
        equipment.setItemInMainHand(ItemStack.empty());
        enchantments(attacker);
        Bukkit.getRegionScheduler().runDelayed(this,world,0,0,ignored -> {
            try {
                check(actual.isValid() && protectedMob.isValid(),"target despawned");
                check(actual.getHealth()==control.getHealth(),"unarmored "+actual.getHealth()+" "+hits.get(actual.getUniqueId()));
                check(Math.abs(protectedMob.getHealth()-protectedControl.getHealth())<.001,"armored "+protectedMob.getHealth()
                        +" expected "+protectedControl.getHealth()+" "+hits.get(protectedMob.getUniqueId()));
                check(hits.get(actual.getUniqueId()).size()==2,"missing second event");
                check(normal.getHealth()==108 && cancelled.getHealth()==120 && stronger.getHealth()==80,
                        "eligibility/cancellation/invulnerability "+normal.getHealth()+" "+cancelled.getHealth()+" "+stronger.getHealth());
                getLogger().info("END_COMBAT_PASS base=11 native="+(120-actual.getHealth())+" armored="+(120-protectedMob.getHealth())
                        +" cancelled=true stronger=true shotSwap=true assault=true echo=true");
            } catch (Throwable issue) { getLogger().log(Level.SEVERE, "END_COMBAT_FAIL", issue); }
            finally { finish(); }
        },4);
    }

    private static Field field(Object owner, String key) throws ReflectiveOperationException {
        var member=owner.getClass().getDeclaredField(key);
        member.setAccessible(true);
        return member;
    }

    private void erosion(LivingEntity attacker) {
        var effects=Bukkit.getServicesManager().load(net.kaleidoscope.lib.api.effect.CustomEffectService.class);
        String id="kaleidoscope_end:void_erosion";
        var saved=mob(9,3,Cow.class,false);
        check(effects.apply(saved,id,200,0) && effects.has(saved,id),"void effect unavailable");
        saved.damage(130,DamageSource.builder(DamageType.GENERIC).build());
        check(saved.getHealth()==1 && !effects.has(saved,id),"survival did not spend effect "+saved.getHealth());
        for(var type:List.of(DamageType.GENERIC_KILL,DamageType.OUT_OF_WORLD)){
            var victim=mob(10,3,Cow.class,false);
            check(effects.apply(victim,id,200,0),"apply before forced death");
            effects.apply(victim,"kaleidoscope_end:mint",200,0);
            effects.apply(victim,"kaleidoscope_world_liquor:tequila",200,0);
            check(effects.apply(victim,"kaleidoscope_grilling:heavy_metal",200,0),"heavy metal");
            check(effects.apply(victim,"kaleidoscope_grilling:invincible",200,0),"invincible");
            victim.damage(150,DamageSource.builder(type).build());
            check(victim.isDead(),"blocked forced death "+type+" health="+victim.getHealth());
        }
        var command=mob(10,5,Cow.class,false);
        for(String effect:List.of(id, "kaleidoscope_grilling:heavy_metal", "kaleidoscope_grilling:invincible",
                "kaleidoscope_nether:star_blessing", "kaleidoscope_world_liquor:tequila")) {
            check(effects.apply(command,effect,200,0),"command setup "+effect);
        }
        ((org.bukkit.craftbukkit.entity.CraftLivingEntity)command).getHandle().kill(
                ((org.bukkit.craftbukkit.CraftWorld)world).getHandle());
        check(command.isDead(),"native /kill blocked by stacked effects");
        var direct=mob(11,3,Cow.class,false);
        effects.apply(direct,id,200,0);
        direct.setHealth(0);
        check(direct.isDead(),"direct kill intercepted");
        var mint=mob(12,3,Cow.class,false);
        check(effects.apply(mint,"kaleidoscope_end:mint",200,0),"mint apply");
        mint.damage(10,DamageSource.builder(DamageType.MAGIC).build());
        check(Math.abs(mint.getHealth()-114)<.01,"mint reduction "+mint.getHealth());
        var blessed=mob(9,6,Cow.class,false);
        check(effects.apply(blessed,"kaleidoscope_nether:star_blessing",200,0),"blessing");
        blessed.damage(10,DamageSource.builder(DamageType.GENERIC).build());
        check(Math.abs(blessed.getHealth()-113.5)<.01,"blessing reduction "+blessed.getHealth());
        var tequila=mob(10,6,Cow.class,false);
        check(effects.apply(tequila,"kaleidoscope_world_liquor:tequila",200,3),"tequila");
        tequila.damage(100,DamageSource.builder(DamageType.GENERIC).build());
        check(Math.abs(tequila.getHealth()-48)<.01,"tequila cap "+tequila.getHealth());
        var crimson=mob(11,6,Cow.class,false);
        check(effects.apply(attacker,"kaleidoscope_nether:crimson",200,4),"crimson");
        crimson.damage(10,DamageSource.builder(DamageType.MOB_ATTACK).withDirectEntity(attacker).withCausingEntity(attacker).build());
        check(Math.abs(crimson.getHealth()-106.5)<.01,"crimson cap "+crimson.getHealth());
        effects.clear(attacker,"kaleidoscope_nether:crimson");
        getLogger().info("BALANCE_CAPS_PASS");
        var armored=mob(13,3,Cow.class,true);
        check(effects.apply(attacker,id,200,0),"attacker effect");
        armored.damage(10,DamageSource.builder(DamageType.MOB_ATTACK).withDirectEntity(attacker).withCausingEntity(attacker).build());
        check(armored.getHealth()==110,"penetration "+armored.getHealth());
        effects.clear(attacker,id);
        getLogger().info("EROSION_PASS nativeKill=true lethal=true kill=true void=true setHealth=true mint=true armor=true");
    }

    private void enchantments(LivingEntity attacker) throws Exception {
        var plugin = Bukkit.getPluginManager().getPlugin("KaleidoscopeLib");
        var handler = HandlerList.getRegisteredListeners(plugin).stream().map(r -> r.getListener())
                .filter(l -> l.getClass().getSimpleName().equals("VoidEnchantmentEffects")).findFirst().orElseThrow();
        var rules=field(handler,"combat").get(handler);
        var active=field(rules,"active");
        var prev=active.get(rules);
        // Deterministic proc chances only for this synchronous fixture. Restore the active configuration in all cases.
        var forced=prev.getClass().getConstructors()[0].newInstance(
                Set.of(EntityType.ENDERMAN),1.0,1.0,1.0,1.0,1.0,.4,.15,0.,0.,4.,1.,true,1.,.6);
        var bow=new ItemStack(Material.BOW);
        for(String key:List.of("void_echo","void_assault","void_shot")) {
            var enchant=Registry.ENCHANTMENT.get(new NamespacedKey("kaleidoscope_end",key));
            check(enchant!=null,"enchantment "+key);
            bow.addUnsafeEnchantment(enchant,1);
        }
        var witness=mob(10,12,Cow.class,false);
        var shot=mob(11,12,Cow.class,false);
        var swapped=mob(14,12,Cow.class,false);
        var arrow=world.spawn(new Location(world,12.5,250,12.5),Arrow.class,a->{
            a.setShooter(attacker);
            a.setGravity(false);
            a.setPersistent(false);
        });
        spawned.add(arrow);
        var source=DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow).withCausingEntity(attacker).build();
        var equipment=Objects.requireNonNull(attacker.getEquipment());
        try {
            active.set(rules,forced);
            erosion(attacker);
            active.set(rules,prev.getClass().getConstructors()[0].newInstance(
                    Set.of(EntityType.ENDERMAN),1.,1.,1.,1.,1.,.4,.15,0.,0.,4.,0.,false,0.,1.));
            var disabled=mob(9,4,Cow.class,false);
            var effects=Bukkit.getServicesManager().load(net.kaleidoscope.lib.api.effect.CustomEffectService.class);
            check(effects.apply(disabled,"kaleidoscope_end:void_erosion",200,0),"zero chance apply");
            disabled.damage(130,DamageSource.builder(DamageType.GENERIC).build());
            check(disabled.isDead(),"zero survival chance blocked death");
            active.set(rules,forced);
            equipment.setItemInMainHand(bow);
            check(witness.isValid() && shot.isValid() && swapped.isValid(), "echo targets not active");
            shot.damage(10,source);
            check(hits.get(shot.getUniqueId()).stream().anyMatch(n->Math.abs(n-20)<.001),
                    "shot damage "+hits.get(shot.getUniqueId()));
            check(Math.abs(witness.getHealth()-112)<.001,"echo should deal 10 x 2 x .4 = 8, got "+hits.get(witness.getUniqueId()));
            equipment.setItemInMainHand(ItemStack.empty());
            swapped.setNoDamageTicks(0);
            swapped.setHealth(120);
            swapped.damage(10,source);
            check(swapped.getHealth()==110,"switched hand kept void shot "+swapped.getHealth());
        } finally {
            active.set(rules,prev);
        }
    }
}
