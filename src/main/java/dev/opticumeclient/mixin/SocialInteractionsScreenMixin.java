package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(SocialInteractionsScreen.class)
public abstract class SocialInteractionsScreenMixin extends Screen {
    @Unique
    private final int[] opticume$gradPair = new int[2];

    @Shadow
    private int marginX() {
        throw new AssertionError();
    }

    @Shadow
    private int windowHeight() {
        throw new AssertionError();
    }

    protected SocialInteractionsScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void opticume$extractThemedSocialBg(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                float delta, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        super.extractBackground(graphics, mouseX, mouseY, delta);
        TextureAssets.ensureInitialized();
        // SocialInteractions rows render white text; always use dark translucent obsidian glass for WCAG contrast.
        float x = this.marginX() + 1.0f;
        float y = 62.0f;
        float w = 240.0f;
        float h = this.windowHeight() + 20.0f;
        float r = 8.0f;
        InterfaceModule iface = InterfaceModule.getInstance();
        boolean glass = (iface == null || iface.isEffectiveLiquidGlass("SocialInteractions"))
                && AdaptiveVisualsController.getInstance().isLiquidGlassAllowed();
        if (glass) {
            KawaseBlurRenderer.requestWorldBlur(iface != null ? iface.getBlurPasses() : 3,
                    iface != null ? iface.getBlurOffset() : 2.0f);
            Render2DHelper.drawBlurredRoundedRect(graphics, x, y, w, h, r, 0x5510131C, 1.0f);
        }
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, this.opticume$gradPair);
        int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(this.opticume$gradPair[0], this.opticume$gradPair[1], 0.5f), 135);
        Render2DHelper.drawGlow(graphics, x, y + 1.5f, w, h, 6.0f, 0x55000000);
        Render2DHelper.drawRoundedRectFloat(graphics, x, y, w, h, r, 0xCC10131C);
        Render2DHelper.drawRoundedOutlineFloat(graphics, x, y, w, h, r, 0.9f, borderCol);
        Render2DHelper.drawTextureFloat(graphics, TextureAssets.ICON_SEARCH,
                this.marginX() + 13.0f, 76.0f, 12.0f, 12.0f, 0xDCE2E8F0);
        ci.cancel();
    }
}
