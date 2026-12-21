package dev.opticumeclient.mixin;

import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(ImageButton.class)
public abstract class ImageButtonMixin extends Button {
    @Shadow @Final protected WidgetSprites sprites;

    protected ImageButtonMixin(int x, int y, int width, int height, Component message, OnPress onPress, CreateNarration narration) {
        super(x, y, width, height, message, onPress, narration);
    }

    @Inject(method = "extractContents", at = @At("HEAD"), cancellable = true)
    private void opticume$replaceRecipeBookButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.sprites == null) {
            return;
        }
        Identifier spriteId = this.sprites.get(this.isActive(), this.isHoveredOrFocused());
        if (spriteId == null) {
            return;
        }
        String path = spriteId.getPath();
        Identifier customIcon = null;
        boolean forceForCustomUi = false;
        boolean isUnmute = false;
        if (path.startsWith("recipe_book/button")) {
            customIcon = TextureAssets.UI_BOOK_ICON;
            forceForCustomUi = true;
        } else if (path.startsWith("social_interactions/unmute_button")) {
            customIcon = TextureAssets.UI_FEEDBACK_ICON;
            isUnmute = true;
        } else if (path.startsWith("social_interactions/mute_button")) {
            customIcon = TextureAssets.UI_FEEDBACK_ICON;
        } else if (path.startsWith("social_interactions/report_button")) {
            customIcon = TextureAssets.UI_REPORT_ICON;
        }
        if (customIcon == null) {
            return;
        }
        BetterInventoryModule bi = BetterInventoryModule.getInstance();
        boolean customActive = OpticumeButtonStyle.isGlobalMcThemeEnabled()
                || (forceForCustomUi && bi != null && bi.isEnabled() && bi.isCustomUiEnabled());
        if (!customActive) {
            return;
        }
        TextureAssets.ensureInitialized();
        OpticumeButtonStyle.renderVanillaButton(
                graphics,
                this,
                this.getX(),
                this.getY(),
                this.getWidth(),
                this.getHeight(),
                this.isActive(),
                this.isHoveredOrFocused(),
                this.getAlpha()
        );
        float iconS = Math.max(4.0f, Math.min(this.getWidth(), this.getHeight()) - 6.0f);
        float ix = this.getX() + (this.getWidth() - iconS) * 0.5f;
        float iy = this.getY() + (this.getHeight() - iconS) * 0.5f;
        int unmuteCol = (isUnmute && this.isActive())
                ? (OpticumeButtonStyle.resolveEffectiveDarkMode() ? 0xFFFF6B6B : 0xFFDC2626)
                : 0;
        int tint = OpticumeButtonStyle.resolveIconTint(this, this.isActive(), this.isHoveredOrFocused(), this.getAlpha(), unmuteCol);
        Render2DHelper.drawTextureFloat(graphics, customIcon, ix, iy, iconS, iconS, tint);
        ci.cancel();
    }
}
