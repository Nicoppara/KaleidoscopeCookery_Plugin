package com.dirges.kaleidoscope.end.supplies;

import com.dirges.kaleidoscope.runtime.item.AnvilMaterialRepair;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;

/** Anvil material repair for kaleidoscope_end:dragon_tooth_sickle using kaleidoscope_end:dragon_tooth. */
public final class DragonToothSickleAnvilListener implements Listener {
    public static final String SICKLE_ID = "kaleidoscope_end:dragon_tooth_sickle";
    public static final String INGREDIENT_ID = "kaleidoscope_end:dragon_tooth";

    @EventHandler(priority = EventPriority.HIGHEST)
    public void prepare(PrepareAnvilEvent event) {
        AnvilMaterialRepair.prepare(event, SICKLE_ID, INGREDIENT_ID);
    }
}
