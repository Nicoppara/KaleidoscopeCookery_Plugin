package com.dirges.kaleidoscope.runtime.item;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MaterialPreviewTest {
    @Test void passThroughPreservesCombiningAndEnchanting() {
        assertEquals(AnvilMaterialRepair.RightInput.PASS_THROUGH, AnvilMaterialRepair.classify("tool", "gem", "tool"));
        assertEquals(AnvilMaterialRepair.RightInput.PASS_THROUGH, AnvilMaterialRepair.classify("tool", "gem", "minecraft:enchanted_book"));
        assertEquals(AnvilMaterialRepair.RightInput.REJECT, AnvilMaterialRepair.classify("tool", "gem", "iron"));
        assertEquals(AnvilMaterialRepair.RightInput.MATERIAL, AnvilMaterialRepair.classify("tool", "gem", "gem"));
    }

    @Test void blankRenameOnlyClearsAnExistingName() {
        assertTrue(AnvilMaterialRepair.renameChanged("  ", true, "name"));
        assertFalse(AnvilMaterialRepair.renameChanged(null, false, "name"));
        assertFalse(AnvilMaterialRepair.renameChanged("name", true, "§aname"));
    }
}
