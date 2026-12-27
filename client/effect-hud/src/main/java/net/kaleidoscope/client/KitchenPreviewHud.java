package net.kaleidoscope.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.kaleidoscope.lib.api.client.PreviewPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;

final class KitchenPreviewHud {
    private record Payload(byte[] bytes) implements CustomPacketPayload {
        static final Type<Payload> ID=new Type<>(Identifier.parse(PreviewPacket.CHANNEL));
        public Type<Payload> type(){return ID;}
    }
    record Slot(ItemStack icon, String name, String decoration, String amount) {
        static Slot from(PreviewPacket.Row row) {
            var key=Identifier.tryParse(row.material());
            var item=key==null?null:BuiltInRegistries.ITEM.getValue(key);
            var icon=item==null?ItemStack.EMPTY:new ItemStack(item);
            if (!icon.isEmpty() && !row.model().isEmpty()) {
                var model = Identifier.tryParse(row.model());
                if (model != null) icon.set(DataComponents.ITEM_MODEL, model);
            }
            String label=row.label();
            if(label.isEmpty()) label=icon.getHoverName().getString();
            else if(label.startsWith("@")) label=Component.translatable(label.substring(1)).getString();
            String count = row.count() > 1 ? Integer.toString(row.count()) : null;
            return new Slot(icon, label, count, count == null ? "" : "×" + count);
        }
    }
    record Line(String name, int right) {}
    record Layout(int width, String title, Line[] lines) {}

    /** Only the current target is retained. Progress is read from the newest valid packet. */
    static final class Preview {
        private byte[] bytes;
        private PreviewPacket packet;
        private List<Slot> slots;
        private Font font;
        private int maxWidth;
        private Layout layout;

        boolean accept(byte[] message, long token) throws IOException {
            if (packet != null && packet.token() == token && Arrays.equals(bytes, message)) return true;
            var next = PreviewPacket.decode(message);
            if (next.token() != token) return false;
            if (packet == null || packet.token() != token || !sameContent(packet, next)) invalidateResources();
            packet = next;
            bytes = message;
            return true;
        }

        private static boolean sameContent(PreviewPacket a, PreviewPacket b) {
            if (!a.title().equals(b.title()) || a.rows().size() != b.rows().size()) return false;
            for (int i = 0; i < a.rows().size(); i++) {
                var old = a.rows().get(i);
                var row = b.rows().get(i);
                if (old.count() != row.count() || !old.material().equals(row.material())
                        || !old.model().equals(row.model()) || !old.label().equals(row.label())) return false;
            }
            return true;
        }

        void invalidateResources() {
            slots = null;
            font = null;
            layout = null;
        }

        void clear() {
            bytes = null;
            packet = null;
            invalidateResources();
        }

        String title() { return packet == null ? "" : packet.title(); }
        int progress(int index) { return packet.rows().get(index).progress(); }

        List<Slot> slots() {
            if (slots == null) slots = packet.rows().stream().map(Slot::from).toList();
            return slots;
        }

        Layout layout(Font current, int guiWidth) {
            int limit = Math.min(145, guiWidth / 2 - 19);
            if (layout != null && font == current && maxWidth == limit) return layout;
            font = current;
            maxWidth = limit;
            var items = slots();
            int desired = font.width(title()) + 12;
            int[] amounts = new int[items.size()];
            for (int i = 0; i < items.size(); i++) {
                Slot slot = items.get(i);
                amounts[i] = slot.amount.isEmpty() ? 0 : font.width(slot.amount);
                desired = Math.max(desired, 36 + font.width(slot.name) + amounts[i]);
            }
            int width = Math.min(Math.max(70, desired), limit);
            Line[] lines = new Line[items.size()];
            for (int i = 0; i < items.size(); i++) {
                int right = width - 5 - amounts[i];
                lines[i] = new Line(font.plainSubstrByWidth(items.get(i).name, Math.max(0, right - 26)), right);
            }
            return layout = new Layout(width, font.plainSubstrByWidth(title(), Math.max(0, width - 12)), lines);
        }
    }
    private static BlockPos target;
    private static Object level;
    private static long token;
    private static int wait,age;
    private static final Preview preview = new Preview();

