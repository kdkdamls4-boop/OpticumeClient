package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(TooltipRenderUtil.class)
public abstract class TooltipRenderUtilMixin {
    @Unique
    private static float opticume$tooltipAnim = 1.0f;
    @Unique
    private static long opticume$lastTooltipNs = 0L;
    @Unique
    private static int opticume$lastTooltipW = -1;
    @Unique
    private static int opticume$lastTooltipH = -1;
    @Unique
    private static final int[] opticume$gradPair = new int[2];

    @Inject(method = "extractTooltipBackground", at = @At("HEAD"), cancellable = true)
    private static void opticume$renderAnimatedGlassTooltip(GuiGraphicsExtractor graphics, int x, int y,
                                                            int width, int height, Identifier sprite,
                                                            CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled() || graphics == null) {
            return;
        }
        long nowNs = System.nanoTime();
        long elapsedNs = nowNs - opticume$lastTooltipNs;
        boolean sizeJump = elapsedNs > 2_000_000L
                && (Math.abs(width - opticume$lastTooltipW) > 6 || Math.abs(height - opticume$lastTooltipH) > 6);
        if (opticume$lastTooltipNs == 0L || elapsedNs < 0L || elapsedNs > 180_000_000L || sizeJump) {
            opticume$tooltipAnim = 0.0f;
            opticume$lastTooltipW = width;
            opticume$lastTooltipH = height;
            opticume$lastTooltipNs = nowNs;
        } else if (elapsedNs > 500_000L && opticume$tooltipAnim < 1.0f) {
            float dt = Math.max(0.0001f, Math.min(0.05f, elapsedNs * 1.0e-9f));
            opticume$lastTooltipNs = nowNs;
            opticume$tooltipAnim += (1.0f - opticume$tooltipAnim) * (1.0f - (float) Math.exp(-20.0f * dt));
            if (opticume$tooltipAnim > 0.996f) {
                opticume$tooltipAnim = 1.0f;
            }
        } else if (elapsedNs > 500_000L) {
            opticume$lastTooltipNs = nowNs;
        }

        // Animate card geometry directly to stay leak-proof regardless of caller matrix state.
        float inv = 1.0f - opticume$tooltipAnim;
        float ease = 1.0f - inv * inv * inv;
        float zoom = BetterInventoryModule.computeBetterTabZoom(opticume$tooltipAnim);
        float alphaFrac = Math.max(0.25f, ease);

        float baseW = width + 8.0f;
        float baseH = height + 8.0f;
        float cx = x + width * 0.5f;
        float cy = y + height * 0.5f;
        float bw = baseW * zoom;
        float bh = baseH * zoom;
        float bx = cx - bw * 0.5f;
        float by = cy - bh * 0.5f;

        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, opticume$gradPair);
        int borderCol = ColorUtils.withAlpha(
                ColorUtils.interpolateColor(opticume$gradPair[0], opticume$gradPair[1], 0.5f),
                Math.round(175.0f * alphaFrac));

        Render2DHelper.drawGlow(graphics, bx, by + 1.5f, bw, bh, 5.5f,
                ColorUtils.rgba(0, 0, 0, Math.round(102.0f * alphaFrac)));
        Render2DHelper.drawRoundedRectFloat(graphics, bx, by, bw, bh, 5.5f,
                ColorUtils.rgba(16, 18, 26, Math.round(226.0f * alphaFrac)));
        Render2DHelper.drawRoundedOutlineFloat(graphics, bx, by, bw, bh, 5.5f, 0.9f, borderCol);
        ci.cancel();
    }
}
