package net.kaleidoscope.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MotionTest {
    @Test void pressImpactsAtSixAndReturnsAtNine(){
        assertEquals(0,Motion.press(0).slam());
        assertEquals(.125f,Motion.press(3).slam());
        var impact=Motion.press(6);
        assertEquals(1,impact.slam());
        assertEquals(0,impact.recovery());
        assertEquals(36,impact.angle(true));
        assertEquals(90,impact.angle(false));
        assertEquals(-.72f,impact.arm(0),.0001);
        assertEquals(.5f,Motion.press(7.5f).recovery());
        var end=Motion.press(9);
        assertEquals(1,end.scale());
        assertEquals(.48f,end.x(true,1));
        assertEquals(-.48f,end.x(true,-1));
        assertEquals(.1f,end.arm(.1f),.0001);
    }
    @Test void biteFades(){
        assertEquals(0,Motion.bite(0,25));
        assertTrue(Motion.bite(8,25)>0);
        assertEquals(0,Motion.bite(25,25));
    }
}
