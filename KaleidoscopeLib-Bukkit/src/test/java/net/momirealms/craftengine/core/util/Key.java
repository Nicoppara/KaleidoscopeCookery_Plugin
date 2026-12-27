package net.momirealms.craftengine.core.util;
public record Key(String asString) { public static Key of(String text) { return new Key(text); } }
