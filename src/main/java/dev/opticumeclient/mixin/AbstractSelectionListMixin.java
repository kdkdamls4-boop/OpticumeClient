package dev.opticumeclient.mixin;

import dev.opticumeclient.client.hud.HudPanelRenderer;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin extends AbstractContainerWidget {
    protected AbstractSelectionListMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void opticume$extractThemedListBg(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        HudPanelRenderer.beginWidget("SelectionList");
        try {
            HudPanelRenderer.drawSurface(graphics, "SelectionList",
                    this.getX(), this.getY(), this.getWidth(), this.getHeight(),
                    8.0f, 220, 26);
        } finally {
            HudPanelRenderer.endWidget();
        }
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void opticume$hideVanillaListSeparators(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            return;
        }
        ci.cancel();
    }
}
