package net.kaleidoscope.lib.api.client;

import java.io.*;
import java.util.*;

public record PreviewPacket(long token, String title, List<Row> rows) {
    public static final String CHANNEL="kaleidoscope:preview";
    public static final int LIMIT=12288;
    public record Row(String material,String model,String label,int count,int progress) {}

    public byte[] encode() throws IOException {
        var bytes=new ByteArrayOutputStream();
        var out=new DataOutputStream(bytes);
        out.writeLong(token);
        out.writeUTF(title);
        if(rows.size()>12) throw new IOException("Too many preview slots");
        out.writeByte(rows.size());
        for(var row:rows) {
            out.writeUTF(row.material);
            out.writeUTF(row.model);
            out.writeUTF(row.label);
            out.writeInt(row.count);
            out.writeByte(row.progress);
        }
        if(bytes.size()>LIMIT) throw new IOException("Preview too large");
        return bytes.toByteArray();
    }

    public static PreviewPacket decode(byte[] bytes) throws IOException {
        if(bytes.length>LIMIT) throw new IOException("Preview too large");
        var in=new DataInputStream(new ByteArrayInputStream(bytes));
        long token=in.readLong();
        String title=in.readUTF();
        int size=in.readUnsignedByte();
        if(size>12) throw new IOException("Too many preview slots");
        List<Row> rows=new ArrayList<>(size);
        for(int i=0;i<size;i++) {
            var row=new Row(in.readUTF(),in.readUTF(),in.readUTF(),in.readInt(),in.readByte());
            if(row.count<1 || row.progress < -1 || row.progress>100) throw new IOException("Invalid preview slot");
            rows.add(row);
        }
        if(in.available()!=0) throw new IOException("Trailing preview data");
        return new PreviewPacket(token,title,List.copyOf(rows));
    }
}
