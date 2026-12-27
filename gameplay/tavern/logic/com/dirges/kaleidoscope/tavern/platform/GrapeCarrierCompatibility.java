package com.dirges.kaleidoscope.tavern.platform;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.yaml.snakeyaml.nodes.*;
import static com.dirges.kaleidoscope.tavern.platform.ItemLabels.*;

/** Pale hanging moss was introduced in 1.21.4; older servers use non-solid cave vines. */
public final class GrapeCarrierCompatibility {
    private GrapeCarrierCompatibility() { }
    public static void prepare(Path pack, boolean hasPaleMoss) throws IOException {
        Path root = pack.toRealPath(), logical = root.resolve("configuration/crop/crops.yml");
        if (!Files.isRegularFile(logical)) return;
        Path file = logical.toRealPath();
        if (!file.startsWith(root)) throw new IOException("Grape configuration points outside content pack");
        byte[] before = Files.readAllBytes(file);
        var yaml = yaml();var tree = load(yaml, new String(before, StandardCharsets.UTF_8));
        if (!adapt(tree, hasPaleMoss)) return;
        var out = new StringWriter();yaml.serialize(tree, out);
        String hash;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(before)).substring(0,16); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
        Path backup = file.resolveSibling(file.getFileName() + ".pre-grape-carrier-" + hash + ".bak");
        if (!Files.exists(backup)) Files.write(backup, before, StandardOpenOption.CREATE_NEW);
        else if (!Arrays.equals(Files.readAllBytes(backup), before)) throw new IOException("Conflicting grape carrier backup");
        Path temp = Files.createTempFile(file.getParent(), "grape-carrier-", ".tmp");
        try {
            Files.writeString(temp, out.toString(), StandardCharsets.UTF_8);
            if (!Arrays.equals(Files.readAllBytes(file), before)) throw new IOException("Grape configuration changed during compatibility conversion");
            try { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
    static boolean adapt(Node tree, boolean hasPaleMoss) throws IOException {
        if (!(child(tree,"blocks") instanceof MappingNode blocks)) return false;
        boolean changed = false;
        for (var entry : blocks.getValue()) {
            if (!(entry.getKeyNode() instanceof ScalarNode id) || !id.getValue().startsWith("kaleidoscope_tavern:")) continue;
            Node block = entry.getValueNode(), kind = child(child(block,"behavior"),"type");
            if (!(kind instanceof ScalarNode type) || !Set.of("kaleidoscope_tavern:grape_crop", "kaleidoscope_tavern:wild_grapevine").contains(type.getValue())) continue;
            if (!(child(child(block,"states"),"appearances") instanceof MappingNode appearances)) continue;
            for (var appearance : appearances.getValue()) {
                if (!(appearance.getValueNode() instanceof MappingNode value)
                        || !(child(value,"state") instanceof ScalarNode current)) continue;
                String next = convert(current.getValue(), hasPaleMoss);
                if (next.equals(current.getValue())) continue;
                put(value,"state",new ScalarNode(Tag.STR,next,null,null,current.getScalarStyle()));changed = true;
            }
        }
        return changed;
    }
    private static String convert(String value, boolean hasPaleMoss) {
        return switch(value) {
            case "minecraft:pale_hanging_moss[tip=true]" -> hasPaleMoss ? value : "minecraft:cave_vines[age=0,berries=false]";
            case "minecraft:pale_hanging_moss[tip=false]" -> hasPaleMoss ? value : "minecraft:cave_vines_plant[berries=false]";
            case "minecraft:cave_vines[age=0,berries=false]" -> hasPaleMoss ? "minecraft:pale_hanging_moss[tip=true]" : value;
            case "minecraft:cave_vines_plant[berries=false]" -> hasPaleMoss ? "minecraft:pale_hanging_moss[tip=false]" : value;
            default -> value;
        };
    }
}
