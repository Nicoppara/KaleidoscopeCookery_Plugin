package com.dirges.kaleidoscope.runtime.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

public final class TextPresentation {
    private TextPresentation() { }
    public static Component noShadow(Component value){
        var json=com.google.gson.JsonParser.parseString(GsonComponentSerializer.gson().serialize(value)).getAsJsonObject();json.addProperty("shadow_color",0);
        return GsonComponentSerializer.gson().deserialize(json.toString());
    }
}
