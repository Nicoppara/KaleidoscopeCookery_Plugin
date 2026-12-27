package com.dirges.kaleidoscope.tavern.block.entity;

import com.dirges.kaleidoscope.tavern.cellar.BarrelStateLayout;
import com.dirges.kaleidoscope.tavern.interior.SofaPalette;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CompactStateTest {
    @Test void allTwentySevenBarrelCellsKeepTheirOriginAndOnlyOneRoot(){
        var parts=new HashSet<String>();int roots=0;
        for(int layer=0;layer<3;layer++)for(int index=0;index<9;index++){
            String part=BarrelStateLayout.part(layer,index);assertTrue(parts.add(part));
            assertEquals(layer,BarrelStateLayout.layer(part));assertEquals(index,BarrelStateLayout.index(part));
            if(BarrelStateLayout.root(part))roots++;
            assertTrue(BarrelStateLayout.formed(part));
        }
        assertEquals(1,roots);assertEquals(27,parts.size());
        assertTrue(BarrelStateLayout.root("root_closed"));assertFalse(BarrelStateLayout.formed("legacy"));
    }
    @Test void everyColorRetainsItsItemAndMatchingModelPath(){
        for(String color:List.of("black","blue","brown","cyan","gray","green","light_blue","light_gray","lime","magenta","orange","pink","purple","red","white","yellow")){
            String item="kaleidoscope_tavern:"+color+"_sofa";
            assertTrue(SofaPalette.contains(item));assertEquals("show:kaleidoscope_tavern/sofa/"+color,SofaPalette.modelPrefix(item));
            assertTrue(SofaPalette.containsStool("kaleidoscope_tavern:"+color+"_bar_stool"));assertEquals("show:kaleidoscope_tavern/bar_stool/"+color+"/body",SofaPalette.stoolModel("kaleidoscope_tavern:"+color+"_bar_stool"));
        }
        assertFalse(SofaPalette.contains("other:red_sofa"));assertFalse(SofaPalette.contains("kaleidoscope_tavern:red_stool"));
    }
}
