package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Desire-inspired Themes manager page inside ClickGUI:
 * - Left top panel: ClickGUI Style switcher (System / Opticume) + Liquid Glass presets &amp; 2x2 sliders
 * - Left grid: Preset &amp; Custom theme gradient cards with active glow &amp; checkmark
 * - Right panel: Scrollable live element color editor with inline HSB + Alpha picker, Delete, and Create Custom Copy
 */
public final class ThemesPage {
    private static final float STYLE_BOX_H_SYSTEM = 28.0f;
    private static final float STYLE_BOX_H_OPTICUME = 88.0f;
    private static final float STYLE_BOX_GAP = 6.0f;

    private static final class CachedHex {
        int lastArgb;
        String hex;
    }

    private float gridScroll = 0.0f;
    private float gridTargetScroll = 0.0f;
    private float gridMaxScroll = 0.0f;

    private float editorScroll = 0.0f;
    private float editorTargetScroll = 0.0f;
    private float editorMaxScroll = 0.0f;
    private float lastEditorX = 0.0f;
    private float lastEditorW = 0.0f;
    private float lastListY = 0.0f;
    private float lastListBottom = 0.0f;

    private StringBuilder newName = new StringBuilder();
    private boolean typingName = false;
    private String openColorKey = null;
    private int dragMode = 0; // 1=SV, 2=Hue, 3=Alpha
    private float pickerX, pickerY, pickerW, pickerSvH;

    // Liquid Glass slider drag state & cached formatted strings
    private int draggingGlassIdx = -1; // 0=Intensity, 1=Refraction, 2=Fresnel, 3=Blur
    private float glassSliderX = 0.0f;
    private float glassSliderW = 1.0f;
    private final int[] lastGlassBits = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    private final String[] cachedGlassStrs = {"1.00", "0.012", "0.28", "1.00"};
    private final float[] styleSegBoundsBuf = new float[4];

    private final Map<Theme, float[]> cardAnims = new IdentityHashMap<>();
    private final Map<String, CachedHex> hexCache = new HashMap<>();

    public void unfocus() {
        typingName = false;
        dragMode = 0;
        draggingGlassIdx = -1;
    }

    public boolean isTyping() {
        return typingName;
    }

    static void computeStyleSegmentBounds(float sx, float sw, float[] out4) {
        float pad = 6.0f;
        boolean compact = sw < 170.0f;
        float sysW = compact ? 46.0f : 54.0f;
        float optW = compact ? 52.0f : 60.0f;
        float btnGap = compact ? 3.0f : 4.0f;
        float optX = sx + sw - pad - optW;
        float sysX = optX - btnGap - sysW;
        out4[0] = sysX;
        out4[1] = sysW;
        out4[2] = optX;
        out4[3] = optW;
    }

    private String getGlassValueText(int idx, float val) {
        int bits = Float.floatToIntBits(val);
        if (lastGlassBits[idx] != bits || cachedGlassStrs[idx] == null) {
            lastGlassBits[idx] = bits;
            cachedGlassStrs[idx] = String.format(Locale.US, idx == 1 ? "%.3f" : "%.2f", val);
        }
        return cachedGlassStrs[idx];
    }

    private String getElementHex(String key, int argb) {
        int rgb = argb & 0xFFFFFF;
        CachedHex entry = hexCache.get(key);
        if (entry == null) {
            entry = new CachedHex();
            entry.lastArgb = rgb;
            entry.hex = String.format(Locale.US, "#%06X", rgb);
            hexCache.put(key, entry);
        } else if (entry.lastArgb != rgb || entry.hex == null) {
            entry.lastArgb = rgb;
            entry.hex = String.format(Locale.US, "#%06X", rgb);
        }
        return entry.hex;
    }

