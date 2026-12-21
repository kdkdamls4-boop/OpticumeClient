package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin extends AbstractContainerWidget {
    @Unique
    private final int[] opticume$gradPair = new int[2];

    protected AbstractSelectionListMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void opticume$extractThemedListBg(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        // Vanilla list entries render white text; always use dark translucent obsidian glass for WCAG contrast.
        float x = this.getX();
        float y = this.getY();
        float w = this.getWidth();
        float h = this.getHeight();
        float r = 8.0f;
        InterfaceModule iface = InterfaceModule.getInstance();
        boolean glass = (iface == null || iface.isEffectiveLiquidGlass("SelectionList"))
                && AdaptiveVisualsController.getInstance().isLiquidGlassAllowed();
        if (glass) {
            KawaseBlurRenderer.requestWorldBlur(iface != null ? iface.getBlurPasses() : 3,
                    iface != null ? iface.getBlurOffset() : 2.0f);
            Render2DHelper.drawBlurredRoundedRect(graphics, x, y, w, h, r, 0x5510131C, 1.0f);
        }
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, this.opticume$gradPair);
        int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(this.opticume$gradPair[0], this.opticume$gradPair[1], 0.5f), 115);
        Render2DHelper.drawRoundedRectFloat(graphics, x, y, w, h, r, 0xBA10131C);
        Render2DHelper.drawRoundedOutlineFloat(graphics, x, y, w, h, r, 0.85f, borderCol);
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void opticume$hideVanillaListSeparators(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        ci.cancel();
    }
}
