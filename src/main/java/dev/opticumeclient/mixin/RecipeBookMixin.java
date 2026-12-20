package dev.opticumeclient.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.opticumeclient.client.hud.HudPanelRenderer;
import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Environment(EnvType.CLIENT)
@Mixin(RecipeBookComponent.class)
public abstract class RecipeBookMixin {
    @Redirect(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
            )
    )
    private void opticume$replaceRecipeBookBg(GuiGraphicsExtractor graphics, RenderPipeline pipeline,
                                              Identifier sprite, int x, int y, float u, float v,
                                              int width, int height, int texW, int texH) {
        BetterInventoryModule bi = BetterInventoryModule.getInstance();
        boolean customActive = OpticumeButtonStyle.isGlobalMcThemeEnabled()
                || (bi != null && bi.isEnabled() && bi.isCustomUiEnabled());
        if (!customActive) {
            graphics.blit(pipeline, sprite, x, y, u, v, width, height, texW, texH);
            return;
        }
        TextureAssets.ensureInitialized();
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(pair[0], pair[1], 0.5f), 125);
        HudPanelRenderer.beginWidget("BetterInventory");
        try {
            HudPanelRenderer.drawSurface(graphics, "BetterInventory",
                    x - 2.0f, y - 2.0f, width + 4.0f, height + 4.0f, 8.0f, 232, 42);
            Render2DHelper.drawRoundedOutlineFloat(graphics,
                    x - 2.0f, y - 2.0f, width + 4.0f, height + 4.0f, 8.0f, 0.9f, borderCol);
            Render2DHelper.drawTextureFloat(graphics, TextureAssets.ICON_SEARCH,
                    x + 12.0f, y + 14.0f, 11.0f, 11.0f, HudPanelRenderer.hudMutedColor(0.92f));
        } finally {
            HudPanelRenderer.endWidget();
        }
    }
}
