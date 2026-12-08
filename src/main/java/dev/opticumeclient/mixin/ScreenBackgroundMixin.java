package dev.opticumeclient.mixin;

import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.ui.menu.MenuBackdrop;
import dev.opticumeclient.client.ui.menu.MenuWallpapers;
import dev.opticumeclient.client.ui.menu.OpticumeAltScreen;
import dev.opticumeclient.client.ui.menu.OpticumeGalleryScreen;
import dev.opticumeclient.client.ui.menu.OpticumeMainMenuScreen;
import dev.opticumeclient.client.ui.menu.ProxyScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the user's selected menu wallpaper on vanilla non-in-world menu screens
 * (Singleplayer, Multiplayer, Options, Connect, etc.) while letting Opticume's custom
 * menu screens manage their own backdrop and crossfades.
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
}
