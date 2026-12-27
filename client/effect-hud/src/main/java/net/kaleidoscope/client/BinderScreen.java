package net.kaleidoscope.client;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

final class BinderScreen extends Screen {
    private record Packet(byte[] data) implements CustomPacketPayload {
        static final Type<Packet> ID = new Type<>(Identifier.parse("kaleidoscope:binder"));
        public Type<Packet> type() { return ID; }
    }
    static void register() {
        StreamCodec<RegistryFriendlyByteBuf,Packet> codec = StreamCodec.of((buf,msg)->buf.writeBytes(msg.data), buf->{
            if (buf.readableBytes()>8192) throw new IllegalArgumentException("Oversized binder");
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            return new Packet(data);
        });
        PayloadTypeRegistry.clientboundPlay().register(Packet.ID,codec);
        PayloadTypeRegistry.serverboundPlay().register(Packet.ID,codec);
        ClientPlayNetworking.registerGlobalReceiver(Packet.ID,(msg,ctx)->{
            var bytes=ByteBuffer.wrap(msg.data);
            if(bytes.remaining()<10 || ctx.client().gui.screen()!=null)return;
            long token=bytes.getLong();
            int index=bytes.get(), count=bytes.get();
            if(index<0 || index>=count || count>32)return;
            var names=new String[count];
            for(int i=0;i<count;i++){
                if(!bytes.hasRemaining())return;
                int length=Byte.toUnsignedInt(bytes.get());
                if(length>bytes.remaining())return;
                names[i]=new String(msg.data,bytes.position(),length,StandardCharsets.UTF_8);
                if(names[i].startsWith("@")) names[i]=Component.translatable(names[i].substring(1)).getString();
                bytes.position(bytes.position()+length);
            }
            var screen=new BinderScreen(token,names,index);
            for(int i=0;i<count && bytes.hasRemaining();i++){
                int length=Byte.toUnsignedInt(bytes.get());
                if(length>bytes.remaining())break;
                byte[] raw=new byte[length];
                bytes.get(raw);
                var parts=new String(raw,StandardCharsets.UTF_8).split("[|]",2);
                var id=Identifier.tryParse(parts[0]);
                if(id==null)continue;
                var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id);
                if(item==null)continue;
                var icon=new net.minecraft.world.item.ItemStack(item);
                if(parts.length==2 && !parts[1].isEmpty()){
                    var model=Identifier.tryParse(parts[1]);
                    if(model!=null)icon.set(net.minecraft.core.component.DataComponents.ITEM_MODEL,model);
                }
                screen.icons[i]=icon;
            }
            ctx.client().gui.setScreen(screen);
        });
    }
    private final long token;
    private final String[] names;
    private int index;
    private final net.minecraft.world.item.ItemStack[] icons=new net.minecraft.world.item.ItemStack[32];
    private static final Identifier CARD=Identifier.parse("kaleidoscope:textures/gui/recipe_binder_card.png");
    private static final Identifier LABEL=Identifier.parse("kaleidoscope:textures/gui/recipe_binder_text_bg.png");
    private BinderScreen(long token,String[] names,int index){
        super(Component.literal("菜谱夹"));
        this.token=token;
        this.names=names;
        this.index=index;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(vertical!=0) index=Math.clamp(index+(vertical>0?-1:1),0,names.length-1);
        return true;
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean twice){
        if(event.button()==0 && ClientPlayNetworking.canSend(Packet.ID))
            ClientPlayNetworking.send(new Packet(ByteBuffer.allocate(9).putLong(token).put((byte)index).array()));
        onClose();
        return true;
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        int visible=Math.min(7,names.length);
        int start=Math.clamp(index-visible/2,0,names.length-visible);
        int base=height-104;
        for(int pass=0;pass<2;pass++)for(int n=0;n<visible;n++){
            int page=start+n;
            if((page==index)!=(pass==1))continue;
            int left=width/2+(2*n-visible+1)*17-24, top=base-(page==index?12:0);
            g.pose().pushMatrix().translate(left,top).scale(1.5f);
            g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,CARD,0,0,0,0,32,32,32,32);
            if(icons[page]!=null)g.item(icons[page],8,6);
            else g.centeredText(font,Integer.toString(page+1),16,12,0xff4a3728);
            g.pose().popMatrix();
        }
        var label=font.plainSubstrByWidth(names[index],width-85)+"  "+(index+1)+"/"+names.length;
        int w=font.width(label)+22;
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,LABEL,(width-w)/2,base-39,0,0,w,22,32,32,32,32);
        g.centeredText(font,label,width/2,base-32,0xff4a3728);
        g.centeredText(font,"滚轮翻页   左键选定   右键取消",width/2,base+54,0xffffe8b7);
    }
}
