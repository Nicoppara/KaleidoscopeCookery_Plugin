package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.util.Items;
import java.time.LocalDate;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;

/** Login gifts are independent of the optional advancements plugin. */
final class MidAutumn implements Listener {
    private static final NamespacedKey CLAIM = new NamespacedKey("kaleidoscope_chinesefood", "mid_autumn_day");
    private static final String ADVANCEMENT = "kaleidoscope_chinesefood:mid_autumn_festival";
    private static final int[] START_MMDD = {
            925, 915, 1003, 922, 912, 1001, 919, 908, 927,
            916, 1004, 924, 913, 1002, 920, 910, 928,
            917, 1005, 925, 915, 1004, 922, 911, 930
    };
    private final ModulePlugin plugin;

    MidAutumn(ModulePlugin plugin) { this.plugin = plugin; }

    static boolean inFestival(LocalDate date) {
        int i = date.getYear() - 2026;
        if (i < 0 || i >= START_MMDD.length) return false;
        int code = START_MMDD[i];
        LocalDate start = LocalDate.of(date.getYear(), code / 100, code % 100);
        return !date.isBefore(start) && date.isBefore(start.plusDays(3));
    }

    static boolean eligible(LocalDate date, long previousDay) {
        return date.toEpochDay() != previousDay && inFestival(date);
    }

    void advancement(Player player) {
        if (!inFestival(LocalDate.now())) return;
        var api = plugin.context().advancements();
        if (api.available() && !api.completed(player, ADVANCEMENT))
            api.awardCriterion(player, ADVANCEMENT, "mid_autumn_login");
    }

    @EventHandler
    public void join(PlayerJoinEvent event) {
        if (!inFestival(LocalDate.now())) return;
        var player = event.getPlayer();
        ModuleTasks.entity(player).runDelayed(plugin, task -> {
            if (!plugin.isEnabled() || !player.isOnline()) return;
            var today = LocalDate.now();
            var data = player.getPersistentDataContainer();
            if (!eligible(today, data.getOrDefault(CLAIM, PersistentDataType.LONG, Long.MIN_VALUE))) return;
            var gift = Items.create("kaleidoscope_chinesefood:mooncake", 1);
            if (gift == null || gift.isEmpty()) return;
            data.set(CLAIM, PersistentDataType.LONG, today.toEpochDay());
            Items.give(player, gift);
            player.sendMessage(Component.text("中秋快乐！送你一块月饼。", NamedTextColor.GOLD));
            advancement(player);
        }, null, 60);
    }
}
