package dev.opticumeclient.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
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
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(RecipeBookComponent.class)
public abstract class RecipeBookMixin {
    @Shadow
    private int getXOrigin() {
        throw new AssertionError();
    }

    @Shadow
    private int getYOrigin() {
        throw new AssertionError();
    }

    @Shadow
    public abstract boolean isVisible();

    @Unique
    private boolean opticume$wasVisible = false;
    @Unique
    private float opticume$bookOpenAnim = 1.0f;
    @Unique
    private long opticume$bookLastNs = 0L;
    @Unique
    private boolean opticume$bookPosePushed = false;
    @Unique
    private GuiGraphicsExtractor opticume$bookPushedGraphics = null;
    @Unique
    private final int[] opticume$gradPair = new int[2];

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void opticume$animateRecipeBookOpen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.opticume$bookPosePushed) {
            if (graphics == this.opticume$bookPushedGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$bookPosePushed = false;
            this.opticume$bookPushedGraphics = null;
        }
        BetterInventoryModule bi = BetterInventoryModule.getInstance();
        boolean customActive = OpticumeButtonStyle.isGlobalMcThemeEnabled()
                || (bi != null && bi.isEnabled() && bi.isCustomUiEnabled());
        if (!customActive || !this.isVisible()) {
            this.opticume$wasVisible = false;
            this.opticume$bookOpenAnim = 0.0f;
            return;
        }
        long nowNs = System.nanoTime();
        if (!this.opticume$wasVisible) {
            this.opticume$wasVisible = true;
            this.opticume$bookOpenAnim = 0.0f;
            this.opticume$bookLastNs = nowNs;
        } else if (this.opticume$bookOpenAnim < 1.0f) {
            float dt = Math.max(0.0001f, Math.min(0.05f, this.opticume$bookLastNs > 0L ? (nowNs - this.opticume$bookLastNs) * 1.0e-9f : 0.016f));
            this.opticume$bookLastNs = nowNs;
            this.opticume$bookOpenAnim += (1.0f - this.opticume$bookOpenAnim) * (1.0f - (float) Math.exp(-16.0f * dt));
            if (this.opticume$bookOpenAnim > 0.996f) {
                this.opticume$bookOpenAnim = 1.0f;
            }
        } else {
            this.opticume$bookLastNs = nowNs;
        }
        if (graphics != null && this.opticume$bookOpenAnim < 0.996f) {
            float zoom = BetterInventoryModule.computeBetterTabZoom(this.opticume$bookOpenAnim);
            float inv = 1.0f - this.opticume$bookOpenAnim;
            float ease = 1.0f - inv * inv * inv;
            float slideX = (1.0f - ease) * 10.0f;
            float cx = this.getXOrigin() + 147.0f * 0.5f;
            float cy = this.getYOrigin() + 166.0f * 0.5f;
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx + slideX, cy);
            graphics.pose().scale(zoom, zoom);
            graphics.pose().translate(-cx, -cy);
            this.opticume$bookPosePushed = true;
            this.opticume$bookPushedGraphics = graphics;
        }
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void opticume$animateRecipeBookClose(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.opticume$bookPosePushed) {
            if (graphics != null && graphics == this.opticume$bookPushedGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$bookPosePushed = false;
            this.opticume$bookPushedGraphics = null;
        }
    }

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
        if (!customActive || sprite == null || !sprite.getPath().contains("recipe_book")) {
            graphics.blit(pipeline, sprite, x, y, u, v, width, height, texW, texH);
            return;
        }
        TextureAssets.ensureInitialized();
        // RecipeBookPage renders white page counters ("1/5"); always use dark obsidian glass for WCAG contrast.
        float bx = x - 2.0f;
        float by = y - 2.0f;
        float bw = width + 4.0f;
        float bh = height + 4.0f;
        float r = 8.0f;
        InterfaceModule iface = InterfaceModule.getInstance();
        boolean glass = (iface == null || iface.isEffectiveLiquidGlass("BetterInventory"))
                && AdaptiveVisualsController.getInstance().isLiquidGlassAllowed();
        if (glass) {
            KawaseBlurRenderer.requestWorldBlur(iface != null ? iface.getBlurPasses() : 3,
                    iface != null ? iface.getBlurOffset() : 2.0f);
            Render2DHelper.drawBlurredRoundedRect(graphics, bx, by, bw, bh, r, 0x5510131C, 1.0f);
        }
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, this.opticume$gradPair);
        int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(this.opticume$gradPair[0], this.opticume$gradPair[1], 0.5f), 125);
        Render2DHelper.drawGlow(graphics, bx, by + 1.5f, bw, bh, 5.5f, 0x55000000);
        Render2DHelper.drawRoundedRectFloat(graphics, bx, by, bw, bh, r, 0xCC10131C);
        Render2DHelper.drawRoundedOutlineFloat(graphics, bx, by, bw, bh, r, 0.9f, borderCol);
        Render2DHelper.drawTextureFloat(graphics, TextureAssets.ICON_SEARCH,
                x + 12.0f, y + 14.0f, 11.0f, 11.0f, 0xDCE2E8F0);
    }
}
