package net.kaleidoscope.client;

import net.kaleidoscope.lib.api.client.PreviewPacket;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PreviewPacketTest {
    private static PreviewPacket.Row slot(int count,int progress) {
        return new PreviewPacket.Row("minecraft:paper","cook:tea","茶叶",count,progress);
    }
    @Test void preservesShelfCountsAndIndependentSteamProgress() throws IOException {
        var packet=new PreviewPacket(87,"蒸笼",List.of(slot(256,-1),slot(1,0),slot(1,50),slot(1,100)));
        assertEquals(packet,PreviewPacket.decode(packet.encode()));
        var empty=new PreviewPacket(88,"厨架",List.of());
        assertEquals(empty,PreviewPacket.decode(empty.encode()));
    }
    @Test void rejectsMalformedFrames() throws IOException {
        var packet=new PreviewPacket(42,"厨架",List.of(slot(1,99))).encode();
        assertThrows(IOException.class,()->PreviewPacket.decode(Arrays.copyOf(packet,packet.length-1)));
        assertThrows(IOException.class,()->PreviewPacket.decode(Arrays.copyOf(packet,packet.length+1)));
        assertThrows(IOException.class,()->PreviewPacket.decode(new byte[PreviewPacket.LIMIT+1]));
        assertThrows(IOException.class,()->PreviewPacket.decode(new PreviewPacket(1,"",List.of(slot(1,101))).encode()));
        assertThrows(IOException.class,()->new PreviewPacket(1,"",Collections.nCopies(13,slot(1,1))).encode());
    }
}
