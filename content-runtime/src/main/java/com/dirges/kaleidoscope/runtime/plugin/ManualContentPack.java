package com.dirges.kaleidoscope.runtime.plugin;

import java.nio.file.*;

/** Pack files are supplied by the administrator; loading never installs a bundled pack. */
public final class ManualContentPack {
    private ManualContentPack(){ }
    public static void require(Path root){
        if(!Files.isRegularFile(root.resolve("pack.yml"))||!Files.isDirectory(root.resolve("configuration")))
            throw new IllegalStateException("Copy the CraftEngine content pack to "+root.toAbsolutePath()+" before loading this module (pack.yml and configuration/ are required).");
    }
}
