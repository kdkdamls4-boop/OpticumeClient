package dev.opticumeclient.mixin;

import dev.opticumeclient.client.hud.CustomHotbarHud;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.visuals.CrosshairModule;
import dev.opticumeclient.client.modules.visuals.NoRenderModule;
import dev.opticumeclient.client.modules.visuals.PotionFXModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.minecraft.client.gui.contextualbar.ExperienceBar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(Hud.class)
public abstract class InGameHudMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void opticume$onRenderHud(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        ModuleManager.getInstance().onRender2D(context, tickCounter.getGameTimeDeltaPartialTick(false));
        dev.opticumeclient.client.gps.GpsManager.getInstance().renderOverlay(context);
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelVanillaCrosshair(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        CrosshairModule crosshair = CrosshairModule.getInstance();
        if (crosshair != null && crosshair.isEnabled()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelPortalOverlay(GuiGraphicsExtractor context, float alpha, CallbackInfo ci) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isBadEffects()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelConfusionOverlay(GuiGraphicsExtractor context, float progress, CallbackInfo ci) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isBadEffects()) {
            ci.cancel();
        }
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelScoreboardSidebar(GuiGraphicsExtractor context, Objective objective, CallbackInfo ci) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if (noRender != null && noRender.isScoreboard()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelVanillaEffects(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        PotionFXModule potionFx = PotionFXModule.getInstance();
        if (potionFx != null && potionFx.shouldHideVanillaEffects()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelVanillaHotbar(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        if (CustomHotbarHud.replacesVanillaHotbar()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"))
    private void opticume$beginHudFrame(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        CustomHotbarHud.beginHudFrame();
    }

    @Inject(method = "extractHearts", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelVanillaHearts(GuiGraphicsExtractor context, Player player, int left, int top,
                                              int lineHeight, int regeneratingHeartIndex, float maxHealth,
                                              int lastHealth, int displayHealth, int absorption,
                                              boolean blinking, CallbackInfo ci) {
        if (CustomHotbarHud.replacesVanillaHearts()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractFood", at = @At("HEAD"), cancellable = true)
    private void opticume$cancelVanillaFood(GuiGraphicsExtractor context, Player player, int top, int right, CallbackInfo ci) {
        if (CustomHotbarHud.replacesVanillaHunger()) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "extractHotbarAndDecorations",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"
            )
    )
    private void opticume$redirectContextualBarBackground(ContextualBar bar, GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (bar instanceof ExperienceBar && CustomHotbarHud.replacesVanillaXp()) {
            CustomHotbarHud.markVanillaXpBarSuppressed();
            return;
        }
        bar.extractBackground(context, tickCounter);
    }

    @Redirect(
            method = "extractHotbarAndDecorations",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"
            )
    )
    private void opticume$redirectExperienceLevel(GuiGraphicsExtractor context, Font font, int level) {
        if (CustomHotbarHud.replacesVanillaXp()) {
            return;
        }
        ContextualBar.extractExperienceLevel(context, font, level);
    }
}
