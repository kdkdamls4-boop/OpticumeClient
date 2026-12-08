package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.setting.ColorSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Inline HSB + Alpha color picker row and drag controller for {@link SystemModuleCard}.
 */
final class CardColorPickerWidget {
    private CardColorPickerWidget() {
    }

    static void renderRow(
            GuiGraphicsExtractor context,
            ColorSetting cs,
            float sx,
            float sy,
            float sw,
            float labelScale,
            int accent,
            float alpha,
            boolean expanded,
            float expandAnim
    ) {
        float swatchW = 20.0f;
        float swatchH = 12.0f;
        float rbwW = 22.0f;
        float thmW = 22.0f;
        float swatchX = sx + sw - swatchW;
        float rbwX = swatchX - rbwW - 3.0f;
        float thmX = rbwX - thmW - 3.0f;
        float topY = sy + 2.0f;

        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(cs.getName(), labelScale, thmX - sx - 6.0f),
                sx, sy + 4.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);

        int thmFill = cs.isThemeSync() ? accent : SystemTheme.elevated();
        int thmTextCol = cs.isThemeSync() ? contrastTextOn(accent) : SystemTheme.mutedFg();
        Render2DHelper.drawRoundedRectFloat(context, thmX, topY, thmW, swatchH, 3.0f,
                ColorUtils.withAlphaFactor(thmFill, alpha));
        if (!cs.isThemeSync()) {
            Render2DHelper.drawRoundedOutlineFloat(context, thmX, topY, thmW, swatchH, 3.0f, 0.8f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
        Render2DHelper.drawScaledText(context, "THM", thmX + (thmW - Render2DHelper.getTextWidth("THM", 0.56f)) * 0.5f,
                topY + 3.0f, ColorUtils.withAlphaFactor(thmTextCol, alpha), 0.56f, false);

        int rbwAccent = ColorUtils.getRainbow(3.5f, 0.80f, 0.96f, 0L);
        int rbwFill = cs.isRainbow() ? rbwAccent : SystemTheme.elevated();
        int rbwTextCol = cs.isRainbow() ? contrastTextOn(rbwAccent) : SystemTheme.mutedFg();
        Render2DHelper.drawRoundedRectFloat(context, rbwX, topY, rbwW, swatchH, 3.0f,
                ColorUtils.withAlphaFactor(rbwFill, alpha));
        if (!cs.isRainbow()) {
            Render2DHelper.drawRoundedOutlineFloat(context, rbwX, topY, rbwW, swatchH, 3.0f, 0.8f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
        Render2DHelper.drawScaledText(context, "RBW", rbwX + (rbwW - Render2DHelper.getTextWidth("RBW", 0.56f)) * 0.5f,
                topY + 3.0f, ColorUtils.withAlphaFactor(rbwTextCol, alpha), 0.56f, false);

        TextureAssets.ensureInitialized();
        int liveColor = cs.getColor();
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_ALPHA_CHECKER, swatchX, topY, swatchW, swatchH,
                0.0f, 0.0f, Math.round(swatchW), Math.round(swatchH), 128, 16,
                ColorUtils.rgba(255, 255, 255, Math.round(255 * alpha)));
        Render2DHelper.drawRect(context, swatchX, topY, swatchW, swatchH, ColorUtils.withAlphaFactor(liveColor, alpha));
        int outlineCol = ColorUtils.interpolateColor(SystemTheme.border(), accent, expanded ? Math.max(0.5f, expandAnim) : expandAnim);
        Render2DHelper.drawRoundedOutlineFloat(context, swatchX, topY, swatchW, swatchH, 3.0f, 0.9f,
                ColorUtils.withAlphaFactor(outlineCol, alpha));

        if (expandAnim > 0.01f) {
            float pickerAlpha = alpha * Mth.clamp(expandAnim, 0.0f, 1.0f);
            float slideY = (1.0f - expandAnim) * -4.0f;
            boolean clip = expandAnim < 0.995f;
            if (clip) {
                int scY1 = Math.round(sy + 18.0f);
                int scY2 = Math.max(scY1, Math.round(sy + 18.0f + 106.0f * expandAnim + 1.0f));
                context.enableScissor(Math.round(sx - 1.0f), scY1, Math.round(sx + sw + 1.0f), scY2);
            }
            try {
                renderInlinePicker(context, cs, sx, sy + 19.0f + slideY, sw, accent, pickerAlpha);
            } finally {
                if (clip) {
                    context.disableScissor();
                }
            }
        }
    }

    private static void renderInlinePicker(GuiGraphicsExtractor context, ColorSetting cs, float px, float py, float pw,
                                           int accent, float alpha) {
        TextureAssets.ensureInitialized();
        float hue = cs.getHue();
        float sat = cs.getSaturation();
        float bri = cs.getBrightness();
        float svH = 56.0f;
        int aByte = Math.round(255 * alpha);
        int whiteAlpha = ColorUtils.rgba(255, 255, 255, aByte);
        int pureHue = ColorUtils.hsbToRgb(hue, 1.0f, 1.0f, aByte);
        int pickedOpaque = ColorUtils.hsbToRgb(hue, sat, bri, aByte);

        Render2DHelper.drawRect(context, px, py, pw, svH, pureHue);
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_SV_SAT_GRAD, px, py, pw, svH,
                1.0f, 1.5f, 256, 1, 258, 4, whiteAlpha);
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_SV_VAL_GRAD, px, py, pw, svH,
                1.5f, 1.0f, 1, 256, 4, 258, whiteAlpha);
        Render2DHelper.drawRoundedOutlineFloat(context, px, py, pw, svH, 3.5f, 0.9f, SystemTheme.fade(SystemTheme.border(), alpha));

        float knobX = Mth.clamp(px + sat * pw, px + 4.0f, px + pw - 4.0f);
        float knobY = Mth.clamp(py + (1.0f - bri) * svH, py + 4.0f, py + svH - 4.0f);
        Render2DHelper.drawCircle(context, knobX, knobY, 4.0f, SystemTheme.fade(0xAA000000, alpha));
        Render2DHelper.drawCircle(context, knobX, knobY, 3.1f, whiteAlpha);
        Render2DHelper.drawCircle(context, knobX, knobY, 1.9f, pickedOpaque);

        float hueY = py + svH + 5.5f;
        float barH = 8.5f;
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_HUE_STRIP, px, hueY, pw, barH,
                1.0f, 1.5f, 256, 1, 258, 4, whiteAlpha);
        float hkX = Mth.clamp(px + hue * pw, px + 4.0f, px + pw - 4.0f);
        float hkY = hueY + barH * 0.5f;
        Render2DHelper.drawCircle(context, hkX, hkY, 3.8f, whiteAlpha);
        Render2DHelper.drawCircle(context, hkX, hkY, 2.1f, pureHue);

