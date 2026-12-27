package net.kaleidoscope.lib.bukkit.inventory;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ItemReturnLedgerTest {
    @TempDir Path directory;
    @Test void stableTicketsReloadOnceAndKeepPlayerQueuesSeparate()throws Exception{
        var file=directory.resolve("returns.tsv");var ledger=new ItemReturnLedger(file);var first=UUID.randomUUID();var second=UUID.randomUUID();var ticket=UUID.randomUUID();byte[] bytes={1,2,3};
        ledger.remember(ticket,first,bytes);bytes[0]=9;ledger.remember(ticket,first,new byte[]{1,2,3});ledger.remember(UUID.randomUUID(),second,new byte[]{4});
        var loaded=new ItemReturnLedger(file);assertEquals(1,loaded.entries(first).size());assertEquals(1,loaded.entries(second).size());assertArrayEquals(new byte[]{1,2,3},loaded.first(first).item());
        var entry=loaded.first(first);entry.item()[0]=9;assertArrayEquals(new byte[]{1,2,3},entry.item());assertTrue(loaded.acknowledge(entry));assertFalse(loaded.acknowledge(entry));assertNull(new ItemReturnLedger(file).first(first));
        assertThrows(IllegalArgumentException.class,()->ledger.remember(ticket,second,new byte[]{1,2,3}));
    }
    @Test void failedAcknowledgementKeepsOriginalOrderAndAllTickets()throws Exception{
        var file=directory.resolve("returns.tsv");var ledger=new ItemReturnLedger(file);var player=UUID.randomUUID();ledger.remember(UUID.randomUUID(),player,new byte[]{1});ledger.remember(UUID.randomUUID(),player,new byte[]{2});var before=ledger.entries(player);
        Files.createDirectory(directory.resolve("returns.tsv.tmp"));
        assertThrows(IOException.class,()->ledger.acknowledge(before.getFirst()));assertEquals(before,ledger.entries(player));assertTrue(ledger.contains(before.getFirst()));
        Files.delete(directory.resolve("returns.tsv.tmp"));assertTrue(ledger.acknowledgeAll(before));assertTrue(new ItemReturnLedger(file).entries(player).isEmpty());
    }
    @Test void failedWriteRemainsRetryableWithTheSameTicket()throws Exception{
        var file=directory.resolve("returns.tsv");var ledger=new ItemReturnLedger(file);var ticket=UUID.randomUUID();var player=UUID.randomUUID();Files.createDirectory(directory.resolve("returns.tsv.tmp"));
        assertThrows(IOException.class,()->ledger.remember(ticket,player,new byte[]{3}));assertNotNull(ledger.first(player));
        Files.delete(directory.resolve("returns.tsv.tmp"));ledger.remember(ticket,player,new byte[]{3});assertEquals(1,new ItemReturnLedger(file).entries(player).size());
    }
    @Test void duplicateOrStaleBatchCannotRemoveOtherReturns()throws Exception{
        var file=directory.resolve("returns.tsv");
        var ledger=new ItemReturnLedger(file);
        var player=UUID.randomUUID();
        ledger.remember(UUID.randomUUID(),player,new byte[]{1});
        ledger.remember(UUID.randomUUID(),player,new byte[]{2});
        var entries=ledger.entries(player);
        assertFalse(ledger.acknowledgeAll(List.of(entries.getFirst(),entries.getFirst())));
        assertEquals(2,new ItemReturnLedger(file).entries(player).size());
        assertTrue(ledger.acknowledge(entries.getFirst()));
        assertFalse(ledger.acknowledgeAll(entries));
        assertSame(entries.getLast(),ledger.first(player));
        assertTrue(ledger.acknowledgeAll(List.of()));
        assertEquals(1,new ItemReturnLedger(file).entries(player).size());
    }
    @Test void invalidExistingFileIsPreserved()throws Exception{
        var file=directory.resolve("returns.tsv");var text="v1\nnot-a-ticket|bad|AAAA\n";Files.writeString(file,text);
        assertThrows(IOException.class,()->new ItemReturnLedger(file));assertEquals(text,Files.readString(file));
    }
}
