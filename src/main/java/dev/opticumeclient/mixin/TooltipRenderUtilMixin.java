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

    @Inject(method = "extractTooltipBackground", at = @At("HEAD"), cancellable = true)
    private static void opticume$renderAnimatedGlassTooltip(GuiGraphicsExtractor graphics, int x, int y,
                                                            int width, int height, Identifier sprite,
                                                            CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled() || graphics == null) {
            return;
        }
        long nowNs = System.nanoTime();
        if (nowNs - opticume$lastTooltipNs > 180_000_000L
                || width != opticume$lastTooltipW
                || height != opticume$lastTooltipH) {
            opticume$tooltipAnim = 0.0f;
            opticume$lastTooltipW = width;
            opticume$lastTooltipH = height;
            opticume$lastTooltipNs = nowNs;
        } else if (opticume$tooltipAnim < 1.0f) {
            float dt = Math.max(0.0001f, Math.min(0.05f, (nowNs - opticume$lastTooltipNs) * 1.0e-9f));
            opticume$lastTooltipNs = nowNs;
            opticume$tooltipAnim += (1.0f - opticume$tooltipAnim) * (1.0f - (float) Math.exp(-20.0f * dt));
            if (opticume$tooltipAnim > 0.996f) {
                opticume$tooltipAnim = 1.0f;
            }
        } else {
            opticume$lastTooltipNs = nowNs;
        }

        if (opticume$tooltipAnim < 0.996f) {
            float zoom = BetterInventoryModule.computeBetterTabZoom(opticume$tooltipAnim);
            float cx = x + width * 0.5f;
            float cy = y + height * 0.5f;
            graphics.pose().translate(cx, cy);
            graphics.pose().scale(zoom, zoom);
            graphics.pose().translate(-cx, -cy);
        }

        float bx = x - 4.0f;
        float by = y - 4.0f;
        float bw = width + 8.0f;
        float bh = height + 8.0f;
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(pair[0], pair[1], 0.5f), 175);

        Render2DHelper.drawGlow(graphics, bx, by + 1.5f, bw, bh, 5.5f, 0x66000000);
        Render2DHelper.drawRoundedRectFloat(graphics, bx, by, bw, bh, 5.5f, 0xE210121A);
        Render2DHelper.drawRoundedOutlineFloat(graphics, bx, by, bw, bh, 5.5f, 0.9f, borderCol);
        ci.cancel();
    }
}
