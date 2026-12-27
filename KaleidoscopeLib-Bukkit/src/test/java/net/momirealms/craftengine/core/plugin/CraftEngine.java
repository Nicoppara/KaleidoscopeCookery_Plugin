package net.momirealms.craftengine.core.plugin;
public final class CraftEngine {
    public static boolean reloading, fullyLoaded = true;
    private static final CraftEngine INSTANCE = new CraftEngine();
    public static CraftEngine instance() { return INSTANCE; }
    public boolean isReloading() { return reloading; }
    public boolean isFullyLoaded() { return fullyLoaded; }
}
