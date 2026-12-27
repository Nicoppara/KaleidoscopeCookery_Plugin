package com.dirges.kaleidoscope.runtime.item;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import static org.junit.jupiter.api.Assertions.*;

class PortablePackComponentsTest {
    @Test void bothStockPacksRoundTripThroughTheOldestComponentProcessor()throws Exception{
        Path root=Path.of(System.getProperty("kaleidoscope.projectRoot"));int edited=0;
        for(String module:List.of("grilling","tavern"))try(var paths=Files.walk(root.resolve("catalog/"+module+"/features"))){
            for(Path file:paths.filter(Files::isRegularFile).filter(p->p.toString().endsWith(".yml")).toList()){
                String source=Files.readString(file,StandardCharsets.UTF_8);var yaml=new Yaml();var original=yaml.load(source);var tree=yaml.compose(new StringReader(source));
                if(PortableItemData.adapt(tree,"kaleidoscope_"+module)){
                    edited++;assertFalse(PortableItemData.adapt(tree,"kaleidoscope_"+module));
                    assertTrue(PortableItemData.adapt(tree,"kaleidoscope_"+module,true));
                    var output=new StringWriter();yaml.serialize(tree,output);assertEquals(original,(Object)yaml.load(output.toString()),file.toString());
                }
            }
        }
        assertTrue(edited>=2,"Expected both stock packs to contain component-bearing files");
    }
}
