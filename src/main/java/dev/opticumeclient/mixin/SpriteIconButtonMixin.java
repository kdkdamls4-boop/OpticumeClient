package dev.opticumeclient.mixin;

import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import dev.opticumeclient.client.util.ISpriteIconButtonAccess;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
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
@Mixin(SpriteIconButton.class)
public abstract class SpriteIconButtonMixin extends Button implements ISpriteIconButtonAccess {
    @Shadow @Final protected WidgetSprites sprite;
    @Shadow @Final protected int spriteWidth;
    @Shadow @Final protected int spriteHeight;

    protected SpriteIconButtonMixin(int x, int y, int width, int height, Component message, OnPress onPress, CreateNarration narration) {
        super(x, y, width, height, message, onPress, narration);
    }

    @Override
    public boolean opticume$hasCustomSpriteIcon() {
        if (this.sprite == null) {
            return false;
        }
        Identifier spriteId = this.sprite.get(this.isActive(), this.isHoveredOrFocused());
        return OpticumeButtonStyle.resolveCustomSpriteIcon(spriteId) != null;
    }

    @Inject(method = "extractSprite", at = @At("HEAD"), cancellable = true)
    private void opticume$replacePixelatedSpriteIcon(GuiGraphicsExtractor graphics, int x, int y, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()
                || this.sprite == null
                || !((Object) this instanceof SpriteIconButton.CenteredIcon)) {
            return;
        }
        Identifier spriteId = this.sprite.get(this.isActive(), this.isHoveredOrFocused());
        Identifier customTex = OpticumeButtonStyle.resolveCustomSpriteIcon(spriteId);
        if (customTex != null) {
            TextureAssets.ensureInitialized();
            float iconS = Math.min(this.spriteWidth, this.spriteHeight) * 0.80f;
            float ix = x + (this.spriteWidth - iconS) * 0.5f;
            float iy = y + (this.spriteHeight - iconS) * 0.5f;
            int tint = OpticumeButtonStyle.resolveIconTint(this, this.isActive(), this.isHoveredOrFocused(), this.getAlpha());
            Render2DHelper.drawTextureFloat(graphics, customTex, ix, iy, iconS, iconS, tint);
            ci.cancel();
        }
    }
}