        float alphaY = hueY + barH + 5.5f;
        float curA = cs.getAlpha() / 255.0f;
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_ALPHA_CHECKER, px, alphaY, pw, barH,
                0.0f, 0.0f, Math.min(128, Math.round(pw)), Math.round(barH), 128, 16, whiteAlpha);
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_ALPHA_GRAD, px, alphaY, pw, barH,
                1.0f, 1.5f, 256, 1, 258, 4, pickedOpaque);
        float akX = Mth.clamp(px + curA * pw, px + 4.0f, px + pw - 4.0f);
        float akY = alphaY + barH * 0.5f;
        Render2DHelper.drawCircle(context, akX, akY, 3.8f, whiteAlpha);
        Render2DHelper.drawCircle(context, akX, akY, 2.1f, pickedOpaque);

        float infoY = alphaY + barH + 5.0f;
        int liveCol = cs.getColor();
        String hexText = String.format(Locale.US, "#%06X  %d%%", liveCol & 0xFFFFFF, Math.round(curA * 100.0f));
        Render2DHelper.drawScaledText(context, hexText, px + 1.0f, infoY, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.64f, false);

        String modeLabel = cs.isThemeSync() ? "Theme" : (cs.isRainbow() ? "Rainbow" : "Custom");
        int modeCol = cs.isThemeSync() ? accent : (cs.isRainbow() ? ColorUtils.getRainbow(3.5f, 0.80f, 0.96f, 0L) : SystemTheme.mutedFg());
        float mw = Render2DHelper.getTextWidth(modeLabel, 0.64f);
        Render2DHelper.drawScaledText(context, modeLabel, px + pw - mw - 1.0f, infoY, ColorUtils.withAlphaFactor(modeCol, alpha), 0.64f, false);
    }

    static boolean handleClick(SystemModuleCard card, ColorSetting cs, double mx, double my,
                               float sx, float sy, float sw, ClickGuiScreen host) {
        float swatchW = 20.0f;
        float rbwW = 22.0f;
        float thmW = 22.0f;
        float swatchX = sx + sw - swatchW;
        float rbwX = swatchX - rbwW - 3.0f;
        float thmX = rbwX - thmW - 3.0f;
        if (my <= sy + 18.0f) {
            if (mx >= thmX && mx <= thmX + thmW) {
                cs.setThemeSync(!cs.isThemeSync());
                return true;
            }
            if (mx >= rbwX && mx <= rbwX + rbwW) {
                cs.setRainbow(!cs.isRainbow());
                return true;
            }
            card.toggleExpandedColorPicker(cs);
            return true;
        }
        if (card.isColorPickerExpanded(cs) && card.getSubExpandAnim(cs) > 0.5f) {
            float py = sy + 19.0f;
            float svH = 56.0f;
            float hueY = py + svH + 5.5f;
            float alphaY = hueY + 8.5f + 5.5f;
            int mode = 0;
            if (my >= py && my <= py + svH) mode = 1;
            else if (my >= hueY - 2.0f && my <= hueY + 11.0f) mode = 2;
            else if (my >= alphaY - 2.0f && my <= alphaY + 11.0f) mode = 3;
            if (mode != 0) {
                host.startColorDrag(cs, mode, sx, py, sw, svH);
                updateColorDrag(cs, mode, mx, my, sx, py, sw, svH);
                return true;
            }
        }
        return false;
    }

    static void updateColorDrag(ColorSetting cs, int mode, double mx, double my, float px, float py, float pw, float svH) {
        float hue = cs.getHue();
        float sat = cs.getSaturation();
        float bri = cs.getBrightness();
        int alpha = cs.getAlpha();
        if (mode == 1) {
            float newSat = Mth.clamp((float) ((mx - px) / Math.max(1.0f, pw)), 0.0f, 1.0f);
            float newBri = 1.0f - Mth.clamp((float) ((my - py) / Math.max(1.0f, svH)), 0.0f, 1.0f);
            cs.setFromHsb(hue, newSat, newBri, alpha);
        } else if (mode == 2) {
            float newHue = Mth.clamp((float) ((mx - px) / Math.max(1.0f, pw)), 0.0f, 0.9999f);
            cs.setFromHsb(newHue, sat, bri, alpha);
        } else if (mode == 3) {
            int newA = Mth.clamp(Math.round((float) ((mx - px) / Math.max(1.0f, pw)) * 255.0f), 0, 255);
            cs.setFromHsb(hue, sat, bri, newA);
        }
    }

    private static int contrastTextOn(int bgColor) {
        int r = (bgColor >> 16) & 0xFF;
        int g = (bgColor >> 8) & 0xFF;
        int b = bgColor & 0xFF;
        double luma = 0.299 * r + 0.587 * g + 0.114 * b;
        return luma > 150.0 ? 0xFF0A0A0A : 0xFFFFFFFF;
    }
}
