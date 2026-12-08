package dev.opticumeclient.mixin;

import dev.opticumeclient.client.render.font.OpticumeGuiContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin implements OpticumeGuiContext {
    @Shadow
    @Final
    private GuiRenderState guiRenderState;

    @Unique
    private ScissorStackAccessor opticume$scissorStack;

    @Redirect(
            method = "enableScissor(IIII)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor$ScissorStack;push(Lnet/minecraft/client/gui/navigation/ScreenRectangle;)V"
            )
    )
    private void opticume$captureAndPush(@Coerce Object stack, ScreenRectangle rect) {
        ScissorStackAccessor acc = (ScissorStackAccessor) stack;
        this.opticume$scissorStack = acc;
        acc.opticume$push(rect);
    }

    @Override
    public void opticume$submitElement(GuiElementRenderState state) {
        if (this.guiRenderState != null && state != null) {
            this.guiRenderState.addGuiElement(state);
        }
    }

    @Override
    public ScreenRectangle opticume$peekScissor() {
        return this.opticume$scissorStack != null ? this.opticume$scissorStack.opticume$peek() : null;
    }
}
