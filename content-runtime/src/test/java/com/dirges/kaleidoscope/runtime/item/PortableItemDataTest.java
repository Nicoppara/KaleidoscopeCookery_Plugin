package com.dirges.kaleidoscope.runtime.item;

import java.io.*;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import static org.junit.jupiter.api.Assertions.*;

class PortableItemDataTest {
    private static final String SOURCE="""
        items:
          example:drink:
            material: minecraft:paper
            data:
              components:
                minecraft:consumable: {consume_seconds: 1.6, animation: drink}
              use_remainder: {id: minecraft:glass_bottle}
          outside:item:
            data:
              components: {minecraft:max_stack_size: 16}
        """;
    @Test void onlyOwnedComponentsMoveAndRoundTripWithoutDataLoss()throws Exception{
        var yaml=new Yaml();var tree=yaml.compose(new StringReader(SOURCE));
        assertTrue(PortableItemData.adapt(tree,"example"));var text=new StringWriter();yaml.serialize(tree,text);
        assertTrue(text.toString().contains("kaleidoscope_lib:components"));assertTrue(text.toString().contains("kaleidoscope_lib:remainder"));
        assertFalse(PortableItemData.adapt(tree,"example"));assertTrue(PortableItemData.adapt(tree,"example",true));
        var restored=new StringWriter();yaml.serialize(tree,restored);assertEquals((Object)yaml.load(SOURCE),(Object)yaml.load(restored.toString()));
    }
    @Test void conflictingNativeAndPortableDefinitionsAreRejected(){
        var tree=new Yaml().compose(new StringReader(SOURCE.replace("components:\n", "kaleidoscope_lib:components: {minecraft:consumable: {animation: eat}}\n      components:\n")));
        assertThrows(IOException.class,()->PortableItemData.adapt(tree,"example"));
    }
}
