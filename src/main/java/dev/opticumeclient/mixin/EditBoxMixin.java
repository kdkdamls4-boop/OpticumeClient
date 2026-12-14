package dev.opticumeclient.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies Dark/Light Global UI styling, focus outlines, and readable text colors to vanilla {@link EditBox} fields.
 */
@Environment(EnvType.CLIENT)
@Mixin(EditBox.class)
public abstract class EditBoxMixin {
    @Shadow
    private int textColor;

    @Shadow
    private int textColorUneditable;

    @Shadow
    private boolean textShadow;

    @Unique
    private boolean opticume$savedEditStyle;

    @Unique
    private int opticume$origTextColor;

    @Unique
    private int opticume$origTextColorUneditable;

    @Unique
    private boolean opticume$origTextShadow;

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void opticume$applyEditBoxTextPalette(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        EditBox self = (EditBox) (Object) this;
        if (!self.isVisible() || !self.isBordered() || !OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            this.opticume$savedEditStyle = false;
            return;
        }
        this.opticume$origTextColor = this.textColor;
        this.opticume$origTextColorUneditable = this.textColorUneditable;
        this.opticume$origTextShadow = this.textShadow;
        this.opticume$savedEditStyle = true;

        OpticumeButtonStyle.ButtonPalette pal = OpticumeButtonStyle.getCurrentButtonPalette(self.isActive(), 0);
        this.textShadow = pal.textShadow();
        this.textColor = (this.textColor == EditBox.DEFAULT_TEXT_COLOR)
                ? pal.textIdle()
                : SystemTheme.ensureContrastOn(this.textColor, pal.bgIdle());
        this.textColorUneditable = pal.textMuted();
    }

    @Redirect(
            method = "extractWidgetRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
            )
    )
    private void opticume$renderThemedEditBox(
            GuiGraphicsExtractor context,
            RenderPipeline pipeline,
            Identifier sprite,
            int x, int y, int width, int height
    ) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            context.blitSprite(pipeline, sprite, x, y, width, height);
            return;
        }
        EditBox self = (EditBox) (Object) this;
        OpticumeButtonStyle.renderVanillaEditBox(
                context,
                self,
                self.getX(),
                self.getY(),
                self.getWidth(),
                self.getHeight(),
                self.isActive(),
                self.isFocused(),
                self.isHovered(),
                self.getAlpha()
        );
    }

    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void opticume$restoreEditBoxTextPalette(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.opticume$savedEditStyle) {
            this.textColor = this.opticume$origTextColor;
            this.textColorUneditable = this.opticume$origTextColorUneditable;
            this.textShadow = this.opticume$origTextShadow;
            this.opticume$savedEditStyle = false;
        }
    }
}
