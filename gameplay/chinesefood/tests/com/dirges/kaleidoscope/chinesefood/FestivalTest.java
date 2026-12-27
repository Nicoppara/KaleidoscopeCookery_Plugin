package com.dirges.kaleidoscope.chinesefood;

import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class FestivalTest {
    @Test void midAutumnClaimsFollowThreeCalendarDaysEvenAcrossMonths() {
        var first = java.time.LocalDate.of(2026, 9, 25);
        assertFalse(MidAutumn.inFestival(first.minusDays(1)));
        assertTrue(MidAutumn.eligible(first, Long.MIN_VALUE));
        assertFalse(MidAutumn.eligible(first, first.toEpochDay()));
        assertTrue(MidAutumn.eligible(first.plusDays(1), first.toEpochDay()));
        assertTrue(MidAutumn.inFestival(first.plusDays(2)));
        assertFalse(MidAutumn.inFestival(first.plusDays(3)));
        assertTrue(MidAutumn.inFestival(java.time.LocalDate.of(2050,10,2)));
        assertFalse(MidAutumn.inFestival(java.time.LocalDate.of(2051,10,2)));
    }

    @Test void scrollLimitsAndReturnQuantitiesFollowTheSpan() {
        for(int left=0;left<3;left++)for(int right=0;right<3-left;right++){
            var span=new Festival.Span(left,right);
            assertEquals(span,Festival.Span.parse(span.name(),false));
            assertEquals(4*span.size(),span.limit(false));
        }
        var initial=Festival.Span.parse("wall",true);
        assertEquals(7,initial.limit(true));
        assertEquals(1,initial.size()-1);
        for(String name:new String[]{"wall_0_2","wall_1_1"}){
            var longer=Festival.Span.parse(name,true);
            assertEquals(11,longer.limit(true));
            assertEquals(2,longer.size()-1);
        }
    }
    @Test void fourWallDirectionsUseTheSameCoordinateSystemAsFurniture(){
        for(var face:new BlockFace[]{BlockFace.NORTH,BlockFace.WEST,BlockFace.SOUTH,BlockFace.EAST}){
            var cell=new Festival.Mount(UUID.randomUUID(),-16,68,15,face);
            assertEquals(cell,cell.offset(-1,false).offset(1,false));
            assertEquals(69,cell.offset(1,true).y());
            assertEquals(1,Math.abs(cell.offset(1,false).x()+16)+Math.abs(cell.offset(1,false).z()-15));
        }
    }
    @Test void plainTextCannotInjectDisplayTags(){
        assertEquals("新年快乐",Festival.clean("新年\n快乐<red>",4));
        assertEquals("𠀀春",Festival.clean("𠀀春夏",2));
    }
}