    public void render(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                       int mouseX, int mouseY, float alpha) {
        ThemeManager tm = ThemeManager.getInstance();
        List<Theme> themes = tm.getThemes();
        Theme current = tm.getCurrentTheme();

        float pad = 10.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float ih = h - pad * 2.0f;

        float editorW = Math.min(205.0f, Math.max(165.0f, iw * 0.42f));
        float gridGap = 10.0f;
        float gridW = iw - editorW - gridGap;

        boolean opticume = SystemTheme.isOpticumeStyle();
        float styleBoxH = opticume ? STYLE_BOX_H_OPTICUME : STYLE_BOX_H_SYSTEM;
        float styleBoxW = Math.max(80.0f, gridW - 6.0f);
        renderStyleAndGlassControls(context, tm, ix, iy, styleBoxW, styleBoxH, opticume, mouseX, mouseY, alpha);

        float gridY = iy + styleBoxH + STYLE_BOX_GAP;
        float availAfterStyle = Math.max(40.0f, ih - styleBoxH - STYLE_BOX_GAP);
        int deletedCount = tm.getDeletedPresetCount();
        float restoreH = 22.0f;
        float restoreGap = 6.0f;
        float gridH = deletedCount > 0 ? Math.max(34.0f, availAfterStyle - restoreH - restoreGap) : availAfterStyle;

        renderThemeGrid(context, dt, themes, current, ix, gridY, gridW, gridH, mouseX, mouseY, alpha);
        if (deletedCount > 0) {
            float ry = gridY + gridH + restoreGap;
            float rw = gridW - 6.0f;
            boolean rHov = isInside(mouseX, mouseY, ix, ry, rw, restoreH);
            int btnBg = rHov ? SystemTheme.elevated() : SystemTheme.surface();
            int acc = tm.getAccentColor(0);
            Render2DHelper.drawRoundedRectFloat(context, ix, ry, rw, restoreH, 6.0f,
                    SystemTheme.fade(btnBg, alpha * 0.94f));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, rw, restoreH, 6.0f, 1.0f,
                    ColorUtils.withAlphaFactor(rHov ? acc : SystemTheme.border(), alpha));
            String restoreLabel = "Restore built-in themes (" + deletedCount + ")";
            Render2DHelper.drawCenteredText(context, restoreLabel, ix + rw * 0.5f, ry + 7.0f,
                    SystemTheme.fade(rHov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha), false);
        }
        renderThemeEditor(context, dt, tm, current, ix + gridW + gridGap, iy, editorW, ih, mouseX, mouseY, alpha);
    }

    private void renderStyleAndGlassControls(GuiGraphicsExtractor context, ThemeManager tm,
                                             float sx, float sy, float sw, float sh,
                                             boolean opticume, int mouseX, int mouseY, float alpha) {
        Render2DHelper.drawRoundedRectFloat(context, sx, sy, sw, sh, 7.0f,
                SystemTheme.fade(SystemTheme.bg(), alpha * (opticume ? 0.80f : 0.94f)));
        Render2DHelper.drawRoundedOutlineFloat(context, sx, sy, sw, sh, 7.0f, 0.9f,
                SystemTheme.fade(SystemTheme.border(), alpha));

        float pad = 6.0f;
        float rowY = sy + 4.0f;
        float rowH = 20.0f;
        int accent = tm.getAccentColor(0);

        computeStyleSegmentBounds(sx, sw, styleSegBoundsBuf);
        float sysX = styleSegBoundsBuf[0];
        float sysW = styleSegBoundsBuf[1];
        float optX = styleSegBoundsBuf[2];
        float optW = styleSegBoundsBuf[3];
        boolean compact = sw < 170.0f;
        float labelScale = compact ? 0.68f : 0.75f;
        float segTextScale = compact ? 0.63f : 0.69f;

        float styleTextW = Render2DHelper.getTextWidth("Style", labelScale);
        if (sysX >= sx + pad + styleTextW + 4.0f) {
            Render2DHelper.drawScaledText(context, "Style", sx + pad, rowY + (compact ? 7.0f : 6.5f),
                    SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);
        }

        drawStyleSegment(context, sysX, rowY + 1.0f, sysW, rowH - 2.0f, "System", !opticume,
                SystemTheme.primary(), segTextScale, mouseX, mouseY, alpha);
        drawStyleSegment(context, optX, rowY + 1.0f, optW, rowH - 2.0f, "Opticume", opticume,
                accent, segTextScale, mouseX, mouseY, alpha);

        if (!opticume) {
            return;
        }

        // Row 2: Glass Preset Chips (Frosted / Crystal / Clear)
        float presetY = rowY + rowH + 4.0f;
        float presetH = 16.0f;
        float innerW = sw - pad * 2.0f;
        float chipGap = 4.0f;
        float chipW = (innerW - chipGap * 2.0f) / 3.0f;

        drawPresetChip(context, sx + pad, presetY, chipW, presetH, "Frosted",
                isGlassPresetNear(1.10f, 0.012f, 0.28f, 1.15f), accent, mouseX, mouseY, alpha);
        drawPresetChip(context, sx + pad + chipW + chipGap, presetY, chipW, presetH, "Crystal",
                isGlassPresetNear(1.25f, 0.024f, 0.55f, 0.85f), accent, mouseX, mouseY, alpha);
        drawPresetChip(context, sx + pad + (chipW + chipGap) * 2.0f, presetY, chipW, presetH, "Clear",
                isGlassPresetNear(0.65f, 0.005f, 0.14f, 0.45f), accent, mouseX, mouseY, alpha);

        // Row 3-4: 2x2 Liquid Glass sliders
        float gridTop = presetY + presetH + 4.0f;
        float colGap = 8.0f;
        float cellW = (innerW - colGap) * 0.5f;
        float cellH = 18.0f;
        float rowGap = 3.0f;

        float gInt = SystemTheme.getGlassIntensity();
        float gRef = SystemTheme.getGlassRefraction();
        float gFre = SystemTheme.getGlassFresnel();
        float gBlu = SystemTheme.getGlassBlur();

        drawGlassSlider(context, sx + pad, gridTop, cellW, cellH,
                "Intensity", gInt, 0.0f, 1.5f, getGlassValueText(0, gInt), accent, mouseX, mouseY, alpha);
        drawGlassSlider(context, sx + pad + cellW + colGap, gridTop, cellW, cellH,
                "Refraction", gRef, 0.0f, 0.04f, getGlassValueText(1, gRef), accent, mouseX, mouseY, alpha);
        drawGlassSlider(context, sx + pad, gridTop + cellH + rowGap, cellW, cellH,
                "Fresnel", gFre, 0.0f, 1.0f, getGlassValueText(2, gFre), accent, mouseX, mouseY, alpha);
        drawGlassSlider(context, sx + pad + cellW + colGap, gridTop + cellH + rowGap, cellW, cellH,
                "Blur", gBlu, 0.0f, 1.5f, getGlassValueText(3, gBlu), accent, mouseX, mouseY, alpha);
    }

    private static void drawStyleSegment(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                         String label, boolean active, int accent, float textScale,
                                         int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        int bg = active ? accent : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        int outline = active ? accent : SystemTheme.border();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.5f,
                ColorUtils.withAlphaFactor(bg, alpha * (active ? 0.92f : 0.96f)));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.5f, 0.9f,
                ColorUtils.withAlphaFactor(outline, alpha));
        int textCol = active ? computeContrastText(accent) : SystemTheme.foreground();
        float tw = Render2DHelper.getTextWidth(label, textScale);
        Render2DHelper.drawScaledText(context, label, x + (w - tw) * 0.5f, y + 5.5f,
                ColorUtils.withAlphaFactor(textCol, alpha), textScale, false);
    }

    private static void drawPresetChip(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                       String label, boolean active, int accent, int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        int bg = active ? ColorUtils.withAlpha(accent, 42) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        int border = active ? accent : SystemTheme.border();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, ColorUtils.withAlphaFactor(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.85f, ColorUtils.withAlphaFactor(border, alpha));
        int col = active ? accent : (hov ? SystemTheme.foreground() : SystemTheme.mutedFg());
        float tw = Render2DHelper.getTextWidth(label, 0.66f);
        Render2DHelper.drawScaledText(context, label, x + (w - tw) * 0.5f, y + 4.5f,
                ColorUtils.withAlphaFactor(col, alpha), 0.66f, false);
    }

    private static void drawGlassSlider(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                        String label, float val, float min, float max, String valText,
                                        int accent, int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        Render2DHelper.drawScaledText(context, label, x, y + 1.0f,
                SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha), 0.64f, false);
        float vw = Render2DHelper.getTextWidth(valText, 0.62f);
        Render2DHelper.drawScaledText(context, valText, x + w - vw, y + 1.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.62f, false);

        float trackY = y + 12.0f;
        float trackH = 3.0f;
        float ratio = Mth.clamp((val - min) / Math.max(1e-5f, max - min), 0.0f, 1.0f);
        Render2DHelper.drawRoundedRectFloat(context, x, trackY, w, trackH, 1.5f,
                SystemTheme.fade(SystemTheme.elevated(), alpha));
        float fillW = Math.max(3.0f, w * ratio);
        Render2DHelper.drawRoundedRectFloat(context, x, trackY, fillW, trackH, 1.5f,
                ColorUtils.withAlphaFactor(accent, alpha));
        float knobX = Mth.clamp(x + w * ratio, x + 2.5f, x + w - 2.5f);
        float knobR = hov ? 3.0f : 2.4f;
        float knobCy = trackY + trackH * 0.5f;
        Render2DHelper.drawCircle(context, knobX, knobCy, knobR + 0.8f,
                SystemTheme.fade(SystemTheme.sliderKnobBorder(), alpha));
        Render2DHelper.drawCircle(context, knobX, knobCy, knobR,
                ColorUtils.rgba(255, 255, 255, Math.round(245.0f * alpha)));
    }

    private static boolean isGlassPresetNear(float i, float r, float f, float b) {
        return Math.abs(SystemTheme.getGlassIntensity() - i) < 0.03f
                && Math.abs(SystemTheme.getGlassRefraction() - r) < 0.0015f
                && Math.abs(SystemTheme.getGlassFresnel() - f) < 0.03f
                && Math.abs(SystemTheme.getGlassBlur() - b) < 0.03f;
    }

    private static int computeContrastText(int argb) {
        return SystemTheme.contrastOn(argb);
    }

    private void renderThemeGrid(GuiGraphicsExtractor context, float dt, List<Theme> themes, Theme current,
                                 float gx, float gy, float gw, float gh, int mouseX, int mouseY, float alpha) {
        int cols = gw >= 275.0f ? 3 : 2;
        float gap = 6.5f;
        float sbReserve = 6.0f;
        float availW = gw - sbReserve;
        float tileW = (availW - gap * (cols - 1)) / cols;
        float tileH = 44.0f;

        int rows = (themes.size() + cols - 1) / cols;
        float totalH = rows * (tileH + gap) - gap;
        gridMaxScroll = Math.max(0.0f, totalH - gh);
        gridTargetScroll = SmoothScrollUtil.clampTarget(gridTargetScroll, gridMaxScroll);
        gridScroll = SmoothScrollUtil.step(gridScroll, gridTargetScroll, gridMaxScroll, dt);

        context.enableScissor(Math.round(gx - 2), Math.round(gy - 2), Math.round(gx + availW + 2), Math.round(gy + gh + 2));
        try {
            boolean allowHover = mouseX >= gx && mouseX <= gx + availW && mouseY >= gy && mouseY <= gy + gh;

            for (int i = 0; i < themes.size(); i++) {
                Theme t = themes.get(i);
                float tx = gx + (i % cols) * (tileW + gap);
                float ty = gy + (i / cols) * (tileH + gap) - gridScroll;
                if (ty + tileH < gy || ty > gy + gh) continue;

                boolean active = (t == current);
                boolean hov = allowHover && isInside(mouseX, mouseY, tx, ty, tileW, tileH);
                float[] anim = cardAnims.get(t);
                if (anim == null) {
                    anim = new float[]{0.0f, active ? 1.0f : 0.0f};
                    cardAnims.put(t, anim);
                }
                float rate = 1.0f - (float) Math.exp(-16.0f * dt);
                anim[0] += ((hov ? 1.0f : 0.0f) - anim[0]) * rate;
                anim[1] += ((active ? 1.0f : 0.0f) - anim[1]) * rate;

                float rad = 7.0f;
                int c1 = ColorUtils.withAlpha(t.getPrimaryColor(), 255);
                int c2 = ColorUtils.withAlpha(t.getSecondaryColor(), 255);
                int mid = ColorUtils.interpolateColor(c1, c2, 0.5f);

                Render2DHelper.drawGradientRoundedRectFloat(context, tx, ty, tileW, tileH, rad,
                        ColorUtils.withAlphaFactor(c1, alpha),
                        ColorUtils.withAlphaFactor(mid, alpha),
                        ColorUtils.withAlphaFactor(c2, alpha),
                        ColorUtils.withAlphaFactor(mid, alpha));
                Render2DHelper.drawGradientRoundedRectFloat(context, tx, ty, tileW, tileH, rad,
                        ColorUtils.rgba(8, 9, 14, Math.round(25 * alpha)),
                        ColorUtils.rgba(8, 9, 14, Math.round(180 * alpha)),
                        ColorUtils.rgba(8, 9, 14, Math.round(180 * alpha)),
                        ColorUtils.rgba(8, 9, 14, Math.round(25 * alpha)));

                if (anim[0] > 0.01f) {
                    Render2DHelper.drawRoundedRectFloat(context, tx, ty, tileW, tileH, rad,
                            ColorUtils.rgba(255, 255, 255, Math.round(26 * anim[0] * alpha)));
                }

                if (anim[1] > 0.01f) {
                    Render2DHelper.drawRoundedOutlineFloat(context, tx, ty, tileW, tileH, rad, 1.35f,
                            ColorUtils.rgba(255, 255, 255, Math.round(230 * anim[1] * alpha)));
                    float bs = 11.0f;
                    float bx = tx + tileW - bs - 5.0f;
                    float by = ty + 5.0f;
                    Render2DHelper.drawRoundedRectFloat(context, bx, by, bs, bs, bs * 0.5f,
                            ColorUtils.rgba(255, 255, 255, Math.round(235 * anim[1] * alpha)));
                    Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_CHECK,
                            bx + 2.2f, by + 2.2f, bs - 4.4f, bs - 4.4f,
                            ColorUtils.rgba(16, 18, 24, Math.round(255 * anim[1] * alpha)));
                }

                String badge = t.isPreset() ? "Preset" : "Custom";
                Render2DHelper.drawScaledText(context, badge, tx + 6.0f, ty + 5.0f,
                        ColorUtils.rgba(255, 255, 255, Math.round(180 * alpha)), 0.60f, false);
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(t.getName(), 0.78f, tileW - 12.0f),
                        tx + 6.0f, ty + tileH - 13.0f,
                        ColorUtils.rgba(255, 255, 255, Math.round(248 * alpha)), 0.78f, false);
            }
        } finally {
            context.disableScissor();
        }

        if (gridMaxScroll > 1.0f) {
            float trackH = gh;
            float thumbH = Math.max(20.0f, trackH * (gh / totalH));
            float thumbY = gy + (gridScroll / gridMaxScroll) * (trackH - thumbH);
            Render2DHelper.drawRoundedRectFloat(context, gx + gw - 3.0f, thumbY, 2.2f, thumbH, 1.1f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    private void renderThemeEditor(GuiGraphicsExtractor context, float dt, ThemeManager tm, Theme current,
                                   float ex, float ey, float ew, float eh, int mouseX, int mouseY, float alpha) {
        Render2DHelper.drawRoundedRectFloat(context, ex, ey, ew, eh, 8.0f,
                SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, ex, ey, ew, eh, 8.0f, 1.0f,
                SystemTheme.fade(SystemTheme.border(), alpha));

        float pad = 9.0f;
        float ix = ex + pad;
        float iw = ew - pad * 2.0f;
        boolean preset = current.isPreset();

        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(current.getName(), 0.92f, iw - 20.0f),
                ix, ey + 9.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.92f, false);
        Render2DHelper.drawScaledText(context, preset ? "Built-in · copy to edit colors" : "Custom theme",
                ix, ey + 20.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.66f, false);

        if (tm.getThemes().size() > 1) {
            float tx = ix + iw - 14.0f;
            float ty = ey + 9.0f;
            boolean thov = isInside(mouseX, mouseY, tx - 3, ty - 3, 18, 18);
            Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_TRASH, tx, ty, 11.0f, 11.0f,
                    SystemTheme.fade(thov ? SystemTheme.DANGER : SystemTheme.mutedFg(), alpha));
        }

        // Dual-accent gradient bar
        int p1 = ColorUtils.withAlpha(current.getPrimaryColor(), 255);
        int p2 = ColorUtils.withAlpha(current.getSecondaryColor(), 255);
        Render2DHelper.drawGradientRoundedRectFloat(context, ix, ey + 32.0f, iw, 4.5f, 2.25f,
                ColorUtils.withAlphaFactor(p1, alpha),
                ColorUtils.withAlphaFactor(p1, alpha),
                ColorUtils.withAlphaFactor(p2, alpha),
                ColorUtils.withAlphaFactor(p2, alpha));

        // Bottom bar: [Theme name..] [Create], and clipboard bar above it: [Copy Code] [Paste Code]
        float barH = 20.0f;
        float barY = ey + eh - pad - barH;
        float clipBarH = 19.0f;
        float clipBarY = barY - 4.0f - clipBarH;
        float btnW = 50.0f;
        float fieldW = iw - btnW - 5.0f;

        // Element list area with smooth vertical scroll
        float listY = ey + 40.0f;
        float listBottom = clipBarY - 5.0f;
        float listH = Math.max(16.0f, listBottom - listY);
        float rowH = 18.0f;
        float rowGap = 3.5f;

        Map<String, Integer> elements = current.getElements();
        float totalListH = Math.max(0.0f, elements.size() * (rowH + rowGap) - rowGap);
        if (!preset && openColorKey != null && elements.containsKey(openColorKey)) {
            totalListH += 72.0f;
        }
        editorMaxScroll = Math.max(0.0f, totalListH - listH);
        editorTargetScroll = SmoothScrollUtil.clampTarget(editorTargetScroll, editorMaxScroll);
        editorScroll = SmoothScrollUtil.step(editorScroll, editorTargetScroll, editorMaxScroll, dt);

        lastEditorX = ex;
        lastEditorW = ew;
        lastListY = listY;
        lastListBottom = listBottom;

        float rowW = editorMaxScroll > 1.0f ? iw - 5.0f : iw;

        context.enableScissor(Math.round(ix - 2), Math.round(listY - 1), Math.round(ix + iw + 2), Math.round(listBottom));
        try {
            float ry = listY - editorScroll;
            float rowAlpha = alpha * (preset ? 0.55f : 1.0f);

            for (Map.Entry<String, Integer> entry : elements.entrySet()) {
                String key = entry.getKey();
                int col = entry.getValue();
                boolean hov = !preset && isInside(mouseX, mouseY, ix, ry, rowW, rowH)
                        && mouseY >= listY && mouseY < listBottom;
                boolean isOpen = !preset && key.equals(openColorKey);

                if (ry + rowH >= listY - 2.0f && ry <= listBottom + 2.0f) {
                    int rowBg = hov || isOpen ? SystemTheme.elevated() : SystemTheme.surface();
                    Render2DHelper.drawRoundedRectFloat(context, ix, ry, rowW, rowH, 5.0f, SystemTheme.fade(rowBg, alpha));
                    if (isOpen) {
                        Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, rowW, rowH, 5.0f, 1.0f,
                                ColorUtils.withAlphaFactor(tm.getAccentColor(0), alpha));
                    }
                    Render2DHelper.drawScaledText(context, key, ix + 7.0f, ry + 6.0f,
                            SystemTheme.fade(SystemTheme.foreground(), rowAlpha), 0.72f, false);

                    float swSize = 11.0f;
                    float swX = ix + rowW - 6.0f - swSize;
                    float swY = ry + (rowH - swSize) * 0.5f;
                    String hex = getElementHex(key, col);
                    float hexW = Render2DHelper.getTextWidth(hex, 0.65f);
                    Render2DHelper.drawScaledText(context, hex, swX - hexW - 5.0f, ry + 6.5f,
                            SystemTheme.fade(SystemTheme.mutedFg(), rowAlpha), 0.65f, false);
                    Render2DHelper.drawRoundedRectFloat(context, swX, swY, swSize, swSize, 3.0f,
                            ColorUtils.withAlpha(col, Math.round(255 * rowAlpha)));
                    Render2DHelper.drawRoundedOutlineFloat(context, swX, swY, swSize, swSize, 3.0f, 0.8f,
                            ColorUtils.rgba(255, 255, 255, Math.round(48 * rowAlpha)));
                }

                ry += rowH + rowGap;

                if (isOpen) {
                    ry = renderInlineElementPicker(context, tm, current, key, col, ix, ry, rowW, alpha);
                    ry += 4.0f;
                }
            }
        } finally {
            context.disableScissor();
        }

        if (editorMaxScroll > 1.0f) {
            float viewFrac = listH / (listH + editorMaxScroll);
            float thumbH = Math.max(16.0f, listH * viewFrac);
            float thumbY = listY + (editorScroll / editorMaxScroll) * (listH - thumbH);
            Render2DHelper.drawRoundedRectFloat(context, ix + iw - 2.5f, thumbY, 2.0f, thumbH, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }

        // Clipboard Copy / Paste Code row
        float clipBtnW = (iw - 5.0f) * 0.5f;
        float pasteBtnX = ix + clipBtnW + 5.0f;
        boolean copyHov = isInside(mouseX, mouseY, ix, clipBarY, clipBtnW, clipBarH);
        boolean pasteHov = isInside(mouseX, mouseY, pasteBtnX, clipBarY, clipBtnW, clipBarH);

        Render2DHelper.drawRoundedRectFloat(context, ix, clipBarY, clipBtnW, clipBarH, 5.0f,
                SystemTheme.fade(copyHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, clipBarY, clipBtnW, clipBarH, 5.0f, 0.9f,
                SystemTheme.fade(copyHov ? tm.getAccentColor(0) : SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Copy Code",
                ix + (clipBtnW - Render2DHelper.getTextWidth("Copy Code", 0.70f)) * 0.5f,
                clipBarY + 6.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);

        Render2DHelper.drawRoundedRectFloat(context, pasteBtnX, clipBarY, clipBtnW, clipBarH, 5.0f,
                SystemTheme.fade(pasteHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, pasteBtnX, clipBarY, clipBtnW, clipBarH, 5.0f, 0.9f,
                SystemTheme.fade(pasteHov ? tm.getAccentColor(0) : SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Paste Code",
                pasteBtnX + (clipBtnW - Render2DHelper.getTextWidth("Paste Code", 0.70f)) * 0.5f,
                clipBarY + 6.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);

        // Bottom Create Theme Bar
        Render2DHelper.drawRoundedRectFloat(context, ix, barY, fieldW, barH, 5.5f,
                SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, barY, fieldW, barH, 5.5f, 1.0f,
                SystemTheme.fade(typingName ? tm.getAccentColor(0) : SystemTheme.border(), alpha));
        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_PENCIL, ix + 6.0f, barY + 6.0f, 10.0f, 10.0f,
                SystemTheme.fade(typingName ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha));

        String shown = newName.toString();
        float tx = ix + 19.0f;
        float maxTextW = fieldW - 24.0f;
        while (!shown.isEmpty() && Render2DHelper.getTextWidth(shown, 0.72f) > maxTextW) {
            shown = shown.substring(1);
        }
        if (shown.isEmpty() && !typingName) {
            Render2DHelper.drawScaledText(context, "Theme name..", tx, barY + 7.5f,
                    SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.75f), 0.72f, false);
        } else {
            Render2DHelper.drawScaledText(context, shown, tx, barY + 7.5f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.72f, false);
            if (typingName && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                float cx = tx + Render2DHelper.getTextWidth(shown, 0.72f) + 1.0f;
                Render2DHelper.drawRect(context, cx, barY + 5.5f, 1.0f, 11.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha));
            }
        }

        float createX = ix + iw - btnW;
        boolean cHov = isInside(mouseX, mouseY, createX, barY, btnW, barH);
        int acc = tm.getAccentColor(0);
        Render2DHelper.drawRoundedRectFloat(context, createX, barY, btnW, barH, 5.5f,
                ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(acc, 0xFFFFFFFF, cHov ? 0.22f : 0.0f), alpha));
        Render2DHelper.drawCenteredText(context, "Create", createX + btnW * 0.5f, barY + 7.0f,
                ColorUtils.rgba(14, 16, 22, Math.round(255 * alpha)), false);
    }

    private float renderInlineElementPicker(GuiGraphicsExtractor context, ThemeManager tm, Theme theme, String key, int col,
                                            float px, float py, float pw, float alpha) {
        TextureAssets.ensureInitialized();
        float[] hsb = ColorUtils.rgbToHsb(col);
        float hue = hsb[0];
        float sat = hsb[1];
        float bri = hsb[2];
        int aByte = Math.round(255 * alpha);
        int curAlpha = (col >>> 24) & 0xFF;

        float svH = 44.0f;
        float barH = 8.0f;
        int pureHue = ColorUtils.hsbToRgb(hue, 1.0f, 1.0f, aByte);
        int pickedOpaque = ColorUtils.hsbToRgb(hue, sat, bri, aByte);
        int whiteAlpha = ColorUtils.rgba(255, 255, 255, aByte);

        this.pickerX = px;
        this.pickerY = py;
        this.pickerW = pw;
        this.pickerSvH = svH;

        Render2DHelper.drawRect(context, px, py, pw, svH, pureHue);
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_SV_SAT_GRAD, px, py, pw, svH,
                1.0f, 1.5f, 256, 1, 258, 4, whiteAlpha);
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_SV_VAL_GRAD, px, py, pw, svH,
                1.5f, 1.0f, 1, 256, 4, 258, whiteAlpha);
        Render2DHelper.drawRoundedOutlineFloat(context, px, py, pw, svH, 3.0f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        float kx = Mth.clamp(px + sat * pw, px + 3.5f, px + pw - 3.5f);
        float ky = Mth.clamp(py + (1.0f - bri) * svH, py + 3.5f, py + svH - 3.5f);
        Render2DHelper.drawCircle(context, kx, ky, 3.6f, whiteAlpha);
        Render2DHelper.drawCircle(context, kx, ky, 2.1f, pickedOpaque);

        float hueY = py + svH + 4.0f;
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_HUE_STRIP, px, hueY, pw, barH,
                1.0f, 1.5f, 256, 1, 258, 4, whiteAlpha);
        float hkx = Mth.clamp(px + hue * pw, px + 3.5f, px + pw - 3.5f);
        Render2DHelper.drawCircle(context, hkx, hueY + barH * 0.5f, 3.6f, whiteAlpha);

        float alphaY = hueY + barH + 4.0f;
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_ALPHA_CHECKER, px, alphaY, pw, barH,
                0.0f, 0.0f, Math.min(128, Math.round(pw)), Math.round(barH), 128, 16, whiteAlpha);
        Render2DHelper.drawTextureRegion(context, TextureAssets.COLOR_ALPHA_GRAD, px, alphaY, pw, barH,
                1.0f, 1.5f, 256, 1, 258, 4, pickedOpaque);
        float akx = Mth.clamp(px + (curAlpha / 255.0f) * pw, px + 3.5f, px + pw - 3.5f);
        Render2DHelper.drawCircle(context, akx, alphaY + barH * 0.5f, 3.6f, whiteAlpha);

        return alphaY + barH;
    }

    public boolean mouseClicked(double mx, double my, int button, float x, float y, float w, float h, ClickGuiScreen host) {
        if (button != 0) return false;
        ThemeManager tm = ThemeManager.getInstance();
        List<Theme> themes = tm.getThemes();
        Theme current = tm.getCurrentTheme();

        float pad = 10.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = w - pad * 2.0f;
        float ih = h - pad * 2.0f;
        float editorW = Math.min(205.0f, Math.max(165.0f, iw * 0.42f));
        float gridGap = 10.0f;
        float gridW = iw - editorW - gridGap;

        boolean opticume = SystemTheme.isOpticumeStyle();
        float styleBoxH = opticume ? STYLE_BOX_H_OPTICUME : STYLE_BOX_H_SYSTEM;
        float styleBoxW = Math.max(80.0f, gridW - 6.0f);

        if (isInside(mx, my, ix, iy, styleBoxW, styleBoxH)) {
            typingName = false;
            if (handleStylePanelClick(mx, my, ix, iy, styleBoxW, opticume, host)) {
                return true;
            }
        }

        float gridY = iy + styleBoxH + STYLE_BOX_GAP;
        float availAfterStyle = Math.max(40.0f, ih - styleBoxH - STYLE_BOX_GAP);
        int deletedCount = tm.getDeletedPresetCount();
        float restoreH = 22.0f;
        float restoreGap = 6.0f;
        float gridH = deletedCount > 0 ? Math.max(34.0f, availAfterStyle - restoreH - restoreGap) : availAfterStyle;

        if (deletedCount > 0 && isInside(mx, my, ix, gridY + gridH + restoreGap, gridW - 6.0f, restoreH)) {
            int restored = tm.restoreBuiltinPresets();
            openColorKey = null;
            editorScroll = 0.0f;
            editorTargetScroll = 0.0f;
            host.showToast(restored > 0 ? ("Restored built-in themes: " + restored) : "All built-in themes already present");
            return true;
        }

        if (isInside(mx, my, ix, gridY, gridW, gridH)) {
            typingName = false;
            int cols = gridW >= 275.0f ? 3 : 2;
            float gap = 6.5f;
            float availW = gridW - 6.0f;
            float tileW = (availW - gap * (cols - 1)) / cols;
            float tileH = 44.0f;
            for (int i = 0; i < themes.size(); i++) {
                float tx = ix + (i % cols) * (tileW + gap);
                float ty = gridY + (i / cols) * (tileH + gap) - gridScroll;
                if (isInside(mx, my, tx, ty, tileW, tileH)) {
                    Theme chosen = themes.get(i);
                    tm.setCurrentTheme(chosen);
                    openColorKey = null;
                    editorScroll = 0.0f;
                    editorTargetScroll = 0.0f;
                    host.showToast("Theme: " + chosen.getName());
                    return true;
                }
            }
            return true;
        }

        float ex = ix + gridW + gridGap;
        if (!isInside(mx, my, ex, iy, editorW, ih)) return false;

        float ePad = 9.0f;
        float eix = ex + ePad;
        float eiw = editorW - ePad * 2.0f;
        boolean preset = current.isPreset();

        if (themes.size() > 1 && isInside(mx, my, eix + eiw - 17.0f, iy + 6.0f, 18.0f, 18.0f)) {
            String deleted = current.getName();
            if (tm.deleteTheme(current)) {
                cardAnims.remove(current);
                openColorKey = null;
                editorScroll = 0.0f;
                editorTargetScroll = 0.0f;
                host.showToast("Deleted: " + deleted);
            } else {
                host.showToast("Cannot delete the last theme");
            }
            return true;
        }

        float barH = 20.0f;
        float barY = iy + ih - ePad - barH;
        float clipBarH = 19.0f;
        float clipBarY = barY - 4.0f - clipBarH;
        float btnW = 50.0f;
        float fieldW = eiw - btnW - 5.0f;

        if (isInside(mx, my, eix, barY, fieldW, barH)) {
            typingName = true;
            return true;
        }
        typingName = false;

        if (isInside(mx, my, eix + eiw - btnW, barY, btnW, barH)) {
            createTheme(host);
            return true;
        }

        float clipBtnW = (eiw - 5.0f) * 0.5f;
        float pasteBtnX = eix + clipBtnW + 5.0f;
        if (isInside(mx, my, eix, clipBarY, clipBtnW, clipBarH)) {
            String code = tm.exportThemeCode(current);
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(code);
            }
            host.showToast("Copied theme code");
            return true;
        }
        if (isInside(mx, my, pasteBtnX, clipBarY, clipBtnW, clipBarH)) {
            Minecraft mc = Minecraft.getInstance();
            String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
            try {
                Theme imported = tm.importThemeCode(clip);
                openColorKey = null;
                editorScroll = 0.0f;
                editorTargetScroll = 0.0f;
                gridTargetScroll = Float.MAX_VALUE;
                host.showToast("Imported theme: " + imported.getName());
            } catch (IllegalArgumentException e) {
                host.showToast("Theme import error: " + e.getMessage());
            }
            return true;
        }

        float listY = iy + 40.0f;
        float listBottom = clipBarY - 5.0f;

        // Check active inline picker drag inside visible scissor area
        if (!preset && openColorKey != null && my >= listY && my < listBottom) {
            float hueY = pickerY + pickerSvH + 4.0f;
            float alphaY = hueY + 8.0f + 4.0f;
            if (isInside(mx, my, pickerX, pickerY, pickerW, pickerSvH)) {
                dragMode = 1;
                updateDrag(mx, my);
                return true;
            }
            if (isInside(mx, my, pickerX, hueY - 2.0f, pickerW, 12.0f)) {
                dragMode = 2;
                updateDrag(mx, my);
                return true;
            }
            if (isInside(mx, my, pickerX, alphaY - 2.0f, pickerW, 12.0f)) {
                dragMode = 3;
                updateDrag(mx, my);
                return true;
            }
        }

        float ry = listY - editorScroll;
        float rowH = 18.0f;
        float rowGap = 3.5f;
        float rowW = editorMaxScroll > 1.0f ? eiw - 5.0f : eiw;
        for (Map.Entry<String, Integer> entry : current.getElements().entrySet()) {
            String key = entry.getKey();
            if (isInside(mx, my, eix, ry, rowW, rowH) && my >= listY && my < listBottom) {
                if (preset) {
                    host.showToast("Create a custom copy to edit colors");
                } else {
                    openColorKey = key.equals(openColorKey) ? null : key;
                }
                return true;
            }
            ry += rowH + rowGap;
            if (!preset && key.equals(openColorKey)) {
                ry += 44.0f + 4.0f + 8.0f + 4.0f + 8.0f + 4.0f;
            }
        }
        return true;
    }

    private boolean handleStylePanelClick(double mx, double my, float sx, float sy, float sw,
                                          boolean opticume, ClickGuiScreen host) {
        float pad = 6.0f;
        float rowY = sy + 4.0f;
        float rowH = 20.0f;
        computeStyleSegmentBounds(sx, sw, styleSegBoundsBuf);
        float sysX = styleSegBoundsBuf[0];
        float sysW = styleSegBoundsBuf[1];
        float optX = styleSegBoundsBuf[2];
        float optW = styleSegBoundsBuf[3];

        if (isInside(mx, my, sysX, rowY + 1.0f, sysW, rowH - 2.0f)) {
            SystemTheme.setStyle(ClickGuiStyle.SYSTEM);
            host.showToast("Style: System");
            return true;
        }
        if (isInside(mx, my, optX, rowY + 1.0f, optW, rowH - 2.0f)) {
            SystemTheme.setStyle(ClickGuiStyle.OPTICUME);
            host.showToast("Style: Opticume");
            return true;
        }

        if (!opticume) {
            return false;
        }

        float presetY = rowY + rowH + 4.0f;
        float presetH = 16.0f;
        float innerW = sw - pad * 2.0f;
        float chipGap = 4.0f;
        float chipW = (innerW - chipGap * 2.0f) / 3.0f;
        if (isInside(mx, my, sx + pad, presetY, chipW, presetH)) {
            SystemTheme.applyGlassPreset(1.10f, 0.012f, 0.28f, 1.15f);
            host.showToast("Glass: Frosted");
            return true;
        }
        if (isInside(mx, my, sx + pad + chipW + chipGap, presetY, chipW, presetH)) {
            SystemTheme.applyGlassPreset(1.25f, 0.024f, 0.55f, 0.85f);
            host.showToast("Glass: Crystal");
            return true;
        }
        if (isInside(mx, my, sx + pad + (chipW + chipGap) * 2.0f, presetY, chipW, presetH)) {
            SystemTheme.applyGlassPreset(0.65f, 0.005f, 0.14f, 0.45f);
            host.showToast("Glass: Clear");
            return true;
        }

        float gridTop = presetY + presetH + 4.0f;
        float colGap = 8.0f;
        float cellW = (innerW - colGap) * 0.5f;
        float cellH = 18.0f;
        float rowGap = 3.0f;
        float leftX = sx + pad;
        float rightColX = sx + pad + cellW + colGap;

        if (isInside(mx, my, leftX, gridTop, cellW, cellH)) {
            startGlassSliderDrag(0, leftX, cellW, mx);
            return true;
        }
        if (isInside(mx, my, rightColX, gridTop, cellW, cellH)) {
            startGlassSliderDrag(1, rightColX, cellW, mx);
            return true;
        }
        if (isInside(mx, my, leftX, gridTop + cellH + rowGap, cellW, cellH)) {
            startGlassSliderDrag(2, leftX, cellW, mx);
            return true;
        }
        if (isInside(mx, my, rightColX, gridTop + cellH + rowGap, cellW, cellH)) {
            startGlassSliderDrag(3, rightColX, cellW, mx);
            return true;
        }
        return false;
    }

    private void startGlassSliderDrag(int idx, float sliderX, float sliderW, double mx) {
        this.draggingGlassIdx = idx;
        this.glassSliderX = sliderX;
        this.glassSliderW = Math.max(1.0f, sliderW);
        updateGlassSliderDrag(mx);
    }

    private void updateGlassSliderDrag(double mx) {
        float t = Mth.clamp((float) ((mx - glassSliderX) / glassSliderW), 0.0f, 1.0f);
        switch (draggingGlassIdx) {
            case 0 -> SystemTheme.setGlassIntensity(t * 1.5f, false);
            case 1 -> SystemTheme.setGlassRefraction(t * 0.04f, false);
            case 2 -> SystemTheme.setGlassFresnel(t * 1.0f, false);
            case 3 -> SystemTheme.setGlassBlur(t * 1.5f, false);
            default -> {
            }
        }
    }

    public boolean mouseDragged(double mx, double my) {
        if (draggingGlassIdx >= 0) {
            updateGlassSliderDrag(mx);
            return true;
        }
        if (dragMode == 0 || openColorKey == null) return false;
        updateDrag(mx, my);
        return true;
    }

    public void mouseReleased() {
        if (draggingGlassIdx >= 0) {
            SystemTheme.saveGlassSettings();
            draggingGlassIdx = -1;
        }
        if (dragMode != 0) {
            Theme current = ThemeManager.getInstance().getCurrentTheme();
            ThemeManager.getInstance().saveCustomTheme(current);
            dragMode = 0;
        }
    }

    private void updateDrag(double mx, double my) {
        ThemeManager tm = ThemeManager.getInstance();
        Theme current = tm.getCurrentTheme();
        if (current.isPreset() || openColorKey == null) return;
        int col = current.getElementColor(openColorKey, 0xFF2DD4BF);
        float[] hsb = ColorUtils.rgbToHsb(col);
        int alphaByte = (col >>> 24) & 0xFF;

        float h = hsb[0];
        float s = hsb[1];
        float b = hsb[2];
        if (dragMode == 1) {
            s = Mth.clamp((float) ((mx - pickerX) / Math.max(1.0f, pickerW)), 0.0f, 1.0f);
            b = 1.0f - Mth.clamp((float) ((my - pickerY) / Math.max(1.0f, pickerSvH)), 0.0f, 1.0f);
        } else if (dragMode == 2) {
            h = Mth.clamp((float) ((mx - pickerX) / Math.max(1.0f, pickerW)), 0.0f, 0.9999f);
        } else if (dragMode == 3) {
            alphaByte = Mth.clamp(Math.round((float) ((mx - pickerX) / Math.max(1.0f, pickerW)) * 255.0f), 15, 255);
        }
        current.setElementColor(openColorKey, ColorUtils.hsbToRgb(h, s, b, alphaByte));
    }

    private void createTheme(ClickGuiScreen host) {
        Theme created = ThemeManager.getInstance().createCustomTheme(newName.toString());
        if (created == null) {
            host.showToast("Reserved theme name: deleted_presets");
            return;
        }
        newName.setLength(0);
        typingName = false;
        openColorKey = null;
        editorScroll = 0.0f;
        editorTargetScroll = 0.0f;
        gridTargetScroll = Float.MAX_VALUE;
        host.showToast("Created: " + created.getName());
    }

    public boolean mouseScrolled(double verticalAmount) {
        gridTargetScroll = SmoothScrollUtil.clampTarget(gridTargetScroll - (float) (verticalAmount * 28.0f), gridMaxScroll);
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double verticalAmount) {
        if (editorMaxScroll > 0.0f && lastEditorW > 0.0f
                && mx >= lastEditorX && mx <= lastEditorX + lastEditorW
                && my >= lastListY && my <= lastListBottom) {
            editorTargetScroll = SmoothScrollUtil.clampTarget(
                    editorTargetScroll - (float) (verticalAmount * 24.0f), editorMaxScroll);
            return true;
        }
        return mouseScrolled(verticalAmount);
    }

    public boolean keyPressed(int key, ClickGuiScreen host) {
        if (!typingName) return false;
        if (key == InputConstants.KEY_BACKSPACE && !newName.isEmpty()) {
            newName.deleteCharAt(newName.length() - 1);
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            createTheme(host);
        } else if (key == InputConstants.KEY_ESCAPE) {
            typingName = false;
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (!typingName || ch == null || ch.isEmpty()) return false;
        char chr = ch.charAt(0);
        if (newName.length() < 20 && (Character.isLetterOrDigit(chr) || chr == '_' || chr == '-' || chr == ' ')) {
            newName.append(chr);
        }
        return true;
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
