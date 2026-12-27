package net.kaleidoscope.lib.nms.v26_3;

import java.lang.reflect.Field;

final class NativeFields {
    private NativeFields() { }
    static Field field(Class<?> type, String name) {
        try { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("Unsupported 26.3 native layout: " + type.getName() + "." + name, e); }
    }
    static Object read(Field field, Object instance) {
        try { return field.get(instance); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static void write(Field field, Object instance, Object value) {
        try { field.set(instance, value); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
