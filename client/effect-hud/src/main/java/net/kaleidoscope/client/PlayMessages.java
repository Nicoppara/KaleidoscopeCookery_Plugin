package net.kaleidoscope.client;

import java.io.IOException;
import java.util.Arrays;
import net.kaleidoscope.lib.api.client.*;
import static net.kaleidoscope.lib.api.client.ClientProtocol.*;

final class PlayMessages {
    static void receive(byte[] frame) {
        String name = type(frame);
        if (name == null || OIL.equals(name)) return;
        byte[] data = Arrays.copyOfRange(frame, 1, frame.length);
        try {
            if (BINDER.equals(name)) {
                if (data.length <= 8192) BinderScreen.receive(data);
            } else if (PreviewPacket.CHANNEL.equals(name)) {
                if (data.length <= PreviewPacket.LIMIT) KitchenPreviewHud.receive(data);
            } else if (FriendsDrinkPacket.CHANNEL.equals(name)) {
                FriendsDrinkClient.receive(FriendsDrinkPacket.decode(data));
            } else if (name.startsWith(VISUAL)) {
                if (data.length <= 28) Visuals.message(name.substring(VISUAL.length()), data);
            } else {
                EffectHudClient.receive(EffectHudPacket.decode(data, MOTION.equals(name) ? EffectHudPacket.CAMERA_CHANNEL : name));
            }
        } catch (IOException | IllegalArgumentException ignored) { /* Optional message with invalid contents. */ }
    }
}
