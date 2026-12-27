package net.kaleidoscope.lib.core;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;

/** Shared API/runtime first, then this module and its declared dependencies only. */
final class ModuleClassLoader extends URLClassLoader {
    private final List<ClassLoader> dependencies;
    ModuleClassLoader(URL jar, ClassLoader parent, List<ClassLoader> dependencies) {
        super(new URL[]{jar}, parent);
        this.dependencies = List.copyOf(dependencies);
    }
    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        try { return super.findClass(name); }
        catch (ClassNotFoundException missing) {
            for (ClassLoader dependency : dependencies) {
                try { return dependency.loadClass(name); }
                catch (ClassNotFoundException ignored) { }
            }
            throw missing;
        }
    }
    @Override public URL getResource(String name) {
        URL own = findResource(name);
        if (own != null) return own;
        URL shared = super.getResource(name);
        if (shared != null || !name.endsWith(".class")) return shared;
        for (ClassLoader dependency : dependencies) {
            URL resource = dependency.getResource(name);
            if (resource != null) return resource;
        }
        return null;
    }
}
