package net.kaleidoscope.lib.api;

import java.util.Objects;

/** Append-only native damage type. Existing keys, tags and numeric IDs must remain unchanged. */
public record DamageTypeDefinition(String key, String messageId, float exhaustion, Scaling scaling) {
    public enum Scaling { NEVER, ALWAYS, WHEN_CAUSED_BY_LIVING_NON_PLAYER }
    public DamageTypeDefinition(String key,String messageId,float exhaustion) { this(key,messageId,exhaustion,Scaling.NEVER); }
    public DamageTypeDefinition {
        Objects.requireNonNull(key); Objects.requireNonNull(messageId);
        Objects.requireNonNull(scaling);
        if (!key.matches("[a-z0-9_.-]+:[a-z0-9/._-]+") || key.startsWith("minecraft:"))
            throw new IllegalArgumentException("Invalid custom damage key: " + key);
        if (!messageId.matches("[a-zA-Z0-9_.-]+")) throw new IllegalArgumentException("Invalid damage message ID");
        if (!Float.isFinite(exhaustion) || exhaustion < 0) throw new IllegalArgumentException("Invalid exhaustion");
    }
}
