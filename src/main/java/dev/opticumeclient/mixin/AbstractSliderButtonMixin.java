package dev.opticumeclient.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies Dark/Light Global UI track, handle, and label styling to vanilla Minecraft sliders.
 */
@Environment(EnvType.CLIENT)
@Mixin(AbstractSliderButton.class)
public abstract class AbstractSliderButtonMixin {
    @Shadow
    protected double value;

    @Unique
    private GuiGraphicsExtractor opticume$sliderContext;

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"))
    private void opticume$beginSliderRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.opticume$sliderContext = context;
    }

    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void opticume$endSliderRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.opticume$sliderContext = null;
    }

    @Redirect(
            method = "extractWidgetRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"
            )
    )
    private void opticume$renderDesireSlider(
            GuiGraphicsExtractor context,
            RenderPipeline pipeline,
            Identifier sprite,
            int x, int y, int width, int height, int color
    ) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            context.blitSprite(pipeline, sprite, x, y, width, height, color);
            return;
        }
        if (sprite != null && sprite.getPath().contains("handle")) {
            return;
        }
        AbstractSliderButton self = (AbstractSliderButton) (Object) this;
        OpticumeButtonStyle.renderVanillaSlider(
                context,
                self,
                self.getX(),
                self.getY(),
                self.getWidth(),
                self.getHeight(),
                this.value,
                self.isActive(),
                self.isHoveredOrFocused(),
                self.getAlpha()
        );
    }

    @Redirect(
            method = "extractWidgetRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/AbstractSliderButton;extractScrollingStringOverContents(Lnet/minecraft/client/gui/ActiveTextCollector;Lnet/minecraft/network/chat/Component;I)V"
            )
    )
    private void opticume$renderThemedSliderLabel(
            AbstractSliderButton instance,
            ActiveTextCollector collector,
            Component message,
            int margin
    ) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled() || this.opticume$sliderContext == null) {
            collector.acceptScrollingWithDefaultCenter(
                    message,
                    instance.getX() + margin,
                    instance.getX() + instance.getWidth() - margin,
                    instance.getY(),
                    instance.getY() + instance.getHeight()
            );
            return;
        }
        OpticumeButtonStyle.drawVanillaSliderLabel(
                this.opticume$sliderContext,
                message,
                instance.getX(),
                instance.getY(),
                instance.getWidth(),
                instance.getHeight(),
                margin,
                instance.isActive(),
                instance.getAlpha()
        );
    }
}
