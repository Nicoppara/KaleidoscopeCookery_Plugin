package com.dirges.kaleidoscope.runtime.util;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BoardEditorsTest {
    @Test void fixedCenterDoesNotOfferAlignmentControls() {
        assertEquals(List.of("save","cancel"),BoardEditors.commands(BoardEditors.FIXED_CENTER));
        assertEquals(List.of("left","center","right","save","cancel"),BoardEditors.commands("CENTER"));
    }
}
