package com.dirges.kaleidoscope.runtime.util;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CeYamlTest {
    @Test void quotesOnlyKeysWithoutChangingBooleansOrSupplementaryText()throws Exception {
        var config=CeYaml.load("# 𠀀 supplementary text\nname: '𠀀'\nevents:\n- on: left_click\n  enabled: true\n  12: numeric key\n");
        var event=config.getMapList("events").getFirst();
        assertEquals("left_click",event.get("on"));assertEquals(true,event.get("enabled"));assertEquals("numeric key",event.get("12"));
        assertEquals("𠀀",config.getString("name"));
    }
    @Test void keepsMergeAliasesAndRejectsRecursiveStructures()throws Exception {
        var config=CeYaml.load("base: &base\n  on: click\ncopy:\n  <<: *base\n  enabled: false\n");
        assertEquals("click",config.getString("copy.on"));assertFalse(config.getBoolean("copy.enabled"));
        assertThrows(java.io.IOException.class,()->CeYaml.load("a: &a\n  again: *a\n"));
    }
}
