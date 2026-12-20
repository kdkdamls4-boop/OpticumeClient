package dev.opticumeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.opticumeclient.client.modules.visuals.NoRenderModule;
import dev.opticumeclient.client.modules.visuals.TotemEffectModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {

    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
    private static void opticume$cancelFire(PoseStack matrices, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isFire()) {
            ci.cancel();
        }
    }

    @Unique
    private static final ThreadLocal<Boolean> OPTICUME_TOTEM_SCALED = ThreadLocal.withInitial(() -> false);

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelTotemAnimation(PlayerRenderState playerRenderState, PoseStack matrices, float partialTick, SubmitNodeCollector collector, CallbackInfo ci) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isTotem()) {
            ci.cancel();
            return;
        }
        TotemEffectModule totemFx = TotemEffectModule.getInstance();
        if (totemFx != null && totemFx.isEnabled()) {
            if (totemFx.shouldCancelVanillaTotem()) {
                ci.cancel();
                return;
            }
            float s = totemFx.getOverlayScale();
            if (Math.abs(s - 1.0f) > 0.01f) {
                matrices.pushPose();
                matrices.scale(s, s, s);
                OPTICUME_TOTEM_SCALED.set(true);
            }
        }
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("RETURN"))
    private void opticume$restoreTotemScale(PlayerRenderState playerRenderState, PoseStack matrices, float partialTick, SubmitNodeCollector collector, CallbackInfo ci) {
        if (Boolean.TRUE.equals(OPTICUME_TOTEM_SCALED.get())) {
            matrices.popPose();
            OPTICUME_TOTEM_SCALED.set(false);
        }
    }
}
