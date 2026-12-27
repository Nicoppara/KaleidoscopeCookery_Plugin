package net.kaleidoscope.lib.api.client;

import java.util.Objects;

/** Outgoing plugin payload. Paper and Spigot encode their own native packet representation. */
public record ClientPayload(String channel,byte[] bytes) {
    private static final java.util.regex.Pattern CHANNEL =
            java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
    public ClientPayload {
        Objects.requireNonNull(channel);bytes=bytes.clone();
        if(!CHANNEL.matcher(channel).matches())throw new IllegalArgumentException("Invalid payload channel");
    }
    @Override public byte[] bytes(){return bytes.clone();}
}
