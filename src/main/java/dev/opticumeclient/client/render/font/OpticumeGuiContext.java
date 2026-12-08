package dev.opticumeclient.client.render.font;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

public interface OpticumeGuiContext {
    void opticume$submitElement(GuiElementRenderState state);

    ScreenRectangle opticume$peekScissor();
}
