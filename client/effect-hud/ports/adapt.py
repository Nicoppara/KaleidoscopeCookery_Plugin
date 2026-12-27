from mapping import *


def adjust(files, n, v):
    if n < 11:
        files["CameraMixin"] = files["CameraMixin"].replace("this).entity()", "this).getEntity()")
        files["DreamTravelMixin"] = files["DreamTravelMixin"].replace(
            '"shouldTravelInFluid"', '"travel"'
        )
    if n < 5:
        files["DreamSprintMixin"] = files["DreamSprintMixin"].replace(
            '{"shouldStopSwimSprinting", "aiStep"}', '"aiStep"'
        )
    if n < 4:
        files["DreamSprintMixin"] = files["DreamSprintMixin"].replace(
            '"canStartSprinting"', '"hasEnoughImpulseToStartSprinting"'
        )
    if n == 5:
        files["BinderScreen"] = files["BinderScreen"].replace(
            "net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED",
            "net.minecraft.client.renderer.RenderType::guiTextured",
        )
    if n < 6:
        files["SpriteMixin"] = (
            files["SpriteMixin"].split("    @Inject")[0]
            + """    @org.spongepowered.asm.mixin.Unique private net.minecraft.resources.ResourceLocation kaleidoscope$override;

    @Inject(method="get",at=@At("HEAD"))
    private void kaleidoscope$remember(Holder<MobEffect> effect,CallbackInfoReturnable<net.minecraft.client.renderer.texture.TextureAtlasSprite> cir){
        kaleidoscope$override=EffectHudClient.displaySprite(effect);
    }

    @ModifyArg(method="get",at=@At(value="INVOKE",target="Lnet/minecraft/client/resources/MobEffectTextureManager;getSprite(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"))
    private net.minecraft.resources.ResourceLocation kaleidoscope$icon(net.minecraft.resources.ResourceLocation vanilla){
        return kaleidoscope$override==null?vanilla:kaleidoscope$override;
    }
}
"""
        )
    if v in ("26.3", "26.4", "26.4.1"):
        files["Visuals"] = files["Visuals"].replace("pose.mulPose(", "pose.rotate(")
        files["DreamTravelMixin"] = (
            files["DreamTravelMixin"]
            .replace('{"shouldTravelInFluid", "travelInFluid"}', '"travelInFluid"')
            .replace("require = 2", "require = 1")
            .replace(
                "abstract class DreamTravelMixin {",
                """abstract class DreamTravelMixin {
    @ModifyExpressionValue(method="shouldTravelInFluid", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/LivingEntity;isInLiquid()Z"))
    private boolean kaleidoscope$fluid(boolean liquid) {
        return liquid || EffectHudClient.airSwimming(this);
    }
""",
            )
        )
        files["HandMixin"] = (base / "Hand263.java").read_text()
    return files


# Older Forge builds do not provide MixinExtras. Use standard injection points there.
def standard_mixins(files, v):
    for k, s in files.items():
        if "ModifyExpressionValue" in s:
            s = s.replace(
                "import com.llamalad7.mixinextras.injector.ModifyExpressionValue;",
                "import org.spongepowered.asm.mixin.injection.Redirect;",
            )

            def redirect(m):
                pre, owner, method, tail, typ, var = m.groups()
                return (
                    pre.replace("@ModifyExpressionValue", "@Redirect")
                    + tail
                    + owner.replace("/", ".")
                    + " instance) {\n        "
                    + typ
                    + " "
                    + var
                    + " = instance."
                    + method
                    + "();"
                )

            s = re.sub(
                r'(@ModifyExpressionValue\(.*?target\s*=\s*"L([^;]+);(\w+)\(\).*?\n\s*private [^{]+?\$[\w]+\()((?:))([\w<>]+) (\w+)\) \{',
                redirect,
                s,
                flags=re.S,
            )
        if k == "CameraMixin":
            s = (
                s.replace(
                    "import com.llamalad7.mixinextras.injector.ModifyReturnValue;",
                    "import org.spongepowered.asm.mixin.injection.Inject;\nimport org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;",
                )
                .replace(
                    '@ModifyReturnValue(method = "getFluidInCamera",',
                    '@Inject(method = "getFluidInCamera", cancellable=true,',
                )
                .replace(
                    "private FogType kaleidoscope$lavaVision(FogType fluid) {",
                    "private void kaleidoscope$lavaVision(CallbackInfoReturnable<FogType> cir) {",
                )
                .replace("return fluid == FogType.LAVA &&", "if(cir.getReturnValue() == FogType.LAVA &&")
                .replace(" ? FogType.NONE : fluid;", ") cir.setReturnValue(FogType.NONE);")
            )
        files[k] = s
    if v in ("26.4", "26.4.1"):
        files["HudMixin"] = files["HudMixin"].replace("net.minecraft.client.DeltaTracker delta,", "")
        files["CameraMixin"] = files["CameraMixin"].replace("getFluidInCamera", "getFogType")
        files["DreamSprintMixin"] = (
            files["DreamSprintMixin"]
            .replace('{"shouldStopSwimSprinting", "aiStep"}', '"aiStep"')
            .replace("require = 2", "require = 1")
            .replace('    @Redirect(method = "canStartSprinting"', """
    @Redirect(method = "shouldStopSwimSprinting", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isInSwimmableLiquid()Z"))
    private boolean kaleidoscope$canSwim(net.minecraft.client.player.LocalPlayer player) {
        return player.isInSwimmableLiquid() || EffectHudClient.airSwimming(this) || EffectHudClient.lavaSwimming(this);
    }

    @Redirect(method = "canStartSprinting" """.rstrip())
            .replace("isUnderWater()Z", "isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z")
            .replace("$startSwimming(net.minecraft.client.player.LocalPlayer instance)",
                     "$startSwimming(net.minecraft.client.player.LocalPlayer instance, net.minecraft.tags.TagKey<net.minecraft.world.level.material.Fluid> tag)")
            .replace("instance.isUnderWater()", "instance.isEyeInFluid(tag)")
        )
        files["BinderScreen"] = files["BinderScreen"].replace(
            "GuiGraphicsExtractor g,int x,int y,float delta", "GuiGraphicsExtractor g"
        ).replace("renderer.RenderPipelines.GUI_TEXTURED", "gui.GuiPipeline.TEXTURED")
    return files
