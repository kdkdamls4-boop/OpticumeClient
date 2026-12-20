package dev.opticumeclient.mixin;

import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.ui.menu.MenuBackdrop;
import dev.opticumeclient.client.ui.menu.MenuWallpapers;
import dev.opticumeclient.client.ui.menu.OpticumeAltScreen;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import dev.opticumeclient.client.ui.menu.OpticumeGalleryScreen;
import dev.opticumeclient.client.ui.menu.OpticumeMainMenuScreen;
import dev.opticumeclient.client.ui.menu.ProxyScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the user's selected menu wallpaper on vanilla non-in-world menu screens
 * and applies Light/Dark Global UI frosted tinting to in-world pause/options screens.
 */
@Environment(EnvType.CLIENT)
@Mixin(Screen.class)
public abstract class ScreenBackgroundMixin {
    @Shadow
    protected Minecraft minecraft;

    @Shadow
    public int width;

    @Shadow
    public int height;

    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void opticume$extractCustomWallpaper(GuiGraphicsExtractor context, float delta, CallbackInfo ci) {
        if (this.minecraft != null && this.minecraft.level != null) {
            return;
        }
        Object self = this;
        if (self instanceof OpticumeMainMenuScreen
                || self instanceof OpticumeAltScreen
                || self instanceof OpticumeGalleryScreen
                || self instanceof ProxyScreen) {
            return;
        }
        MenuWallpapers.Wallpaper wp = MenuWallpapers.selected();
        if (wp == null || wp.panorama()) {
            return;
        }
        TextureAssets.ensureInitialized();
        MenuBackdrop.renderWallpaperCover(context, wp, this.width, this.height, 0.0f, 0.0f, 1.0f, 1.0f);
        // Place the wallpaper in Stratum 0 before extractBlurredBackground() triggers blurBeforeThisStratum().
        context.nextStratum();
        ci.cancel();
    }

    @Inject(method = "extractTransparentBackground", at = @At("HEAD"), cancellable = true)
    private void opticume$extractThemedTransparentBg(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        if ((Object) this instanceof ClickGuiScreen) {
            return;
        }
        opticume$renderThemedBackdrop(context, 0, 0, this.width, this.height);
        ci.cancel();
    }

    @Inject(
            method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIII)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void opticume$extractThemedInWorldMenuBg(GuiGraphicsExtractor context, int x, int y, int width, int height, CallbackInfo ci) {
        if (this.minecraft == null || this.minecraft.level == null || !OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        if ((Object) this instanceof ClickGuiScreen) {
            return;
        }
        opticume$renderThemedBackdrop(context, x, y, width, height);
        ci.cancel();
    }

    private void opticume$renderThemedBackdrop(GuiGraphicsExtractor context, int x, int y, int width, int height) {
        boolean container = (Object) this instanceof AbstractContainerScreen<?>;
        boolean dark = OpticumeButtonStyle.resolveEffectiveDarkMode();
        int accent = SystemTheme.primary();
        if (container) {
            int topCol = ColorUtils.interpolateColor(0xFF0A0D16, accent, 0.06f);
            int botCol = ColorUtils.interpolateColor(0xFF060810, accent, 0.08f);
            int topA = dark ? 112 : 68;
            int botA = dark ? 146 : 96;
            context.fillGradient(x, y, x + width, y + height,
                    ColorUtils.withAlpha(topCol, topA), ColorUtils.withAlpha(botCol, botA));
            return;
        }
        if (dark) {
            int themeBg = SystemTheme.bg();
            int top = ColorUtils.withAlpha(ColorUtils.interpolateColor(0xFF0A0D16, themeBg, 0.35f), 148);
            int bot = ColorUtils.withAlpha(ColorUtils.interpolateColor(0xFF060810, themeBg, 0.35f), 182);
            context.fillGradient(x, y, x + width, y + height, top, bot);
        } else {
            int top = ColorUtils.withAlpha(ColorUtils.interpolateColor(0xFF141824, accent, 0.08f), 88);
            int bot = ColorUtils.withAlpha(ColorUtils.interpolateColor(0xFF0E121C, accent, 0.10f), 118);
            context.fillGradient(x, y, x + width, y + height, top, bot);
        }
    }
}
