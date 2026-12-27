package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.stations.display.ItemDisplaySet;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.block.BlockFace;
import org.joml.Vector3f;
import java.util.ArrayList;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;

final class ShelfCount {
    private ShelfCount() {}

    static void render(ItemDisplaySet slots, BlockPos pos, BlockFace face, int count) {
        int id=slots.id(17);
        float yaw=(float)Math.toDegrees(Math.atan2(-face.getModX(),face.getModZ()));
        var spawn=ClientboundAddEntityPacketProxy.INSTANCE.newInstance(id,slots.uuid(17),
                pos.x()+.5+face.getModX()*.507,pos.y()+.44,pos.z()+.5+face.getModZ()*.507,
                0,yaw,EntityTypesProxy.TEXT_DISPLAY,0,Vec3Proxy.ZERO,yaw);
        var data=new ArrayList<Object>();
        DisplayData.TextDisplayData.Text.addEntityData(ComponentUtils.adventureToMinecraft(Component.text(count+" / 256")),data);
        DisplayData.TextDisplayData.Scale.addEntityData(new Vector3f(.45f),data);
        DisplayData.TextDisplayData.BackgroundColor.addEntityData(0x80000000,data);
        slots.setPackets(17,spawn,ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(id,data));
    }
}
