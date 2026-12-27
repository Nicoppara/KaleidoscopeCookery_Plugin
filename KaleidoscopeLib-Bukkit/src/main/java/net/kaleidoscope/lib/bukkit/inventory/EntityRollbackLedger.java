package net.kaleidoscope.lib.bukkit.inventory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Only failed output identities enter this log; normal crafting never writes it. */
final class EntityRollbackLedger {
    private final Path file;
    private final Set<UUID> ids=ConcurrentHashMap.newKeySet();
    private IOException failed;
    EntityRollbackLedger(Path file)throws IOException{
        this.file=file;
        if(Files.exists(file))try(var lines=Files.lines(file,StandardCharsets.US_ASCII)){
            for(var iterator=lines.iterator();iterator.hasNext();){
                String line=iterator.next();if(line.isEmpty())continue;
                try{UUID id=UUID.fromString(line);if(!id.toString().equals(line))throw new IllegalArgumentException();ids.add(id);}
                catch(IllegalArgumentException invalid){throw new IOException("Invalid rollback UUID in "+file+"; original log retained",invalid);}
            }
        }
    }
    boolean contains(UUID id){return ids.contains(id);}
    java.util.Set<UUID> entries(){return java.util.Set.copyOf(ids);}
    boolean isEmpty(){return ids.isEmpty();}
    synchronized void remember(UUID id)throws IOException{
        if(failed!=null){ids.add(id);throw new IOException("Rollback log has a failed append; refusing to append behind a possibly incomplete record",failed);}
        if(ids.contains(id))return;
        // Keep the in-memory veto even if the disk write fails; report that durability was lost.
        ids.add(id);
        try{Files.createDirectories(file.toAbsolutePath().getParent());try(var channel=FileChannel.open(file,StandardOpenOption.CREATE,StandardOpenOption.WRITE,StandardOpenOption.APPEND)){
            var bytes=ByteBuffer.wrap((id+"\n").getBytes(StandardCharsets.US_ASCII));while(bytes.hasRemaining())channel.write(bytes);channel.force(true);
        }}catch(IOException error){failed=error;throw error;}
    }
    // Retain tombstones: deleting a live entity does not prove that an older chunk save has been replaced.
}
