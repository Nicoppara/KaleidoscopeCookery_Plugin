from mapping import *

src = base.parent / "src/main/java/net/kaleidoscope/client"
api = home / "KaleidoscopeLib-Bukkit/api/src/main/java/net/kaleidoscope/lib/api/client"


def cut(s, a, b, body=""):
    i = s.index(a)
    return s[:i] + body + s[s.index(b, i) :]


def sources(v):
    d = cache / v
    scan = next(d.glob("*.scan")).read_text().splitlines()
    index = next(
        l.split(" #SERVERBOUND_CUSTOM_PAYLOAD")[0].count(" #")
        for l in scan
        if " #SERVERBOUND_CUSTOM_PAYLOAD" in l
    )
    assert 0 < index < 128
    legacy = v.startswith("1.")
    n = int(v.split(".")[-1]) if legacy else 100
    gui = "Gui" if legacy or v.startswith("26.1") else "Hud"
    files = {
        p.stem: p.read_text(encoding="utf8")
        for p in src.rglob("*.java")
        if not p.stem.startswith(("BlockDisplay", "Oil", "FastBlock"))
    }
    for name in ["DecoderMixin", "TickMixin", "PlayChannels"]:
        files[name] = (base / (name + ".java")).read_text().replace("PLAY_PAYLOAD_ID", str(index))
    s = cut(
        files["EffectHudClient"],
        " implements ClientModInitializer",
        "    private static final EffectTimeline",
        "{\n",
    )
    s = cut(
        s,
        "    @Override public void onInitializeClient",
        "    private static void receive",
        """    public static void tick(Minecraft client) {
        Visuals.tick(client);
        KitchenPreviewHud.tick(client);
        if (client.level != null && !client.isPaused() && client.level.tickRateManager().runsNormally()) {
            FriendsDrinkClient.tick(client, TIMELINE.friendsDrink());
            tickEffects();
        }
    }
    static void clear(Minecraft client) {
        FriendsDrinkClient.clear(client);
        TIMELINE.clear();
        HOLDERS.clear();
        effects = List.of();
        dirty = false;
    }
""",
    ).replace("private static void receive", "static void receive")
    if n < 5:
        s = cut(
            s,
            "        dirty |= TIMELINE.advance();",
            "    public static Collection",
            """        TIMELINE.advance();
        dirty = !effects.isEmpty() || dirty;
    }
""",
        )
    if n < 6:
        s = s.replace('id.withPrefix("mob_effect/")', "id").replace('"mob_effect/luck"', '"luck"')
    files["EffectHudClient"] = s
    s = cut(files["KitchenPreviewHud"], "    private record Payload", "    record Slot")
    s = cut(
        s,
        "    static void register()",
        "    private static void clear()",
        """    static void receive(byte[] data) {
        try {
            if (target==null || level!=Minecraft.getInstance().level || !preview.accept(data,token)) return;
            age=0;
            if(preview.title().isEmpty())wait=40;
        } catch (IOException ignored) { clear(); }
    }
""",
    )
    files["KitchenPreviewHud"] = (
        s.replace("final class KitchenPreviewHud", "public final class KitchenPreviewHud")
        .replace("private static void draw", "public static void draw")
        .replace("private static void clear", "static void clear")
        .replace("private static void tick", "static void tick")
        .replace(
            "ClientPlayNetworking.canSend(Payload.ID)", "PlayChannels.canSend(PreviewPacket.CHANNEL)"
        )
        .replace("ClientPlayNetworking.send(new Payload(", "PlayChannels.send(PreviewPacket.CHANNEL,")
        .replace(".array()));", ".array());")
    )
    s = cut(
        files["BinderScreen"],
        "    private record Packet",
        "            var bytes=ByteBuffer",
        """    static void receive(byte[] data){
""",
    )
    s = cut(
        s, "        });\n    }\n    private final long token", "    private final long token", "    }\n"
    )
    s = (
        s.replace("msg.data", "data")
        .replace("ctx.client()", "net.minecraft.client.Minecraft.getInstance()")
        .replace(
            "ClientPlayNetworking.canSend(Packet.ID)", 'PlayChannels.canSend("kaleidoscope:binder")'
        )
        .replace("ClientPlayNetworking.send(new Packet(", 'PlayChannels.send("kaleidoscope:binder",')
        .replace(".array()));", ".array());")
    )
    if n < 9:
        s = (
            s.replace("import net.minecraft.client.input.MouseButtonEvent;", "")
            .replace("MouseButtonEvent event,boolean twice", "double x,double y,int button")
            .replace("event.button()", "button")
        )
    if n < 6:
        s = s.replace(
            "g.pose().pushMatrix().translate(left,top).scale(1.5f);",
            "g.pose().pushPose();g.pose().translate(left,top,0);g.pose().scale(1.5f,1.5f,1);",
        ).replace("g.pose().popMatrix()", "g.pose().popPose()")
    if n < 5:
        s = s.replace(
            "net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED",
            "net.minecraft.client.renderer.RenderType::guiTextured",
        )
    files["BinderScreen"] = s
    s = cut(
        files["FriendsDrinkClient"],
        "    private record Update",
        "    private static final IntOpenHashSet",
    )
    files["FriendsDrinkClient"] = cut(
        s,
        "    static void register()",
        "    private static void useLevel",
        """    static void receive(FriendsDrinkPacket snapshot) {
        useLevel(Minecraft.getInstance());
        sources=snapshot.targets();
        received=tick;
    }
""",
    )
    s = cut(files["Visuals"], "    private record Cue", "    private record State")
    s = cut(
        s,
        "    static void register()",
        "            if(world!=client.level)",
        """    static void clear(){reset(null);paintings=0;}
    static void tick(Minecraft client){
""",
    ).replace(
        "        });\n    }\n    private static void reset", "    }\n    private static void reset"
    )
    files["Visuals"] = cut(
        s,
        "    private static void bind",
        "    private static void receive",
        """    static void message(String path,byte[] data){
        switch(path){
            case "painting_shapes/v1" -> receive(Kind.PAINT,data);
            case "skewer_eating/v1" -> receive(Kind.EAT,data);
            case "oil_press_strike/v2" -> receive(Kind.PRESS,data);
            case "numb_crosshair/self_v1" -> receive(Kind.NUMB,data);
        }
    }
""",
    )
    s = (
        files["HudMixin"]
        .replace("gui.Hud;", f"gui.{gui};")
        .replace("Mixin(Hud.class)", f"Mixin({gui}.class)")
    )
    s = s.replace(
        "abstract class HudMixin {",
        """abstract class HudMixin {
    @Inject(method="extractRenderState",at=@At("RETURN"))
    private void kaleidoscope$preview(net.minecraft.client.gui.GuiGraphicsExtractor g,net.minecraft.client.DeltaTracker delta,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        net.kaleidoscope.client.KitchenPreviewHud.draw(g);
    }
""",
    )
    if n < 6:
        s = s.split('    @Inject(method = "getMobEffectSprite"')[0] + "}\n"
        s = s.replace(
            "graphics.pose().pushMatrix().translate((float)Math.cos(a)*24,(float)Math.sin(a)*24);",
            "graphics.pose().pushPose(); graphics.pose().translate(Math.cos(a)*24,Math.sin(a)*24,0);",
        ).replace("graphics.pose().popMatrix()", "graphics.pose().popPose()")
        files["SpriteMixin"] = """package net.kaleidoscope.client.mixin;
import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.client.resources.MobEffectTextureManager;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(MobEffectTextureManager.class)
abstract class SpriteMixin {
    @Inject(method="get", at=@At("HEAD"), cancellable=true)
    private void kaleidoscope$icon(Holder<MobEffect> effect, CallbackInfoReturnable<net.minecraft.client.renderer.texture.TextureAtlasSprite> cir){
        var id=EffectHudClient.displaySprite(effect);
        if(id!=null) cir.setReturnValue(((net.minecraft.client.resources.TextureAtlasHolder)(Object)this).getSprite(id));
    }
}
"""
    files["HudMixin"] = s
    if n < 11:
        files["EffectsInInventoryMixin"] = files["EffectsInInventoryMixin"].replace(
            "extractRenderState", "renderEffects"
        )
    if n < 11:
        files["ArmMixin"] = files["ArmMixin"].replace("model.player.PlayerModel", "model.PlayerModel")
    if n < 9:
        files["ArmMixin"] = files["ArmMixin"].replace("AvatarRenderState", "PlayerRenderState")
    if legacy or v.startswith("26.1"):
        files["HandMixin"] = files["HandMixin"].replace("submitArmWithItem", "renderArmWithItem")
    if n < 9:
        files["HandMixin"] = files["HandMixin"].replace("SubmitNodeCollector", "MultiBufferSource")
    if n < 5:
        files["HandMixin"] = files["HandMixin"].replace("FIXED,pose", "FIXED,false,pose")
    if v in ("26.3", "26.4", "26.4.1"):
        del files["HandMixin"]
    if legacy and n < 11:
        s = files["PressToolMixin"]
        if n < 9:
            s = (
                s.replace("submitArmWithItem", "renderArmWithItem")
                .replace("SubmitNodeCollector", "MultiBufferSource")
                .replace("AvatarRenderState", "PlayerRenderState")
            )
            s = cut(s, "        var tool=new ItemStackRenderState();", "        pose.pushPose();")
            s = s.replace(
                "tool.submit(pose,collector,light,OverlayTexture.NO_OVERLAY,player.outlineColor);",
                "client.getItemRenderer().renderStatic(stack,ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,pose,collector,client.level,player.id);",
            )
        if n < 4:
            s = (
                s.replace("ArmedEntityRenderState", "LivingEntityRenderState")
                .replace(
                    "net.minecraft.client.renderer.item.ItemStackRenderState",
                    "net.minecraft.client.resources.model.BakedModel",
                )
                .replace(
                    "ItemStackRenderState original,ItemStack stack,",
                    "BakedModel original,ItemStack stack,ItemDisplayContext context,",
                )
            )
        else:
            s = (
                s.replace("original,ItemStack stack,", "original,")
                .replace(" || stack.isEmpty()", "")
                .replace(
                    " actor))return;",
                    """ actor))return;
        var stack=strike.off()?actor.getOffhandItem():actor.getMainHandItem();
        if(stack.isEmpty())return;""",
                )
            )
        files["PressToolMixin"] = s
    for name, s in files.items():
        s = re.sub(r"import net.fabricmc.*;\n", "", s)
        if n < 11:
            s = s.replace("Identifier", "ResourceLocation")
        if gui == "Gui":
            s = s.replace(".gui.screen()", ".screen").replace(".gui.setScreen(", ".setScreen(")
        if legacy:
            for a, b in [
                ("GuiGraphicsExtractor", "GuiGraphics"),
                ("extractRenderState", "render"),
                ("extractCrosshair", "renderCrosshair"),
                ("extractEffects", "renderEffects"),
                ("g.text(", "g.drawString("),
                ("g.item(", "g.renderItem("),
                ("g.fakeItem(", "g.renderFakeItem("),
                ("g.itemDecorations(", "g.renderItemDecorations("),
                ("g.centeredText(", "g.drawCenteredString("),
            ]:
                s = s.replace(a, b)
        if name == "FriendsDrinkPoseMixin":
            s = s.replace('method = "render(', 'method = "extractRenderState(')
        files[name] = s
    from adapt import adjust, standard_mixins

    return standard_mixins(adjust(files, n, v), v)
