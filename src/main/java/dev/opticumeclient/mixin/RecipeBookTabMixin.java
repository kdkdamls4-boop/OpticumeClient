package dev.opticumeclient.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.recipebook.RecipeBookTabButton;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Environment(EnvType.CLIENT)
@Mixin(RecipeBookTabButton.class)
public abstract class RecipeBookTabMixin {
    @Unique
    private final int[] opticume$gradPair = new int[2];

    @Redirect(
            method = "extractContents",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
            )
    )
    private void opticume$replaceRecipeBookTab(GuiGraphicsExtractor graphics, RenderPipeline pipeline,
                                               Identifier sprite, int x, int y, int width, int height) {
        BetterInventoryModule bi = BetterInventoryModule.getInstance();
        boolean customActive = OpticumeButtonStyle.isGlobalMcThemeEnabled()
                || (bi != null && bi.isEnabled() && bi.isCustomUiEnabled());
        if (!customActive) {
            graphics.blitSprite(pipeline, sprite, x, y, width, height);
            return;
        }
        boolean selected = sprite != null && sprite.getPath().endsWith("_selected");
        boolean dark = OpticumeButtonStyle.resolveEffectiveDarkMode();
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, this.opticume$gradPair);
        int fill = selected
                ? ColorUtils.withAlpha(this.opticume$gradPair[0], dark ? 155 : 120)
                : (dark ? ColorUtils.rgba(20, 22, 30, 185) : ColorUtils.rgba(245, 247, 252, 200));
        int border = selected
                ? ColorUtils.withAlpha(this.opticume$gradPair[1], 215)
                : (dark ? ColorUtils.rgba(255, 255, 255, 42) : ColorUtils.rgba(25, 30, 42, 48));
        Render2DHelper.drawRoundedRectFloat(graphics, x + 1.0f, y + 1.0f, width - 2.0f, height - 2.0f, 5.5f, fill);
        Render2DHelper.drawRoundedOutlineFloat(graphics, x + 1.0f, y + 1.0f, width - 2.0f, height - 2.0f, 5.5f,
                selected ? 1.0f : 0.75f, border);
    }
}
