package dev.opticumeclient.mixin;

import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import dev.opticumeclient.client.util.ISpriteIconButtonAccess;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies Dark/Light Global UI styling, hover fill animations, and WCAG-safe dynamic labels
 * across vanilla {@link AbstractButton} widgets without disturbing {@code ImageButton} or {@code Checkbox}.
 */
@Environment(EnvType.CLIENT)
@Mixin(AbstractButton.class)
public abstract class AbstractButtonMixin {
    @Unique
    private GuiGraphicsExtractor opticume$currentContext;

    @Unique
    private boolean opticume$themedSpriteDrawn;

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void opticume$beginWidgetRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.opticume$currentContext = context;
        this.opticume$themedSpriteDrawn = false;
    }

    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void opticume$endWidgetRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.opticume$currentContext = null;
        this.opticume$themedSpriteDrawn = false;
    }

    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void opticume$renderDesireButtonSprite(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        AbstractButton self = (AbstractButton) (Object) this;
        // Skip SpriteIconButton unless it is a CenteredIcon with a registered custom icon (prevents white-on-white in Light mode).
        if (self instanceof SpriteIconButton) {
            boolean supportedCentered = self instanceof SpriteIconButton.CenteredIcon
                    && self instanceof ISpriteIconButtonAccess access
                    && access.opticume$hasCustomSpriteIcon();
            if (!supportedCentered) {
                return;
            }
        }
        this.opticume$currentContext = context;
        OpticumeButtonStyle.renderVanillaButton(
                context,
                self,
                self.getX(),
                self.getY(),
                self.getWidth(),
                self.getHeight(),
                self.isActive(),
                self.isHoveredOrFocused(),
                self.getAlpha()
        );
        this.opticume$themedSpriteDrawn = true;
        ci.cancel();
    }

    @Inject(method = "extractDefaultLabel", at = @At("HEAD"), cancellable = true)
    private void opticume$renderThemedLabel(ActiveTextCollector collector, CallbackInfo ci) {
        if (!this.opticume$themedSpriteDrawn
                || this.opticume$currentContext == null
                || !OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        AbstractButton self = (AbstractButton) (Object) this;
        if (self instanceof SpriteIconButton) {
            return;
        }
        OpticumeButtonStyle.drawVanillaButtonLabel(
                this.opticume$currentContext,
                self,
                self.getMessage(),
                self.getX(),
                self.getY(),
                self.getWidth(),
                self.getHeight(),
                2,
                self.isActive(),
                self.isHoveredOrFocused(),
                self.getAlpha()
        );
        this.opticume$currentContext = null;
        this.opticume$themedSpriteDrawn = false;
        ci.cancel();
    }
}
