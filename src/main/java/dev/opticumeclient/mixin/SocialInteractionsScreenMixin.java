package dev.opticumeclient.mixin;

import dev.opticumeclient.client.hud.HudPanelRenderer;
import dev.opticumeclient.client.render.ColorUtils;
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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(SocialInteractionsScreen.class)
public abstract class SocialInteractionsScreenMixin extends Screen {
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
        float x = this.marginX() + 1.0f;
        float y = 62.0f;
        float w = 240.0f;
        float h = this.windowHeight() + 20.0f;
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(pair[0], pair[1], 0.5f), 125);
        HudPanelRenderer.beginWidget("SocialInteractions");
        try {
            HudPanelRenderer.drawSurface(graphics, "SocialInteractions", x, y, w, h, 8.0f, 232, 42);
            Render2DHelper.drawRoundedOutlineFloat(graphics, x, y, w, h, 8.0f, 0.9f, borderCol);
            Render2DHelper.drawTextureFloat(graphics, TextureAssets.ICON_SEARCH,
                    this.marginX() + 13.0f, 76.0f, 12.0f, 12.0f, HudPanelRenderer.hudMutedColor(0.92f));
        } finally {
            HudPanelRenderer.endWidget();
        }
        ci.cancel();
    }
}
