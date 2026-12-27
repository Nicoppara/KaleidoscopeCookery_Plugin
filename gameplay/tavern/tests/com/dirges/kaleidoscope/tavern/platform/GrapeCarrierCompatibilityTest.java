package com.dirges.kaleidoscope.tavern.platform;

import java.io.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GrapeCarrierCompatibilityTest {
    @Test void olderServersRetainPropertiesAndRestoreMossAfterUpgrade() throws Exception {
        var yaml = ItemLabels.yaml();
        String source = """
                blocks:
                  kaleidoscope_tavern:wild_grapevine:
                    behavior: {type: 'kaleidoscope_tavern:wild_grapevine'}
                    states:
                      properties: {age: {type: int, min: 0, max: 25}}
                      appearances:
                        head:
                          state: minecraft:pale_hanging_moss[tip=true]
                          entity_renderer: {item: 'show:kaleidoscope_tavern/plant/wild_grapevine'}
                        body:
                          state: minecraft:pale_hanging_moss[tip=false]
                          entity_renderer: {item: 'show:kaleidoscope_tavern/plant/wild_grapevine_plant'}
                      variants:
                        '': {appearance: head}
                  external:vine:
                    states:
                      appearances:
                        untouched: {state: 'minecraft:pale_hanging_moss[tip=true]'}
                """;
        var tree = yaml.compose(new StringReader(source));
        assertTrue(GrapeCarrierCompatibility.adapt(tree, false));
        assertFalse(GrapeCarrierCompatibility.adapt(tree, false));
        var old = new StringWriter();yaml.serialize(tree, old);
        assertTrue(old.toString().contains("minecraft:cave_vines[age=0,berries=false]"));
        assertTrue(old.toString().contains("minecraft:cave_vines_plant[berries=false]"));
        assertTrue(GrapeCarrierCompatibility.adapt(tree, true));
        assertFalse(GrapeCarrierCompatibility.adapt(tree, true));
        var restored = new StringWriter();yaml.serialize(tree, restored);
        assertEquals(yaml.load(source), (Object)yaml.load(restored.toString()));
    }
}
