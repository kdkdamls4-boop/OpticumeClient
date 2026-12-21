package dev.opticumeclient.mixin;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {
    @Unique
    private float opticume$chatOpenAnim = 0.0f;
    @Unique
    private long opticume$chatLastNs = 0L;
    @Unique
    private float opticume$currentSlideY = 0.0f;
    @Unique
    private boolean opticume$inputPosePushed = false;
    @Unique
    private GuiGraphicsExtractor opticume$inputPushedGraphics = null;
    @Unique
    private final int[] opticume$gradPair = new int[2];

    protected ChatScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void opticume$resetChatOpenAnim(CallbackInfo ci) {
        // Only animate on first open, not on window resize re-init.
        if (this.opticume$chatLastNs == 0L) {
            this.opticume$chatOpenAnim = 0.0f;
            this.opticume$chatLastNs = System.nanoTime();
            this.opticume$currentSlideY = 14.0f;
        }
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void opticume$advanceChatOpenAnim(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        long nowNs = System.nanoTime();
        if (this.opticume$chatOpenAnim < 1.0f) {
            float dt = Math.max(0.0001f, Math.min(0.05f, this.opticume$chatLastNs > 0L ? (nowNs - this.opticume$chatLastNs) * 1.0e-9f : 0.016f));
            this.opticume$chatLastNs = nowNs;
            this.opticume$chatOpenAnim += (1.0f - this.opticume$chatOpenAnim) * (1.0f - (float) Math.exp(-18.0f * dt));
            if (this.opticume$chatOpenAnim > 0.996f) {
                this.opticume$chatOpenAnim = 1.0f;
            }
        } else {
            this.opticume$chatLastNs = nowNs;
        }
        float inv = 1.0f - this.opticume$chatOpenAnim;
        float ease = 1.0f - inv * inv * inv;
        this.opticume$currentSlideY = (1.0f - ease) * 14.0f;
    }

    @Redirect(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V",
                    ordinal = 0
            )
    )
    private void opticume$renderAnimatedChatInputBar(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int color) {
        if (OpticumeButtonStyle.isGlobalMcThemeEnabled()) {
            float bx = x1;
            float by = y1 + this.opticume$currentSlideY;
            float bw = x2 - x1;
            float bh = y2 - y1;
            ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, this.opticume$gradPair);
            int borderCol = ColorUtils.withAlpha(ColorUtils.interpolateColor(this.opticume$gradPair[0], this.opticume$gradPair[1], 0.5f), 145);
            Render2DHelper.drawRoundedRectFloat(graphics, bx, by, bw, bh, 4.0f, 0xCC10131C);
            Render2DHelper.drawRoundedOutlineFloat(graphics, bx, by, bw, bh, 4.0f, 0.8f, borderCol);
        } else {
            int dy = Math.round(this.opticume$currentSlideY);
            graphics.fill(x1, y1 + dy, x2, y2 + dy, color);
        }
    }

    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void opticume$slideChatInputPre(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.opticume$inputPosePushed) {
            if (graphics == this.opticume$inputPushedGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$inputPosePushed = false;
            this.opticume$inputPushedGraphics = null;
        }
        if (graphics != null && this.opticume$currentSlideY > 0.05f) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0f, this.opticume$currentSlideY);
            this.opticume$inputPosePushed = true;
            this.opticume$inputPushedGraphics = graphics;
        }
    }

    // Pop immediately after Screen.extractRenderState so commandSuggestions and chat hover tooltips never shift.
    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
                    shift = At.Shift.AFTER
            )
    )
    private void opticume$slideChatInputPost(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.opticume$inputPosePushed) {
            if (graphics != null && graphics == this.opticume$inputPushedGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$inputPosePushed = false;
            this.opticume$inputPushedGraphics = null;
        }
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void opticume$slideChatInputCleanup(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.opticume$inputPosePushed) {
            if (graphics != null && graphics == this.opticume$inputPushedGraphics) {
                try {
                    graphics.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
            this.opticume$inputPosePushed = false;
            this.opticume$inputPushedGraphics = null;
        }
    }
}
