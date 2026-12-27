package com.dirges.kaleidoscope.tavern.signage;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BoardTextLayoutTest {
    @Test void textStaysJustAboveTheSlopedPanel() {
        double angle = Math.PI / 8;
        for (int lines=1; lines<=8; lines++) {
            var layout = BoardTextLayout.of("x\n".repeat(lines-1)+"x", true, false);
            for(double h : new double[]{0, layout.top()-layout.bottom()}) {
                double y = layout.bottom()+h*Math.cos(BoardTextLayout.SLOPE);
                double z = layout.boardDepth()+h*Math.sin(BoardTextLayout.SLOPE);
                double distance = (y-13.7724/16)*Math.sin(angle)+(z-(8-6.71986)/16)*Math.cos(angle);
                assertEquals(.875/16+.003, distance, 1e-7);
            }
        }
    }

    @Test void usesBoldAdvancesInsteadOfACharacterCount() {
        assertEquals("春风送暖入\n万家",BoardTextLayout.of("春风送暖入万家",true,false).text());
        assertEquals("AAAAAAA\nA",BoardTextLayout.of("AAAAAAAA",true,false).text());
        assertEquals("i".repeat(18)+"\ni",BoardTextLayout.of("i".repeat(19),true,false).text());
        assertEquals("春春春春春\nA",BoardTextLayout.of("春春春春春 A",true,false).text());
    }

    @Test void softAndExplicitBreaksUseSameAnchorAndPreserveWholeGlyphs() {
        var wrapped=BoardTextLayout.of("开业大吉𠀀福",true,false);
        assertEquals(BoardTextLayout.of("开业大吉𠀀\n福",true,false),wrapped);
        assertEquals("hello\nworld",BoardTextLayout.of("hello world",true,false).text());
        assertEquals("甲\n\n乙",BoardTextLayout.of("甲\r\n\n乙",true,false).text());
    }

    @Test void clippedViewLeavesStoredMessageEditable() {
        String original="福".repeat(55);
        var data=SignTextState.EMPTY.edit(original,SignTextState.Alignment.CENTER,320);
        var layout=BoardTextLayout.of(data.text(),true,false);
        assertEquals(8,layout.lines());
        assertEquals(("福".repeat(5)+"\n").repeat(7)+"福".repeat(5),layout.text());
        assertEquals(original,data.text());
        assertEquals(11,BoardTextLayout.of("甲".repeat(300),false,true).lines());
    }
}
