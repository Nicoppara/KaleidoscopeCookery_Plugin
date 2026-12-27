package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.tavern.drinking.TavernEffects;
import com.google.gson.*;
import org.bukkit.*;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.SplashPotion;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.projectiles.ProjectileSource;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.util.Vector;
import java.util.function.BooleanSupplier;

/** Native splash geometry and vanilla effects, with sampled addon effects persisted on the projectile. */
public final class DrinkSplash {
    private static final NamespacedKey EFFECTS = new NamespacedKey("kaleidoscope_tavern", "splash_effects");
    private DrinkSplash() { }
    public static boolean allowed(KaleidoscopeTavernPlugin plugin, ProjectileSource actor, Location at, ItemStack wine, int quality) {
        return TavernProtection.allowedEffects(actor, at, plugin.effectProfiles().effects(Items.id(wine), quality));
    }
    public static void spawn(KaleidoscopeTavernPlugin plugin, Location location, ItemStack wine, int quality, ProjectileSource shooter) {
        if (!allowed(plugin, shooter, location, wine, quality)) return;
        create(plugin,location,wine,quality,shooter,null);
    }
    public static boolean launch(KaleidoscopeTavernPlugin plugin,Location location,ItemStack wine,int quality,Vector velocity,BooleanSupplier unchanged) {
        if(!Bukkit.isOwnedByCurrentRegion(location)||!allowed(plugin, null, location, wine, quality)||!unchanged.getAsBoolean())return false;
        SplashPotion projectile=create(plugin,location,wine,quality,null,velocity);
        if(!projectile.isValid()||!unchanged.getAsBoolean()) {
            if(Bukkit.isOwnedByCurrentRegion(projectile))projectile.remove();else net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(projectile).run(plugin,task->projectile.remove(),null);
            return false;
        }
        return true;
    }
    private static SplashPotion create(KaleidoscopeTavernPlugin plugin,Location location,ItemStack wine,int quality,ProjectileSource shooter,Vector velocity) {
        ItemStack potionItem = new ItemStack(Material.SPLASH_POTION);
        PotionMeta meta = (PotionMeta) potionItem.getItemMeta();
        List<Effect> custom = new ArrayList<>();
        long red = 0, green = 0, blue = 0, weights = 0;
        for (Effect effect : plugin.effectProfiles().effects(Items.id(wine), quality)) {
            if (ThreadLocalRandom.current().nextDouble() >= effect.probability()) continue;
            PotionEffectType nativeType = PotionEffectType.getByKey(NamespacedKey.fromString(effect.id()));
            int color = nativeType == null ? TavernEffects.color(effect.id()) : nativeType.getColor().asRGB();
            int weight = effect.amplifier() + 1;
            red += ((color >> 16) & 255) * weight; green += ((color >> 8) & 255) * weight; blue += (color & 255) * weight; weights += weight;
            if (nativeType != null) meta.addCustomEffect(new PotionEffect(nativeType, effect.ticks(), effect.amplifier()), true);
            else custom.add(new Effect(effect.id(), effect.ticks(), effect.amplifier(), 1));
        }
        if (weights > 0) meta.setColor(Color.fromRGB((int) (red / weights), (int) (green / weights), (int) (blue / weights)));
        potionItem.setItemMeta(meta);
        var wineItem=net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(wine);
        wineItem.itemModel().ifPresent(model->{var target=net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(potionItem);target.itemModel(model);potionItem.setItemMeta(((ItemStack)target.platformItem()).getItemMeta());});
        JsonArray data = new JsonArray();
        for (Effect effect : custom) {
            JsonObject entry = new JsonObject(); entry.addProperty("id", effect.id()); entry.addProperty("ticks", effect.ticks()); entry.addProperty("amplifier", effect.amplifier()); data.add(entry);
        }
        // Paper 26.3 fires PotionSplashEvent for an empty effect list too; no dummy effect is needed.
        return location.getWorld().spawn(location, SplashPotion.class, potion -> {
            potion.setItem(potionItem);
            if (shooter != null) potion.setShooter(shooter);
            if(velocity!=null)potion.setVelocity(velocity);
            potion.getPersistentDataContainer().set(EFFECTS, PersistentDataType.STRING, data.toString());
        });
    }
    public static List<Effect> effects(ThrownPotion potion) {
        String raw = potion.getPersistentDataContainer().get(EFFECTS, PersistentDataType.STRING);
        if (raw == null) return List.of();
        if (raw.length() > 65536) throw new IllegalArgumentException("Drink splash data is too large");
        JsonArray data = JsonParser.parseString(raw).getAsJsonArray();
        if (data.size() > 128) throw new IllegalArgumentException("Too many drink splash effects");
        List<Effect> effects = new ArrayList<>();
        for (JsonElement value : data) {
            JsonObject entry = value.getAsJsonObject();
            String id = entry.get("id").getAsString(); int ticks = entry.get("ticks").getAsInt(), amplifier = entry.get("amplifier").getAsInt();
            if (NamespacedKey.fromString(id) == null || ticks < 1 || ticks > 12096000 || amplifier < 0 || amplifier > 255) throw new IllegalArgumentException("Invalid drink splash effect");
            effects.add(new Effect(id, ticks, amplifier, 1));
        }
        return List.copyOf(effects);
    }
}
