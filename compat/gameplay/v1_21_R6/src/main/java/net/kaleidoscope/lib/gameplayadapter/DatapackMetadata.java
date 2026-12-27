package net.kaleidoscope.lib.gameplayadapter;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Module data is version neutral; pack negotiation must describe the running server. */
final class DatapackMetadata {
    static byte[] forServer(byte[] bytes)throws IOException{
        var result=new ByteArrayOutputStream();var names=new HashSet<String>();
        try(var input=new ZipInputStream(new ByteArrayInputStream(bytes));var output=new ZipOutputStream(result)){
            ZipEntry entry;while((entry=input.getNextEntry())!=null){
                String name=entry.getName();if(!names.add(name))throw new IOException("Duplicate datapack entry: "+name);
                byte[] data=input.readNBytes(16*1024*1024+1);if(data.length>16*1024*1024)throw new IOException("Datapack entry too large");
                if(name.equals("pack.mcmeta")){
                    JsonObject root=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
                    JsonObject pack=root.getAsJsonObject("pack");if(pack==null)throw new IOException("Missing pack metadata");
                    pack.remove("supported_formats");pack.remove("min_format");pack.remove("max_format");
                    var format=net.minecraft.SharedConstants.getCurrentVersion().packVersion(net.minecraft.server.packs.PackType.SERVER_DATA);pack.addProperty("pack_format",format.major());var exact=new JsonArray();exact.add(format.major());exact.add(format.minor());pack.add("min_format",exact);pack.add("max_format",exact.deepCopy());
                    root.remove("overlays");data=root.toString().getBytes(StandardCharsets.UTF_8);
                }
                output.putNextEntry(new ZipEntry(name));output.write(data);output.closeEntry();
            }
        }
        return result.toByteArray();
    }
}