    static void invalidateResources() { preview.invalidateResources(); }

    static void register() {
        StreamCodec<RegistryFriendlyByteBuf,Payload> codec=StreamCodec.of((buf,p)->buf.writeBytes(p.bytes),buf->{
            if(buf.readableBytes()>PreviewPacket.LIMIT) throw new IllegalArgumentException("Oversized kitchen preview");
            byte[] bytes=new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return new Payload(bytes);
        });
        PayloadTypeRegistry.clientboundPlay().register(Payload.ID,codec);
        PayloadTypeRegistry.serverboundPlay().register(Payload.ID,codec);
        ClientPlayNetworking.registerGlobalReceiver(Payload.ID,(msg,ctx)->{
            try {
                if(target==null || level!=ctx.client().level || !preview.accept(msg.bytes, token)) return;
                age=0;
                if(preview.title().isEmpty()) wait=40;
            } catch(IOException ignored) { clear(); }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->clear());
        ClientTickEvents.END_CLIENT_TICK.register(KitchenPreviewHud::tick);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,Payload.ID.id(),(graphics,delta)->draw(graphics));
    }
    private static void clear() {
        target=null;
        level=null;
        preview.clear();
        token++;
    }
    private static BlockPos aim(Minecraft client) {
        return client.gui.screen()==null && client.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK ? hit.getBlockPos():null;
    }
    private static void tick(Minecraft client) {
        var pos=aim(client);
        if(pos==null || client.level==null || client.player==null || !ClientPlayNetworking.canSend(Payload.ID)) {
            if(target!=null) clear();
            return;
        }
        if(!pos.equals(target) || level!=client.level) {
            clear();
            age=0;
            target=pos.immutable();
            level=client.level;
            wait=2;
            return;
        }
        if (age <= 25) age++;
        if(--wait>0) return;
        wait=6;
        ClientPlayNetworking.send(new Payload(ByteBuffer.allocate(20).putLong(token)
                .putInt(pos.getX()).putInt(pos.getY()).putInt(pos.getZ()).array()));
    }
    private static void draw(GuiGraphicsExtractor g) {
        var client=Minecraft.getInstance();
        if(age>25 || preview.title().isEmpty() || target==null || level!=client.level || !target.equals(aim(client))) return;
        var font=client.font;
        var slots = preview.slots();
        if("厨架".equals(preview.title())) {
            if(slots.isEmpty())return;
            var slot=slots.getFirst();
            if(slot.icon.isEmpty())return;
            int x=g.guiWidth()/2-8, y=g.guiHeight()/2+8;
            g.fakeItem(slot.icon,x,y);
            g.itemDecorations(font,slot.icon,x,y,slot.decoration);
            return;
        }
        var layout = preview.layout(font, g.guiWidth());
        int width = layout.width;
        if(width<62) return;
        int height=21+Math.max(1,slots.size())*19;
        int x=g.guiWidth()/2+14,y=Math.max(3,(g.guiHeight()-height)/2);
        // Leave the right edge clear for the vanilla sidebar on narrow screens.
        if (g.guiWidth()-x-width < 95) x=g.guiWidth()/2-14-width;
        g.fill(x,y,x+width,y+height,0xd419151b);
        g.fill(x,y,x+width,y+1,0xffdaac62);
        g.text(font,layout.title,x+6,y+5,0xffffda98,false);
        y+=17;
        if(slots.isEmpty()) g.text(font,"空",x+6,y+4,0xffbab4ae,false);
        for(int i=0; i<slots.size(); i++) {
            var slot = slots.get(i);
            var line = layout.lines[i];
            g.item(slot.icon,x+4,y);
            g.text(font,line.name,x+24,y+4,0xfff7f2ea,false);
            if (!slot.amount.isEmpty()) g.text(font,slot.amount,x+line.right,y+4,0xffe4cfab,false);
            int progress = preview.progress(i);
            if(progress>=0) {
                g.fill(x+24,y+15,x+width-5,y+17,0xff544642);
                g.fill(x+24,y+15,x+24+(width-29)*progress/100,y+17,progress==100?0xff89d999:0xffefae4c);
            }
            y+=19;
        }
    }
}
