package net.kaleidoscope.lib.bukkit.inventory;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Full item bytes awaiting confirmed delivery, without replaying their source action. */
public final class ItemReturnLedger {
    public record Entry(UUID ticket,UUID player,byte[] item){
        public Entry{item=item.clone();if(item.length==0||item.length>2_097_152)throw new IllegalArgumentException("Invalid saved item size");}
        @Override public byte[] item(){return item.clone();}
    }
    private final Path file;
    private final Map<UUID,Entry> entries=new LinkedHashMap<>();
    private final Map<UUID,LinkedHashSet<Entry>> owners=new HashMap<>();
    public ItemReturnLedger(Path file)throws IOException{
        this.file=file;
        if(!Files.exists(file))return;
        if(Files.size(file)>67_108_864)throw new IOException("Item returns file is too large; retained unchanged");
        var lines=Files.readAllLines(file,java.nio.charset.StandardCharsets.US_ASCII);
        try{
            if(lines.isEmpty()||!lines.getFirst().equals("v1"))throw new IllegalArgumentException("Unknown item return version");
            for(String line:lines.subList(1,lines.size())){
                String[] fields=line.split("\\|",-1);if(fields.length!=3||fields[2].length()>2_796_204)throw new IllegalArgumentException("Invalid item return record");
                var entry=new Entry(UUID.fromString(fields[0]),UUID.fromString(fields[1]),Base64.getDecoder().decode(fields[2]));
                if(!entry.ticket().toString().equals(fields[0])||!entry.player().toString().equals(fields[1])||entries.putIfAbsent(entry.ticket(),entry)!=null)throw new IllegalArgumentException("Duplicate or noncanonical item return");
                owners.computeIfAbsent(entry.player(), ignored -> new LinkedHashSet<>()).add(entry);
            }
        }catch(IllegalArgumentException invalid){throw new IOException("Invalid item return file; original retained",invalid);}
    }
    public synchronized Entry first(UUID player){
        var queue=owners.get(player);
        return queue==null?null:queue.getFirst();
    }
    public synchronized List<Entry> entries(UUID player){
        var queue=owners.get(player);
        return queue==null?List.of():List.copyOf(queue);
    }
    public synchronized boolean contains(Entry entry){return entries.get(entry.ticket())==entry;}
    public synchronized void remember(UUID ticket,UUID player,byte[] item)throws IOException{
        var entry=new Entry(ticket,player,item);var old=entries.putIfAbsent(ticket,entry);
        if(old!=null){if(!old.player().equals(player)||!Arrays.equals(old.item,item))throw new IllegalArgumentException("Return ticket changed contents");save();return;}
        owners.computeIfAbsent(player, ignored -> new LinkedHashSet<>()).add(entry);
        // Keep an in-memory return if the filesystem fails; the caller reports lost durability.
        save();
    }
    public synchronized boolean acknowledge(Entry entry)throws IOException{return acknowledgeAll(List.of(entry));}
    public synchronized boolean acknowledgeAll(List<Entry> delivered)throws IOException{
        if(delivered.isEmpty())return true;
        var tickets=new HashSet<UUID>();
        for(var entry:delivered){
            if(!contains(entry)||!tickets.add(entry.ticket()))return false;
        }
        // Only commit the in-memory removal after the replacement file is durable.
        saveExcluding(tickets);
        for(var ticket:tickets){
            var entry=entries.remove(ticket);
            var queue=owners.get(entry.player());
            queue.remove(entry);
            if(queue.isEmpty())owners.remove(entry.player());
        }
        return true;
    }
    private void save()throws IOException{saveExcluding(Set.of());}
    private void saveExcluding(Set<UUID> excluded)throws IOException{
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temporary=file.resolveSibling(file.getFileName()+".tmp");
        try(var out=Files.newBufferedWriter(temporary,java.nio.charset.StandardCharsets.US_ASCII)){
            out.write("v1\n");
            long bytes=3;
            for(var entry:entries.values()){
                if(excluded.contains(entry.ticket()))continue;
                bytes+=75L+4L*((entry.item.length+2)/3);
                if(bytes>67_108_864)throw new IOException("Item returns exceed reload limit; original retained");
                out.write(entry.ticket().toString());
                out.write('|');
                out.write(entry.player().toString());
                out.write('|');
                out.write(Base64.getEncoder().encodeToString(entry.item));
                out.write('\n');
            }
        }
        Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
}
