package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.HexColorParser;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.font.FontPreferences;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Mth;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Upgraded Themes manager page inside ClickGUI:
 * - Top bar: Light/Dark tone tabs, Auto-theme status & Auto-Switch toggle, System/Opticume style, Glass ▾ popover, HUD Preview toggle
 * - Left column: Collapsible live HUD Preview widget + tone-filtered theme grid + restore/reset bar
 * - Right column: Non-destructive preset & custom editor with [Colors | Shimmer], Single Color, clickable HEX fields, Auto Inactive text, ★ Auto & ↺ Reset
 */
public final class ThemesPage {
    private static final float TOP_BAR_H = 24.0f;
    private static final float TOP_BAR_GAP = 6.0f;
    private static final float POPOVER_W = 216.0f;
    private static final float POPOVER_H = 100.0f;

    private static final class CachedHex {
        int lastArgb;
        String hex;
    }

    private Theme.ThemeTone selectedToneTab = SystemTheme.isDark() ? Theme.ThemeTone.DARK : Theme.ThemeTone.LIGHT;
    private int editorTab = 0; // 0 = Colors, 1 = Shimmer, 2 = Font

    private final ThemeHudPreviewWidget hudPreview = new ThemeHudPreviewWidget();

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

    private final StringBuilder newName = new StringBuilder();
    private boolean typingName = false;

    private String openColorKey = null;
    private int dragMode = 0; // 1=SV, 2=Hue, 3=Alpha
    private float pickerX, pickerY, pickerW, pickerSvH;

    // Inline HEX editor state
    private String editingHexKey = null;
    private String hexBuffer = "";
    private int hexOriginalArgb = 0;
    private boolean hexSelectAll = false;

    // Shimmer speed slider drag
    private boolean draggingShimmerSpeed = false;
    private float shimmerSliderX = 0.0f;
    private float shimmerSliderW = 1.0f;

    // Font scale slider drag
    private boolean draggingFontScale = false;
    private float fontSliderX = 0.0f;
    private float fontSliderW = 1.0f;

    // Floating Glass popover state
    private boolean glassPopoverOpen = false;
    private float glassPopoverAnim = 0.0f;
    private long lastGlassPopoverNs = 0L;
    private float glassBtnX, glassBtnY, glassBtnW, glassBtnH;
    private float popX, popY;
    private int draggingGlassIdx = -1; // 0=Intensity, 1=Refraction, 2=Fresnel, 3=Blur
    private float glassSliderX = 0.0f;
    private float glassSliderW = 1.0f;
    private final int[] lastGlassBits = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    private final String[] cachedGlassStrs = {"1.00", "0.012", "0.28", "1.00"};

    private final Map<Theme, float[]> cardAnims = new IdentityHashMap<>();
    private final Map<String, CachedHex> hexCache = new HashMap<>();

    // Cached top-bar bounds
    private final TopBarLayout topLayout = new TopBarLayout();

    private static final class TopBarLayout {
        float lightX, lightW;
        float darkX, darkW;
        float autoSwX, autoSwW;
        float sysX, sysW;
        float optX, optW;
        float glassX, glassW;
        float prevX, prevW;
        float barY, barH;
    }

    public void syncToneTabToSystem() {
        this.selectedToneTab = SystemTheme.isDark() ? Theme.ThemeTone.DARK : Theme.ThemeTone.LIGHT;
    }

    public void unfocus() {
        typingName = false;
        commitOrCancelHex(false);
        dragMode = 0;
        draggingGlassIdx = -1;
        draggingShimmerSpeed = false;
        draggingFontScale = false;
        glassPopoverOpen = false;
        glassPopoverAnim = 0.0f;
        lastGlassPopoverNs = 0L;
    }

    public boolean isTyping() {
        return editorTab == 0 && (typingName || editingHexKey != null);
    }

    public boolean hasOpenOverlay() {
        return glassPopoverOpen && SystemTheme.isOpticumeStyle();
    }

    public boolean hasVisibleOverlay() {
        return (glassPopoverOpen || glassPopoverAnim > 0.005f) && SystemTheme.isOpticumeStyle();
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
        int a = (argb >>> 24) & 0xFF;
        CachedHex entry = hexCache.get(key);
        if (entry == null || entry.lastArgb != argb || entry.hex == null) {
            if (entry == null) {
                entry = new CachedHex();
                hexCache.put(key, entry);
            }
            entry.lastArgb = argb;
            entry.hex = HexColorParser.formatHex(argb, a < 255);
        }
        return entry.hex;
    }

    private void computeTopBarLayout(float ix, float iy, float iw) {
        TopBarLayout l = this.topLayout;
        l.barY = iy + 2.0f;
        l.barH = TOP_BAR_H - 4.0f;
        boolean compact = iw < 440.0f;
        boolean opticume = SystemTheme.isOpticumeStyle();
        float gap = compact ? 3.0f : 4.0f;

        l.lightW = compact ? 34.0f : 40.0f;
        l.darkW = compact ? 32.0f : 38.0f;
        l.autoSwW = compact ? 36.0f : 58.0f;

        l.lightX = ix + 4.0f;
        l.darkX = l.lightX + l.lightW + 2.0f;
        l.autoSwX = l.darkX + l.darkW + gap * 2.0f;

        l.prevW = compact ? 42.0f : 50.0f;
        l.glassW = opticume ? (compact ? 34.0f : 40.0f) : 0.0f;
        l.optW = compact ? 46.0f : 52.0f;
        l.sysW = compact ? 38.0f : 44.0f;

        float rx = ix + iw - 4.0f;
        rx -= l.prevW;
        l.prevX = rx;
        if (opticume) {
            rx -= gap + l.glassW;
            l.glassX = rx;
        } else {
            l.glassX = -1000.0f;
        }
        rx -= (opticume ? gap : gap * 2.0f) + l.optW;
        l.optX = rx;
        rx -= 2.0f + l.sysW;
        l.sysX = rx;

        this.glassBtnX = l.glassX;
        this.glassBtnY = l.barY;
        this.glassBtnW = l.glassW;
        this.glassBtnH = l.barH;
    }

    public void render(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                       int mouseX, int mouseY, float alpha) {
        ThemeManager tm = ThemeManager.getInstance();
        Theme current = tm.getCurrentTheme();

        float pad = 8.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = Math.max(180.0f, w - pad * 2.0f);
        float ih = Math.max(120.0f, h - pad * 2.0f);

        renderTopControlsBar(context, tm, ix, iy, iw, mouseX, mouseY, alpha);

        float bodyY = iy + TOP_BAR_H + TOP_BAR_GAP;
        float bodyH = Math.max(60.0f, ih - TOP_BAR_H - TOP_BAR_GAP);

        float editorW = Math.min(220.0f, Math.max(168.0f, iw * 0.43f));
        float colGap = 8.0f;
        float leftW = Math.max(120.0f, iw - editorW - colGap);

        // Left column: collapsible HUD Preview + Tone-filtered grid + Restore/Reset bar
        float previewH = hudPreview.getHeight(bodyH);
        float previewGap = previewH > 0.0f ? 6.0f : 0.0f;
        if (previewH > 0.0f) {
            hudPreview.render(context, ix, bodyY, leftW - 4.0f, previewH, mouseX, mouseY, alpha);
        }

        float gridY = bodyY + previewH + previewGap;
        float availGridH = Math.max(36.0f, bodyH - previewH - previewGap);

        int deletedCount = tm.getDeletedPresetCount();
        int modifiedCount = tm.getModifiedPresetCount();
        boolean showBottomStrip = deletedCount > 0 || modifiedCount > 0;
        float stripH = 20.0f;
        float stripGap = 5.0f;
        float gridH = showBottomStrip ? Math.max(30.0f, availGridH - stripH - stripGap) : availGridH;

        List<Theme> filteredThemes = tm.getThemesByTone(selectedToneTab);
        String autoNameForTab = tm.getAutoThemeName(selectedToneTab);
        renderThemeGrid(context, dt, filteredThemes, current, autoNameForTab, ix, gridY, leftW, gridH, mouseX, mouseY, alpha);

        if (showBottomStrip) {
            renderGridBottomStrip(context, tm, ix, gridY + gridH + stripGap, leftW - 4.0f, stripH,
                    deletedCount, modifiedCount, mouseX, mouseY, alpha);
        }

        renderThemeEditor(context, dt, tm, current, ix + leftW + colGap, bodyY, editorW, bodyH, mouseX, mouseY, alpha);
    }

    private void renderTopControlsBar(GuiGraphicsExtractor context, ThemeManager tm,
                                      float ix, float iy, float iw,
                                      int mouseX, int mouseY, float alpha) {
        boolean opticume = SystemTheme.isOpticumeStyle();
        Render2DHelper.drawRoundedRectFloat(context, ix, iy, iw, TOP_BAR_H, 6.5f,
                SystemTheme.fade(SystemTheme.bg(), alpha * (opticume ? 0.82f : 0.94f)));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, iy, iw, TOP_BAR_H, 6.5f, 0.9f,
                SystemTheme.fade(SystemTheme.border(), alpha));

        computeTopBarLayout(ix, iy, iw);
        TopBarLayout l = this.topLayout;
        int accent = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
        boolean compact = iw < 440.0f;
        float ts = compact ? 0.61f : 0.66f;

        drawToneTab(context, l.lightX, l.barY, l.lightW, l.barH, "Light",
                selectedToneTab == Theme.ThemeTone.LIGHT, accent, ts, mouseX, mouseY, alpha);
        drawToneTab(context, l.darkX, l.barY, l.darkW, l.barH, "Dark",
                selectedToneTab == Theme.ThemeTone.DARK, accent, ts, mouseX, mouseY, alpha);

        boolean autoSw = tm.isAutoSwitchOnModeChange();
        boolean asHov = isInside(mouseX, mouseY, l.autoSwX, l.barY, l.autoSwW, l.barH);
        int asBg = autoSw ? ColorUtils.withAlpha(accent, 42) : (asHov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, l.autoSwX, l.barY, l.autoSwW, l.barH, 4.5f,
                ColorUtils.withAlphaFactor(asBg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, l.autoSwX, l.barY, l.autoSwW, l.barH, 4.5f, 0.85f,
                ColorUtils.withAlphaFactor(autoSw ? accent : SystemTheme.border(), alpha));
        String asLbl = compact ? (autoSw ? "AS:ON" : "AS:OFF") : "Auto-Switch";
        int asText = autoSw
                ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                : SystemTheme.mutedFg();
        Render2DHelper.drawScaledText(context, asLbl,
                l.autoSwX + (l.autoSwW - Render2DHelper.getTextWidth(asLbl, ts - 0.03f)) * 0.5f, l.barY + 6.5f,
                SystemTheme.fade(asText, alpha), ts - 0.03f, false);

        drawStyleSegment(context, l.sysX, l.barY, l.sysW, l.barH, "System", !opticume,
                SystemTheme.primary(), ts, mouseX, mouseY, alpha);
        drawStyleSegment(context, l.optX, l.barY, l.optW, l.barH, "Opticume", opticume,
                accent, ts, mouseX, mouseY, alpha);

        if (!opticume) {
            glassPopoverOpen = false;
        } else {
            boolean gHov = isInside(mouseX, mouseY, l.glassX, l.barY, l.glassW, l.barH);
            boolean gAct = glassPopoverOpen;
            int gBg = gAct ? ColorUtils.withAlpha(accent, 48) : (gHov ? SystemTheme.elevated() : SystemTheme.surface());
            Render2DHelper.drawRoundedRectFloat(context, l.glassX, l.barY, l.glassW, l.barH, 4.5f,
                    ColorUtils.withAlphaFactor(gBg, alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, l.glassX, l.barY, l.glassW, l.barH, 4.5f, 0.85f,
                    ColorUtils.withAlphaFactor(gAct ? accent : SystemTheme.border(), alpha));
            String gLbl = "Glass";
            int gText = gAct
                    ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                    : SystemTheme.foreground();
            Render2DHelper.drawScaledText(context, gLbl,
                    l.glassX + (l.glassW - Render2DHelper.getTextWidth(gLbl, ts - 0.02f)) * 0.5f, l.barY + 6.5f,
                    SystemTheme.fade(gText, alpha),
                    ts - 0.02f, false);
        }

        boolean pVis = hudPreview.isVisible();
        boolean pHov = isInside(mouseX, mouseY, l.prevX, l.barY, l.prevW, l.barH);
        int pBg = pVis ? ColorUtils.withAlpha(accent, 42) : (pHov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, l.prevX, l.barY, l.prevW, l.barH, 4.5f,
                ColorUtils.withAlphaFactor(pBg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, l.prevX, l.barY, l.prevW, l.barH, 4.5f, 0.85f,
                ColorUtils.withAlphaFactor(pVis ? accent : SystemTheme.border(), alpha));
        String pLbl = "Preview";
        int pText = pVis
                ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                : SystemTheme.mutedFg();
        Render2DHelper.drawScaledText(context, pLbl,
                l.prevX + (l.prevW - Render2DHelper.getTextWidth(pLbl, ts - 0.02f)) * 0.5f, l.barY + 6.5f,
                SystemTheme.fade(pText, alpha), ts - 0.02f, false);
    }

    private static void drawToneTab(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                    String label, boolean active, int accent, float textScale,
                                    int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        int bg = active ? accent : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.5f,
                ColorUtils.withAlphaFactor(bg, alpha * (active ? 0.94f : 0.96f)));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.5f, 0.85f,
                ColorUtils.withAlphaFactor(active ? accent : SystemTheme.border(), alpha));
        int textCol = active ? SystemTheme.contrastOn(accent) : SystemTheme.foreground();
        float tw = Render2DHelper.getTextWidth(label, textScale);
        Render2DHelper.drawScaledText(context, label, x + (w - tw) * 0.5f, y + 6.5f,
                ColorUtils.withAlphaFactor(textCol, alpha), textScale, false);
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
        int textCol = active ? SystemTheme.contrastOn(accent) : SystemTheme.foreground();
        float tw = Render2DHelper.getTextWidth(label, textScale);
        Render2DHelper.drawScaledText(context, label, x + (w - tw) * 0.5f, y + 6.5f,
                ColorUtils.withAlphaFactor(textCol, alpha), textScale, false);
    }

    private static void drawPresetChip(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                       String label, boolean active, int accent, int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        int bg = active ? ColorUtils.withAlpha(accent, 42) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        int border = active ? accent : SystemTheme.border();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, ColorUtils.withAlphaFactor(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.85f, ColorUtils.withAlphaFactor(border, alpha));
        int col = active
                ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                : (hov ? SystemTheme.foreground() : SystemTheme.mutedFg());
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

    private void renderGridBottomStrip(GuiGraphicsExtractor context, ThemeManager tm,
                                       float x, float y, float w, float h,
                                       int deletedCount, int modifiedCount,
                                       int mouseX, int mouseY, float alpha) {
        int acc = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
        if (deletedCount > 0 && modifiedCount > 0) {
            float halfW = (w - 5.0f) * 0.5f;
            drawStripBtn(context, x, y, halfW, h, "Restore (" + deletedCount + ")", acc, mouseX, mouseY, alpha);
            drawStripBtn(context, x + halfW + 5.0f, y, halfW, h, "Reset edits (" + modifiedCount + ")", SystemTheme.WARNING, mouseX, mouseY, alpha);
        } else if (deletedCount > 0) {
            drawStripBtn(context, x, y, w, h, "Restore built-in themes (" + deletedCount + ")", acc, mouseX, mouseY, alpha);
        } else {
            drawStripBtn(context, x, y, w, h, "Reset all modified presets (" + modifiedCount + ")", SystemTheme.WARNING, mouseX, mouseY, alpha);
        }
    }

    private static void drawStripBtn(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                     String label, int highlight, int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 5.5f,
                SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.surface(), alpha * 0.94f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 5.5f, 0.9f,
                ColorUtils.withAlphaFactor(hov ? highlight : SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, Render2DHelper.trimToWidth(label, 0.72f, w - 10.0f),
                x + w * 0.5f, y + 6.0f,
                SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha), false);
    }

    private void renderThemeGrid(GuiGraphicsExtractor context, float dt, List<Theme> themes, Theme current,
                                 String autoNameForTab, float gx, float gy, float gw, float gh,
                                 int mouseX, int mouseY, float alpha) {
        int cols = gw >= 275.0f ? 3 : 2;
        float gap = 6.0f;
        float sbReserve = 6.0f;
        float availW = gw - sbReserve;
        float tileW = (availW - gap * (cols - 1)) / cols;
        float tileH = 42.0f;

        int rows = (themes.size() + cols - 1) / cols;
        float totalH = Math.max(0.0f, rows * (tileH + gap) - gap);
        gridMaxScroll = Math.max(0.0f, totalH - gh);
        gridTargetScroll = SmoothScrollUtil.clampTarget(gridTargetScroll, gridMaxScroll);
        gridScroll = SmoothScrollUtil.step(gridScroll, gridTargetScroll, gridMaxScroll, dt);

        context.enableScissor(Math.round(gx - 2), Math.round(gy - 2), Math.round(gx + availW + 2), Math.round(gy + gh + 2));
        try {
            if (themes.isEmpty()) {
                Render2DHelper.drawCenteredText(context, "No " + selectedToneTab.name().toLowerCase(Locale.ROOT) + " themes",
                        gx + availW * 0.5f, gy + gh * 0.45f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);
                return;
            }
            boolean allowHover = mouseX >= gx && mouseX <= gx + availW && mouseY >= gy && mouseY <= gy + gh;

            for (int i = 0; i < themes.size(); i++) {
                Theme t = themes.get(i);
                float tx = gx + (i % cols) * (tileW + gap);
                float ty = gy + (i / cols) * (tileH + gap) - gridScroll;
                if (ty + tileH < gy || ty > gy + gh) continue;

                boolean active = (t == current);
                boolean isAuto = t.getName().equalsIgnoreCase(autoNameForTab);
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
                int c2 = t.isSingleColor() ? c1 : ColorUtils.withAlpha(t.getSecondaryColor(), 255);
                int mid = t.isSingleColor()
                        ? ColorUtils.interpolateColor(c1, t.getTone() == Theme.ThemeTone.LIGHT ? 0xFFF1F5F9 : 0xFF090A10, 0.18f)
                        : ColorUtils.interpolateColor(c1, c2, 0.5f);

                Render2DHelper.drawGradientRoundedRectFloat(context, tx, ty, tileW, tileH, rad,
                        ColorUtils.withAlphaFactor(c1, alpha),
                        ColorUtils.withAlphaFactor(mid, alpha),
                        ColorUtils.withAlphaFactor(c2, alpha),
                        ColorUtils.withAlphaFactor(mid, alpha));

                boolean lightCard = t.getTone() == Theme.ThemeTone.LIGHT;
                int scrimTop = lightCard ? ColorUtils.rgba(255, 255, 255, Math.round(28 * alpha))
                        : ColorUtils.rgba(8, 9, 14, Math.round(25 * alpha));
                int scrimBot = lightCard ? ColorUtils.rgba(248, 250, 252, Math.round(196 * alpha))
                        : ColorUtils.rgba(8, 9, 14, Math.round(182 * alpha));
                Render2DHelper.drawGradientRoundedRectFloat(context, tx, ty, tileW, tileH, rad,
                        scrimTop, scrimBot, scrimBot, scrimTop);

                if (anim[0] > 0.01f) {
                    Render2DHelper.drawRoundedRectFloat(context, tx, ty, tileW, tileH, rad,
                            ColorUtils.rgba(255, 255, 255, Math.round(26 * anim[0] * alpha)));
                }

                if (anim[1] > 0.01f) {
                    int ringCol = lightCard ? SystemTheme.contrastOn(scrimBot) : 0xFFFFFFFF;
                    Render2DHelper.drawRoundedOutlineFloat(context, tx, ty, tileW, tileH, rad, 1.35f,
                            ColorUtils.withAlpha(ringCol, Math.round(230 * anim[1] * alpha)));
                    float bs = 11.0f;
                    float bx = tx + tileW - bs - 5.0f;
                    float by = ty + 5.0f;
                    int badgeBg = ColorUtils.rgba(255, 255, 255, Math.round(235 * anim[1] * alpha));
                    Render2DHelper.drawRoundedRectFloat(context, bx, by, bs, bs, bs * 0.5f, badgeBg);
                    Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_CHECK,
                            bx + 2.2f, by + 2.2f, bs - 4.4f, bs - 4.4f,
                            ColorUtils.withAlpha(SystemTheme.contrastOn(badgeBg), Math.round(255 * anim[1] * alpha)));
                }

                int bottomSurface = ColorUtils.interpolateColor(mid, scrimBot, lightCard ? 0.72f : 0.65f);
                int topSurface = ColorUtils.interpolateColor(c1, scrimTop, 0.20f);
                int nameCol = SystemTheme.wcagContrast(t.getTextColor(), bottomSurface) >= 4.5f
                        ? t.getTextColor()
                        : SystemTheme.contrastOn(bottomSurface);
                int badgeCol = SystemTheme.contrastOn(topSurface);

                String badge = t.isPreset() ? (t.isModifiedPreset() ? "Preset*" : "Preset") : "Custom";
                Render2DHelper.drawScaledText(context, badge, tx + 6.0f, ty + 5.0f,
                        ColorUtils.withAlpha(badgeCol, Math.round(210 * alpha)), 0.58f, false);

                if (isAuto) {
                    float starX = tx + tileW - (anim[1] > 0.01f ? 28.0f : 15.0f);
                    int starBg = ColorUtils.interpolateColor(c2, scrimTop, 0.20f);
                    int starCol = SystemTheme.ensureContrastOn(SystemTheme.FAVORITE_GOLD, starBg);
                    Render2DHelper.drawScaledText(context, "★", starX, ty + 4.5f,
                            ColorUtils.withAlphaFactor(starCol, alpha), 0.70f, false);
                }

                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(t.getName(), 0.76f, tileW - 12.0f),
                        tx + 6.0f, ty + tileH - 13.0f,
                        ColorUtils.withAlpha(nameCol, Math.round(248 * alpha)), 0.76f, false);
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

        float pad = 8.0f;
        float ix = ex + pad;
        float iw = ew - pad * 2.0f;
        boolean preset = current.isPreset();
        boolean modifiedPreset = current.isModifiedPreset();
        int accent = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        // Header action buttons on right: [★ Auto] [↺ Reset] [Trash]
        float rx = ix + iw;
        if (tm.getThemes().size() > 1) {
            rx -= 14.0f;
            boolean thov = isInside(mouseX, mouseY, rx - 2, ey + 7, 16, 16);
            Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_TRASH, rx + 1.5f, ey + 9.0f, 11.0f, 11.0f,
                    SystemTheme.fade(thov ? SystemTheme.DANGER : SystemTheme.mutedFg(), alpha));
            rx -= 4.0f;
        }
        if (modifiedPreset) {
            float rstW = 16.0f;
            rx -= rstW;
            boolean rhov = isInside(mouseX, mouseY, rx, ey + 7.5f, rstW, 14.0f);
            Render2DHelper.drawRoundedRectFloat(context, rx, ey + 7.5f, rstW, 14.0f, 3.5f,
                    SystemTheme.fade(rhov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, rx, ey + 7.5f, rstW, 14.0f, 3.5f, 0.75f,
                    SystemTheme.fade(rhov ? SystemTheme.WARNING : SystemTheme.border(), alpha));
            Render2DHelper.drawCenteredText(context, "R", rx + rstW * 0.5f, ey + 10.5f,
                    SystemTheme.fade(rhov ? SystemTheme.WARNING : SystemTheme.foreground(), alpha), false);
            rx -= 4.0f;
        }
        boolean isAuto = current.getName().equalsIgnoreCase(tm.getAutoThemeName(current.getTone()));
        float autoW = 16.0f;
        rx -= autoW;
        boolean ahov = isInside(mouseX, mouseY, rx, ey + 7.5f, autoW, 14.0f);
        Render2DHelper.drawRoundedRectFloat(context, rx, ey + 7.5f, autoW, 14.0f, 3.5f,
                isAuto ? ColorUtils.withAlpha(SystemTheme.FAVORITE_GOLD, Math.round(40 * alpha))
                        : SystemTheme.fade(ahov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, rx, ey + 7.5f, autoW, 14.0f, 3.5f, 0.75f,
                ColorUtils.withAlphaFactor(isAuto ? SystemTheme.FAVORITE_GOLD : SystemTheme.border(), alpha));
        int favStarCol = SystemTheme.isDark()
                ? SystemTheme.FAVORITE_GOLD
                : SystemTheme.ensureContrastOn(SystemTheme.FAVORITE_GOLD, SystemTheme.surface());
        Render2DHelper.drawCenteredText(context, "★", rx + autoW * 0.5f, ey + 10.5f,
                SystemTheme.fade(isAuto ? favStarCol : (ahov ? SystemTheme.foreground() : SystemTheme.mutedFg()), alpha), false);

        float titleMaxW = Math.max(40.0f, rx - ix - 4.0f);
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(current.getName(), 0.88f, titleMaxW),
                ix, ey + 8.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.88f, false);
        String sub = preset ? (modifiedPreset ? "Built-in · Edited" : "Built-in") : "Custom theme";
        Render2DHelper.drawScaledText(context, sub + " · " + current.getTone().name().toLowerCase(Locale.ROOT),
                ix, ey + 19.5f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.62f, false);

        // Accent bar
        int p1 = ColorUtils.withAlpha(current.getPrimaryColor(), 255);
        int p2 = current.isSingleColor() ? p1 : ColorUtils.withAlpha(current.getSecondaryColor(), 255);
        Render2DHelper.drawGradientRoundedRectFloat(context, ix, ey + 29.5f, iw, 4.0f, 2.0f,
                ColorUtils.withAlphaFactor(p1, alpha),
                ColorUtils.withAlphaFactor(p1, alpha),
                ColorUtils.withAlphaFactor(p2, alpha),
                ColorUtils.withAlphaFactor(p2, alpha));

        // Sub-tabs row: [ Colors | Shimmer | Font ]
        float subRowY = ey + 36.5f;
        float subRowH = 16.0f;
        float tabGap = 3.0f;
        float tabW = Math.max(28.0f, (iw - tabGap * 2.0f) / 3.0f);
        drawEditorSubTab(context, ix, subRowY, tabW, subRowH, "Colors", editorTab == 0, accent, mouseX, mouseY, alpha);
        drawEditorSubTab(context, ix + tabW + tabGap, subRowY, tabW, subRowH, "Shimmer", editorTab == 1, accent, mouseX, mouseY, alpha);
        drawEditorSubTab(context, ix + (tabW + tabGap) * 2.0f, subRowY, tabW, subRowH, "Font", editorTab == 2, accent, mouseX, mouseY, alpha);

        // Bottom bars (shown only on Colors tab so Shimmer and Font get full height)
        boolean showThemeBars = (editorTab == 0);
        float barH = 19.0f;
        float barY = ey + eh - pad - barH;
        float clipBarH = 18.0f;
        float clipBarY = barY - 4.0f - clipBarH;
        float btnW = 48.0f;
        float fieldW = iw - btnW - 5.0f;

        float listY = subRowY + subRowH + 5.0f;
        float listBottom = showThemeBars ? (clipBarY - 5.0f) : (ey + eh - pad);
        float listH = Math.max(16.0f, listBottom - listY);

        lastEditorX = ex;
        lastEditorW = ew;
        lastListY = listY;
        lastListBottom = listBottom;

        if (editorTab == 0) {
            renderColorsTab(context, dt, tm, current, ix, listY, iw, listH, listBottom, mouseX, mouseY, alpha);
        } else if (editorTab == 1) {
            typingName = false;
            renderShimmerTab(context, tm, current, ix, listY, iw, listH, mouseX, mouseY, alpha);
        } else {
            typingName = false;
            renderFontTab(context, tm, ix, listY, iw, listH, listBottom, mouseX, mouseY, alpha);
        }

        if (!showThemeBars) {
            return;
        }

        // Clipboard Copy / Paste Code row
        float clipBtnW = (iw - 5.0f) * 0.5f;
        float pasteBtnX = ix + clipBtnW + 5.0f;
        boolean copyHov = isInside(mouseX, mouseY, ix, clipBarY, clipBtnW, clipBarH);
        boolean pasteHov = isInside(mouseX, mouseY, pasteBtnX, clipBarY, clipBtnW, clipBarH);

        Render2DHelper.drawRoundedRectFloat(context, ix, clipBarY, clipBtnW, clipBarH, 5.0f,
                SystemTheme.fade(copyHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, clipBarY, clipBtnW, clipBarH, 5.0f, 0.9f,
                SystemTheme.fade(copyHov ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Copy Code",
                ix + (clipBtnW - Render2DHelper.getTextWidth("Copy Code", 0.68f)) * 0.5f,
                clipBarY + 5.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.68f, false);

        Render2DHelper.drawRoundedRectFloat(context, pasteBtnX, clipBarY, clipBtnW, clipBarH, 5.0f,
                SystemTheme.fade(pasteHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, pasteBtnX, clipBarY, clipBtnW, clipBarH, 5.0f, 0.9f,
                SystemTheme.fade(pasteHov ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, "Paste Code",
                pasteBtnX + (clipBtnW - Render2DHelper.getTextWidth("Paste Code", 0.68f)) * 0.5f,
                clipBarY + 5.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.68f, false);

        // Bottom Create Theme Bar
        Render2DHelper.drawRoundedRectFloat(context, ix, barY, fieldW, barH, 5.5f,
                SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, barY, fieldW, barH, 5.5f, 1.0f,
                SystemTheme.fade(typingName ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_PENCIL, ix + 5.5f, barY + 5.0f, 9.5f, 9.5f,
                SystemTheme.fade(typingName ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha));

        String shown = newName.toString();
        float tx = ix + 18.0f;
        float maxTextW = fieldW - 22.0f;
        while (!shown.isEmpty() && Render2DHelper.getTextWidth(shown, 0.70f) > maxTextW) {
            shown = shown.substring(1);
        }
        if (shown.isEmpty() && !typingName) {
            Render2DHelper.drawScaledText(context, "Theme name..", tx, barY + 6.5f,
                    SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.78f), 0.70f, false);
        } else {
            Render2DHelper.drawScaledText(context, shown, tx, barY + 6.5f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);
            if (typingName && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                float cx = tx + Render2DHelper.getTextWidth(shown, 0.70f) + 1.0f;
                Render2DHelper.drawRect(context, cx, barY + 4.5f, 1.0f, 10.0f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha));
            }
        }

        float createX = ix + iw - btnW;
        boolean cHov = isInside(mouseX, mouseY, createX, barY, btnW, barH);
        int createFill = ColorUtils.interpolateColor(accent, 0xFFFFFFFF, cHov ? 0.22f : 0.0f);
        Render2DHelper.drawRoundedRectFloat(context, createX, barY, btnW, barH, 5.5f,
                ColorUtils.withAlphaFactor(createFill, alpha));
        Render2DHelper.drawCenteredText(context, "Create", createX + btnW * 0.5f, barY + 6.5f,
                ColorUtils.withAlphaFactor(SystemTheme.contrastOn(createFill), alpha), false);
    }

    private static void drawEditorSubTab(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                         String label, boolean active, int accent,
                                         int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        int bg = active ? ColorUtils.withAlpha(accent, 42) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, ColorUtils.withAlphaFactor(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.8f,
                ColorUtils.withAlphaFactor(active ? accent : SystemTheme.border(), alpha));
        float tw = Render2DHelper.getTextWidth(label, 0.62f);
        int txtCol = active
                ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                : SystemTheme.mutedFg();
        Render2DHelper.drawScaledText(context, label, x + (w - tw) * 0.5f, y + 5.0f,
                SystemTheme.fade(txtCol, alpha), 0.62f, false);
    }

    private void renderColorsTab(GuiGraphicsExtractor context, float dt, ThemeManager tm, Theme current,
                                 float ix, float listY, float iw, float listH, float listBottom,
                                 int mouseX, int mouseY, float alpha) {
        float rowH = 18.0f;
        float rowGap = 3.0f;
        float singleRowH = 17.0f;
        boolean single = current.isSingleColor();
        Map<String, Integer> elements = current.getElements();
        int visibleCount = 0;
        for (String key : elements.keySet()) {
            if (single && Theme.KEY_SECONDARY.equals(key)) continue;
            visibleCount++;
        }

        float totalListH = singleRowH + rowGap + Math.max(0.0f, visibleCount * (rowH + rowGap) - rowGap);
        if (openColorKey != null && elements.containsKey(openColorKey) && !(single && Theme.KEY_SECONDARY.equals(openColorKey))) {
            totalListH += 72.0f;
        }
        editorMaxScroll = Math.max(0.0f, totalListH - listH);
        editorTargetScroll = SmoothScrollUtil.clampTarget(editorTargetScroll, editorMaxScroll);
        editorScroll = SmoothScrollUtil.step(editorScroll, editorTargetScroll, editorMaxScroll, dt);

        float rowW = editorMaxScroll > 1.0f ? iw - 5.0f : iw;
        int accent = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        context.enableScissor(Math.round(ix - 2), Math.round(listY - 1), Math.round(ix + iw + 2), Math.round(listBottom));
        try {
            float ry = listY - editorScroll;
            if (ry + singleRowH >= listY - 2.0f && ry <= listBottom + 2.0f) {
                boolean sHov = isInside(mouseX, mouseY, ix, ry, rowW, singleRowH) && mouseY >= listY && mouseY < listBottom;
                Render2DHelper.drawRoundedRectFloat(context, ix, ry, rowW, singleRowH, 4.5f,
                        single ? ColorUtils.withAlpha(accent, Math.round(38 * alpha))
                                : SystemTheme.fade(sHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
                Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, rowW, singleRowH, 4.5f, 0.8f,
                        ColorUtils.withAlphaFactor(single ? accent : SystemTheme.border(), alpha));
                Render2DHelper.drawScaledText(context, "Single Color Mode", ix + 6.0f, ry + 5.2f,
                        SystemTheme.fade(SystemTheme.foreground(), alpha), 0.64f, false);
                String stTxt = single ? "ON" : "OFF";
                int stCol = single ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface())) : SystemTheme.mutedFg();
                Render2DHelper.drawScaledText(context, stTxt,
                        ix + rowW - 6.0f - Render2DHelper.getTextWidth(stTxt, 0.60f), ry + 5.4f,
                        SystemTheme.fade(stCol, alpha), 0.60f, false);
            }
            ry += singleRowH + rowGap;
            for (Map.Entry<String, Integer> entry : elements.entrySet()) {
                String key = entry.getKey();
                if (single && Theme.KEY_SECONDARY.equals(key)) continue;
                int col = entry.getValue();
                boolean hov = isInside(mouseX, mouseY, ix, ry, rowW, rowH) && mouseY >= listY && mouseY < listBottom;
                boolean isOpen = key.equals(openColorKey);
                boolean isEditingHex = key.equals(editingHexKey);

                if (ry + rowH >= listY - 2.0f && ry <= listBottom + 2.0f) {
                    int rowBg = hov || isOpen || isEditingHex ? SystemTheme.elevated() : SystemTheme.surface();
                    Render2DHelper.drawRoundedRectFloat(context, ix, ry, rowW, rowH, 5.0f, SystemTheme.fade(rowBg, alpha));
                    if (isOpen) {
                        Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, rowW, rowH, 5.0f, 1.0f,
                                ColorUtils.withAlphaFactor(accent, alpha));
                    }

                    String labelText = (Theme.KEY_MUTED.equals(key) && rowW < 176.0f) ? "Inactive" : key;
                    Render2DHelper.drawScaledText(context, labelText, ix + 6.0f, ry + 6.0f,
                            SystemTheme.fade(SystemTheme.foreground(), alpha), 0.68f, false);

                    if (Theme.KEY_MUTED.equals(key)) {
                        float lw = Render2DHelper.getTextWidth(labelText, 0.68f);
                        float autoX = ix + 6.0f + lw + 4.0f;
                        float autoW = 24.0f;
                        boolean am = current.isAutoMuted();
                        boolean amHov = isInside(mouseX, mouseY, autoX, ry + 3.0f, autoW, 12.0f);
                        Render2DHelper.drawRoundedRectFloat(context, autoX, ry + 3.0f, autoW, 12.0f, 3.0f,
                                am ? ColorUtils.withAlpha(accent, Math.round(45 * alpha))
                                        : SystemTheme.fade(amHov ? SystemTheme.bg() : SystemTheme.elevated(), alpha));
                        Render2DHelper.drawRoundedOutlineFloat(context, autoX, ry + 3.0f, autoW, 12.0f, 3.0f, 0.7f,
                                ColorUtils.withAlphaFactor(am ? accent : SystemTheme.border(), alpha));
                        int amText = am
                                ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.elevated()))
                                : SystemTheme.mutedFg();
                        Render2DHelper.drawScaledText(context, "Auto", autoX + 4.0f, ry + 5.5f,
                                SystemTheme.fade(amText, alpha), 0.56f, false);
                    }

                    float swSize = 11.0f;
                    float swX = ix + rowW - 5.5f - swSize;
                    float swY = ry + (rowH - swSize) * 0.5f;

                    String hexText = isEditingHex ? hexBuffer : getElementHex(key, col);
                    float chipW = Math.max(46.0f, Math.min(62.0f, Render2DHelper.getTextWidth(hexText, 0.60f) + 10.0f));
                    float chipX = swX - chipW - 4.0f;
                    float chipY = ry + 2.5f;
                    float chipH = rowH - 5.0f;

                    boolean chipHov = isInside(mouseX, mouseY, chipX, chipY, chipW, chipH) && mouseY >= listY && mouseY < listBottom;
                    boolean validHex = !isEditingHex || HexColorParser.parseHex(hexBuffer, (hexOriginalArgb >>> 24) & 0xFF).isPresent();
                    int chipBorder = isEditingHex
                            ? (validHex ? accent : SystemTheme.WARNING)
                            : (chipHov ? SystemTheme.foreground() : SystemTheme.border());

                    Render2DHelper.drawRoundedRectFloat(context, chipX, chipY, chipW, chipH, 3.0f,
                            SystemTheme.fade(SystemTheme.bg(), alpha * 0.85f));
                    Render2DHelper.drawRoundedOutlineFloat(context, chipX, chipY, chipW, chipH, 3.0f, 0.75f,
                            ColorUtils.withAlphaFactor(chipBorder, alpha));

                    String trimmedHex = hexText;
                    while (!trimmedHex.isEmpty() && Render2DHelper.getTextWidth(trimmedHex, 0.60f) > chipW - 6.0f) {
                        trimmedHex = trimmedHex.substring(1);
                    }
                    Render2DHelper.drawScaledText(context, trimmedHex, chipX + 3.5f, ry + 6.0f,
                            SystemTheme.fade(isEditingHex ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha), 0.60f, false);

                    if (isEditingHex && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                        float caretX = chipX + 3.5f + Render2DHelper.getTextWidth(trimmedHex, 0.60f) + 0.5f;
                        Render2DHelper.drawRect(context, Math.min(chipX + chipW - 2.0f, caretX), chipY + 2.5f, 0.9f, chipH - 5.0f,
                                SystemTheme.fade(SystemTheme.foreground(), alpha));
                    }

                    Render2DHelper.drawRoundedRectFloat(context, swX, swY, swSize, swSize, 3.0f,
                            ColorUtils.withAlpha(col, Math.round(255 * alpha)));
                    Render2DHelper.drawRoundedOutlineFloat(context, swX, swY, swSize, swSize, 3.0f, 0.8f,
                            SystemTheme.fade(SystemTheme.border(), alpha));
                }

                ry += rowH + rowGap;

                if (isOpen) {
                    ry = renderInlineElementPicker(context, current, key, col, ix, ry, rowW, alpha);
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
    }

    private void renderFontTab(GuiGraphicsExtractor context, ThemeManager tm,
                               float ix, float listY, float iw, float listH, float listBottom,
                               int mouseX, int mouseY, float alpha) {
        editorMaxScroll = 0.0f;
        editorScroll = 0.0f;
        editorTargetScroll = 0.0f;
        int accent = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
        int uiAccent = SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface());
        FontPreferences.FontFamily active = FontPreferences.getFamily();

        float cy = listY;
        float cardGap = 2.0f;
        float cardH = Math.min(18.0f, Math.max(13.0f, (listH - 54.0f - cardGap * 4.0f) / 5.0f));
        FontPreferences.FontFamily[] families = FontPreferences.FontFamily.values();
        context.enableScissor(Math.round(ix - 2), Math.round(listY - 1), Math.round(ix + iw + 2), Math.round(listBottom));
        try {
            for (FontPreferences.FontFamily fam : families) {
                boolean sel = fam == active;
                boolean hov = isInside(mouseX, mouseY, ix, cy, iw, cardH) && mouseY >= listY && mouseY < listBottom;
                int bg = sel ? ColorUtils.withAlpha(accent, Math.round(34 * alpha))
                        : SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.surface(), alpha);
                Render2DHelper.drawRoundedRectFloat(context, ix, cy, iw, cardH, 4.0f, bg);
                Render2DHelper.drawRoundedOutlineFloat(context, ix, cy, iw, cardH, 4.0f, sel ? 1.0f : 0.75f,
                        ColorUtils.withAlphaFactor(sel ? accent : SystemTheme.border(), alpha));

                String sample = fam.getDisplayName() + "  ·  Привет 144";
                int txtCol = SystemTheme.fade(sel ? uiAccent : SystemTheme.foreground(), alpha);
                float txtY = cy + (cardH - 7.0f) * 0.5f;
                boolean drewCustom = fam != FontPreferences.FontFamily.VANILLA
                        && OpticumeFonts.drawWithFamily(context, fam, sample, ix + 6.0f, txtY, 6.8f, txtCol, false);
                if (!drewCustom) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.font != null) {
                        var m = context.pose();
                        m.pushMatrix();
                        try {
                            m.translate(ix + 6.0f, txtY + 0.5f);
                            m.scale(0.72f, 0.72f);
                            context.text(mc.font, sample, 0, 0, txtCol, false);
                        } finally {
                            m.popMatrix();
                        }
                    }
                }
                if (sel) {
                    Render2DHelper.drawScaledText(context, "ACTIVE",
                            ix + iw - 6.0f - Render2DHelper.getTextWidth("ACTIVE", 0.48f), cy + (cardH - 5.0f) * 0.5f,
                            SystemTheme.fade(uiAccent, alpha), 0.48f, false);
                }
                cy += cardH + cardGap;
            }

            // Scale slider + 1.0x reset
            cy += 1.0f;
            float slH = 16.5f;
            fontSliderX = ix + 4.0f;
            fontSliderW = Math.max(40.0f, iw - 36.0f);
            float rawScale = FontPreferences.getRawScale();
            Render2DHelper.drawRoundedRectFloat(context, ix, cy, iw, slH, 4.0f, SystemTheme.fade(SystemTheme.surface(), alpha));
            Render2DHelper.drawScaledText(context, String.format(Locale.US, "Scale: %.2fx", rawScale),
                    ix + 6.0f, cy + 2.2f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.54f, false);
            float trackY = cy + 11.2f;
            float norm = Mth.clamp((rawScale - FontPreferences.MIN_SCALE) / (FontPreferences.MAX_SCALE - FontPreferences.MIN_SCALE), 0.0f, 1.0f);
            Render2DHelper.drawRoundedRectFloat(context, fontSliderX, trackY, fontSliderW, 2.8f, 1.4f, SystemTheme.fade(SystemTheme.elevated(), alpha));
            Render2DHelper.drawRoundedRectFloat(context, fontSliderX, trackY, Math.max(4.0f, fontSliderW * norm), 2.8f, 1.4f, ColorUtils.withAlphaFactor(accent, alpha));
            Render2DHelper.drawGlowingDot(context, fontSliderX + fontSliderW * norm, trackY + 1.4f, 2.2f, 4.0f, ColorUtils.withAlphaFactor(accent, alpha));
            float chipW = 24.0f;
            float chipX = ix + iw - chipW - 4.0f;
            boolean cHov = isInside(mouseX, mouseY, chipX, cy + 2.2f, chipW, 11.0f);
            Render2DHelper.drawRoundedRectFloat(context, chipX, cy + 2.2f, chipW, 11.0f, 3.0f,
                    SystemTheme.fade(cHov ? SystemTheme.elevated() : SystemTheme.bg(), alpha));
            Render2DHelper.drawScaledText(context, "1.0x", chipX + 4.5f, cy + 4.6f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.52f, false);
            cy += slH + cardGap;

            // Shadow + Vanilla UI toggles
            float togW = (iw - cardGap) * 0.5f;
            float togH = 14.5f;
            boolean shOn = FontPreferences.isShadowEnabled();
            boolean vnOn = FontPreferences.isApplyToVanillaUi();
            drawFontToggleChip(context, ix, cy, togW, togH, "Shadow", shOn, accent, uiAccent, mouseX, mouseY, alpha);
            drawFontToggleChip(context, ix + togW + cardGap, cy, togW, togH, "Vanilla UI", vnOn, accent, uiAccent, mouseX, mouseY, alpha);
            cy += togH + cardGap;

            // Reset font defaults button
            float rstH = 13.5f;
            boolean rHov = isInside(mouseX, mouseY, ix, cy, iw, rstH);
            Render2DHelper.drawRoundedRectFloat(context, ix, cy, iw, rstH, 3.5f,
                    SystemTheme.fade(rHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, cy, iw, rstH, 3.5f, 0.75f,
                    SystemTheme.fade(rHov ? accent : SystemTheme.border(), alpha));
            String rTxt = "Reset Font";
            Render2DHelper.drawScaledText(context, rTxt,
                    ix + (iw - Render2DHelper.getTextWidth(rTxt, 0.54f)) * 0.5f, cy + 3.8f,
                    SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.54f, false);
        } finally {
            context.disableScissor();
        }
    }

    private void drawFontToggleChip(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                    String label, boolean enabled, int accent, int uiAccent,
                                    int mouseX, int mouseY, float alpha) {
        boolean hov = isInside(mouseX, mouseY, x, y, w, h);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f,
                enabled ? ColorUtils.withAlpha(accent, Math.round(38 * alpha))
                        : SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.75f,
                ColorUtils.withAlphaFactor(enabled ? accent : SystemTheme.border(), alpha));
        String full = label + ": " + (enabled ? "ON" : "OFF");
        Render2DHelper.drawScaledText(context, full,
                x + (w - Render2DHelper.getTextWidth(full, 0.56f)) * 0.5f, y + 4.8f,
                SystemTheme.fade(enabled ? uiAccent : SystemTheme.mutedFg(), alpha), 0.56f, false);
    }

    private void renderShimmerTab(GuiGraphicsExtractor context, ThemeManager tm, Theme current,
                                  float ix, float listY, float iw, float listH,
                                  int mouseX, int mouseY, float alpha) {
        editorMaxScroll = 0.0f;
        editorScroll = 0.0f;
        editorTargetScroll = 0.0f;
        int accent = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        if (current.isSingleColor()) {
            float boxH = Math.min(72.0f, listH);
            Render2DHelper.drawRoundedRectFloat(context, ix, listY + 4.0f, iw, boxH, 6.0f,
                    SystemTheme.fade(SystemTheme.surface(), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, listY + 4.0f, iw, boxH, 6.0f, 0.85f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
            Render2DHelper.drawCenteredText(context,
                    Render2DHelper.trimToWidth("Single Color active — shimmer disabled", 0.68f, iw - 12.0f),
                    ix + iw * 0.5f, listY + 18.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);

            float btnW = Math.min(130.0f, iw - 20.0f);
            float btnX = ix + (iw - btnW) * 0.5f;
            float btnY = listY + 38.0f;
            boolean hov = isInside(mouseX, mouseY, btnX, btnY, btnW, 18.0f);
            Render2DHelper.drawRoundedRectFloat(context, btnX, btnY, btnW, 18.0f, 4.5f,
                    ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(accent, 0xFFFFFFFF, hov ? 0.16f : 0.0f), alpha));
            Render2DHelper.drawCenteredText(context, "Switch to Dual Color", btnX + btnW * 0.5f, btnY + 6.0f,
                    ColorUtils.withAlphaFactor(SystemTheme.contrastOn(accent), alpha), false);
            return;
        }

        // Speed slider
        float speed = current.getShimmerSpeed();
        String spdStr = String.format(Locale.US, "%.1fx", speed);
        drawGlassSlider(context, ix, listY, iw, 18.0f, "Speed", speed,
                Theme.MIN_SHIMMER_SPEED, Theme.MAX_SHIMMER_SPEED, spdStr, accent, mouseX, mouseY, alpha);

        // Quick All On / All Off row
        float qaY = listY + 21.0f;
        float qaH = 15.0f;
        float qaW = (iw - 4.0f) * 0.5f;
        boolean onHov = isInside(mouseX, mouseY, ix, qaY, qaW, qaH);
        boolean offHov = isInside(mouseX, mouseY, ix + qaW + 4.0f, qaY, qaW, qaH);
        Render2DHelper.drawRoundedRectFloat(context, ix, qaY, qaW, qaH, 4.0f,
                SystemTheme.fade(onHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, qaY, qaW, qaH, 4.0f, 0.75f,
                SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, "All On", ix + qaW * 0.5f, qaY + 4.5f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), false);

        Render2DHelper.drawRoundedRectFloat(context, ix + qaW + 4.0f, qaY, qaW, qaH, 4.0f,
                SystemTheme.fade(offHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix + qaW + 4.0f, qaY, qaW, qaH, 4.0f, 0.75f,
                SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, "All Off", ix + qaW + 4.0f + qaW * 0.5f, qaY + 4.5f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), false);

        // 2x4 grid of 8 ThemeShimmerScope toggles
        ThemeShimmerScope[] scopes = ThemeShimmerScope.values();
        float gridY = qaY + qaH + 5.0f;
        float colGap = 4.0f;
        float rowGap = 3.5f;
        float cellW = (iw - colGap) * 0.5f;
        float cellH = Math.min(22.0f, Math.max(15.0f, (listH - (gridY - listY) - rowGap * 3.0f) / 4.0f));

        for (int i = 0; i < scopes.length; i++) {
            ThemeShimmerScope sc = scopes[i];
            int colIdx = i % 2;
            int rowIdx = i / 2;
            float cx = ix + colIdx * (cellW + colGap);
            float cy = gridY + rowIdx * (cellH + rowGap);
            if (cy + cellH > listY + listH + 1.0f) break;

            boolean enabled = current.isShimmerEnabled(sc);
            boolean hov = isInside(mouseX, mouseY, cx, cy, cellW, cellH);
            int bg = enabled ? ColorUtils.withAlpha(accent, Math.round(38 * alpha))
                    : SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.surface(), alpha);
            int border = enabled ? accent : SystemTheme.border();
            Render2DHelper.drawRoundedRectFloat(context, cx, cy, cellW, cellH, 4.0f, bg);
            Render2DHelper.drawRoundedOutlineFloat(context, cx, cy, cellW, cellH, 4.0f, 0.75f,
                    ColorUtils.withAlphaFactor(border, alpha));
            String lbl = Render2DHelper.trimToWidth(sc.getLabel(), 0.60f, cellW - 8.0f);
            Render2DHelper.drawScaledText(context, lbl,
                    cx + (cellW - Render2DHelper.getTextWidth(lbl, 0.60f)) * 0.5f,
                    cy + (cellH - 5.5f) * 0.5f,
                    SystemTheme.fade(enabled ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha),
                    0.60f, false);
        }
    }

    private float renderInlineElementPicker(GuiGraphicsExtractor context, Theme theme, String key, int col,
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

    public void renderOverlay(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH,
                              int mouseX, int mouseY, float alpha) {
        if (!glassPopoverOpen && glassPopoverAnim <= 0.0f) {
            lastGlassPopoverNs = 0L;
            return;
        }
        if (!SystemTheme.isOpticumeStyle() || alpha <= 0.01f) {
            glassPopoverOpen = false;
            draggingGlassIdx = -1;
            glassPopoverAnim = 0.0f;
            lastGlassPopoverNs = 0L;
            return;
        }
        long nowNs = System.nanoTime();
        float dt = lastGlassPopoverNs > 0L ? Math.max(0.0001f, Math.min(0.05f, (nowNs - lastGlassPopoverNs) * 1.0e-9f)) : 0.016f;
        lastGlassPopoverNs = nowNs;
        float target = glassPopoverOpen ? 1.0f : 0.0f;
        glassPopoverAnim += (target - glassPopoverAnim) * (1.0f - (float) Math.exp(-(target > glassPopoverAnim ? 16.0f : 14.0f) * dt));
        if (target == 0.0f && glassPopoverAnim < 0.01f) {
            glassPopoverAnim = 0.0f;
            lastGlassPopoverNs = 0L;
            return;
        }
        if (target == 1.0f && glassPopoverAnim > 0.996f) glassPopoverAnim = 1.0f;

        float inv = 1.0f - glassPopoverAnim;
        float ease = 1.0f - inv * inv * inv;
        float effAlpha = alpha * ease;
        float zoom = 0.90f + 0.10f * ease;

        this.popX = Mth.clamp(glassBtnX + glassBtnW - POPOVER_W, winX + 8.0f, winX + winW - POPOVER_W - 8.0f);
        this.popY = Mth.clamp(glassBtnY + glassBtnH + 5.0f, winY + 8.0f, winY + winH - POPOVER_H - 8.0f);

        boolean pushed = false;
        if (glassPopoverAnim < 0.996f) {
            float cx = popX + POPOVER_W * 0.5f;
            float cy = popY + POPOVER_H * 0.5f;
            context.pose().pushMatrix();
            context.pose().translate(cx, cy);
            context.pose().scale(zoom, zoom);
            context.pose().translate(-cx, -cy);
            pushed = true;
        }

        try {
            Render2DHelper.drawGlow(context, popX, popY + 2.0f, POPOVER_W, POPOVER_H, 8.0f,
                    SystemTheme.fade(0xFF000000, effAlpha * 0.45f));
            Render2DHelper.drawRoundedRectFloat(context, popX, popY, POPOVER_W, POPOVER_H, 7.5f,
                    SystemTheme.fade(SystemTheme.bg(), effAlpha * 0.96f));
            int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
            Render2DHelper.drawRoundedOutlineFloat(context, popX, popY, POPOVER_W, POPOVER_H, 7.5f, 1.0f,
                    ColorUtils.withAlphaFactor(accent, effAlpha * 0.72f));

            float pad = 8.0f;
            float px = popX + pad;
            float pw = POPOVER_W - pad * 2.0f;
            Render2DHelper.drawScaledText(context, "Liquid Glass Settings", px, popY + 7.0f,
                    SystemTheme.fade(SystemTheme.foreground(), effAlpha), 0.72f, false);

            float presetY = popY + 20.0f;
            float presetH = 16.0f;
            float chipGap = 4.0f;
            float chipW = (pw - chipGap * 2.0f) / 3.0f;
            drawPresetChip(context, px, presetY, chipW, presetH, "Frosted",
                    isGlassPresetNear(1.10f, 0.012f, 0.28f, 1.15f), accent, mouseX, mouseY, effAlpha);
            drawPresetChip(context, px + chipW + chipGap, presetY, chipW, presetH, "Crystal",
                    isGlassPresetNear(1.25f, 0.024f, 0.55f, 0.85f), accent, mouseX, mouseY, effAlpha);
            drawPresetChip(context, px + (chipW + chipGap) * 2.0f, presetY, chipW, presetH, "Clear",
                    isGlassPresetNear(0.65f, 0.005f, 0.14f, 0.45f), accent, mouseX, mouseY, effAlpha);

            float gridTop = presetY + presetH + 6.0f;
            float colGap = 8.0f;
            float cellW = (pw - colGap) * 0.5f;
            float cellH = 19.0f;
            float rowGap = 4.0f;

            float gInt = SystemTheme.getGlassIntensity();
            float gRef = SystemTheme.getGlassRefraction();
            float gFre = SystemTheme.getGlassFresnel();
            float gBlu = SystemTheme.getGlassBlur();

            drawGlassSlider(context, px, gridTop, cellW, cellH,
                    "Intensity", gInt, 0.0f, 1.5f, getGlassValueText(0, gInt), accent, mouseX, mouseY, effAlpha);
            drawGlassSlider(context, px + cellW + colGap, gridTop, cellW, cellH,
                    "Refraction", gRef, 0.0f, 0.04f, getGlassValueText(1, gRef), accent, mouseX, mouseY, effAlpha);
            drawGlassSlider(context, px, gridTop + cellH + rowGap, cellW, cellH,
                    "Fresnel", gFre, 0.0f, 1.0f, getGlassValueText(2, gFre), accent, mouseX, mouseY, effAlpha);
            drawGlassSlider(context, px + cellW + colGap, gridTop + cellH + rowGap, cellW, cellH,
                    "Blur", gBlu, 0.0f, 1.5f, getGlassValueText(3, gBlu), accent, mouseX, mouseY, effAlpha);
        } finally {
            if (pushed) {
                try {
                    context.pose().popMatrix();
                } catch (IllegalStateException ignored) {
                }
            }
        }
    }

    public boolean mouseClickedOverlay(double mx, double my, int button, ClickGuiScreen host) {
        if (!glassPopoverOpen || !SystemTheme.isOpticumeStyle()) return false;
        if (!isInside(mx, my, popX, popY, POPOVER_W, POPOVER_H)) {
            glassPopoverOpen = false;
            return true;
        }
        if (button != 0) return true;

        float pad = 8.0f;
        float px = popX + pad;
        float pw = POPOVER_W - pad * 2.0f;
        float presetY = popY + 20.0f;
        float presetH = 16.0f;
        float chipGap = 4.0f;
        float chipW = (pw - chipGap * 2.0f) / 3.0f;

        if (isInside(mx, my, px, presetY, chipW, presetH)) {
            SystemTheme.applyGlassPreset(1.10f, 0.012f, 0.28f, 1.15f);
            host.showToast("Glass: Frosted");
            return true;
        }
        if (isInside(mx, my, px + chipW + chipGap, presetY, chipW, presetH)) {
            SystemTheme.applyGlassPreset(1.25f, 0.024f, 0.55f, 0.85f);
            host.showToast("Glass: Crystal");
            return true;
        }
        if (isInside(mx, my, px + (chipW + chipGap) * 2.0f, presetY, chipW, presetH)) {
            SystemTheme.applyGlassPreset(0.65f, 0.005f, 0.14f, 0.45f);
            host.showToast("Glass: Clear");
            return true;
        }

        float gridTop = presetY + presetH + 6.0f;
        float colGap = 8.0f;
        float cellW = (pw - colGap) * 0.5f;
        float cellH = 19.0f;
        float rowGap = 4.0f;
        float rightColX = px + cellW + colGap;

        if (isInside(mx, my, px, gridTop, cellW, cellH)) {
            startGlassSliderDrag(0, px, cellW, mx);
            return true;
        }
        if (isInside(mx, my, rightColX, gridTop, cellW, cellH)) {
            startGlassSliderDrag(1, rightColX, cellW, mx);
            return true;
        }
        if (isInside(mx, my, px, gridTop + cellH + rowGap, cellW, cellH)) {
            startGlassSliderDrag(2, px, cellW, mx);
            return true;
        }
        if (isInside(mx, my, rightColX, gridTop + cellH + rowGap, cellW, cellH)) {
            startGlassSliderDrag(3, rightColX, cellW, mx);
            return true;
        }
        return true;
    }

    public boolean mouseClicked(double mx, double my, int button, float x, float y, float w, float h, ClickGuiScreen host) {
        if (button != 0) return false;
        ThemeManager tm = ThemeManager.getInstance();
        Theme current = tm.getCurrentTheme();

        float pad = 8.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = Math.max(180.0f, w - pad * 2.0f);
        float ih = Math.max(120.0f, h - pad * 2.0f);

        computeTopBarLayout(ix, iy, iw);
        if (isInside(mx, my, ix, iy, iw, TOP_BAR_H)) {
            typingName = false;
            commitOrCancelHex(true);
            return handleTopBarClick(mx, my, tm, host);
        }

        float bodyY = iy + TOP_BAR_H + TOP_BAR_GAP;
        float bodyH = Math.max(60.0f, ih - TOP_BAR_H - TOP_BAR_GAP);
        float editorW = Math.min(220.0f, Math.max(168.0f, iw * 0.43f));
        float colGap = 8.0f;
        float leftW = Math.max(120.0f, iw - editorW - colGap);

        float previewH = hudPreview.getHeight(bodyH);
        float previewGap = previewH > 0.0f ? 6.0f : 0.0f;
        if (previewH > 0.0f && isInside(mx, my, ix, bodyY, leftW - 4.0f, previewH)) {
            typingName = false;
            commitOrCancelHex(true);
            if (hudPreview.mouseClicked(mx, my, button, host)) {
                return true;
            }
        }

        float gridY = bodyY + previewH + previewGap;
        float availGridH = Math.max(36.0f, bodyH - previewH - previewGap);
        int deletedCount = tm.getDeletedPresetCount();
        int modifiedCount = tm.getModifiedPresetCount();
        boolean showBottomStrip = deletedCount > 0 || modifiedCount > 0;
        float stripH = 20.0f;
        float stripGap = 5.0f;
        float gridH = showBottomStrip ? Math.max(30.0f, availGridH - stripH - stripGap) : availGridH;

        if (showBottomStrip && isInside(mx, my, ix, gridY + gridH + stripGap, leftW - 4.0f, stripH)) {
            typingName = false;
            commitOrCancelHex(true);
            float bw = leftW - 4.0f;
            if (deletedCount > 0 && modifiedCount > 0) {
                float halfW = (bw - 5.0f) * 0.5f;
                if (mx < ix + halfW) {
                    int restored = tm.restoreBuiltinPresets();
                    host.showToast(restored > 0 ? ("Restored built-in themes: " + restored) : "All built-in themes present");
                } else {
                    int reset = tm.resetAllModifiedPresets();
                    openColorKey = null;
                    host.showToast("Reset modified presets: " + reset);
                }
            } else if (deletedCount > 0) {
                int restored = tm.restoreBuiltinPresets();
                host.showToast(restored > 0 ? ("Restored built-in themes: " + restored) : "All built-in themes present");
            } else {
                int reset = tm.resetAllModifiedPresets();
                openColorKey = null;
                host.showToast("Reset modified presets: " + reset);
            }
            return true;
        }

        List<Theme> filteredThemes = tm.getThemesByTone(selectedToneTab);
        if (isInside(mx, my, ix, gridY, leftW, gridH)) {
            typingName = false;
            commitOrCancelHex(true);
            int cols = leftW >= 275.0f ? 3 : 2;
            float gap = 6.0f;
            float availW = leftW - 6.0f;
            float tileW = (availW - gap * (cols - 1)) / cols;
            float tileH = 42.0f;
            for (int i = 0; i < filteredThemes.size(); i++) {
                float tx = ix + (i % cols) * (tileW + gap);
                float ty = gridY + (i / cols) * (tileH + gap) - gridScroll;
                if (isInside(mx, my, tx, ty, tileW, tileH)) {
                    Theme chosen = filteredThemes.get(i);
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

        float ex = ix + leftW + colGap;
        if (!isInside(mx, my, ex, bodyY, editorW, bodyH)) return false;
        return handleEditorClick(mx, my, tm, current, ex, bodyY, editorW, bodyH, host);
    }

    private boolean handleTopBarClick(double mx, double my, ThemeManager tm, ClickGuiScreen host) {
        TopBarLayout l = this.topLayout;
        if (isInside(mx, my, l.lightX, l.barY, l.lightW, l.barH)) {
            selectedToneTab = Theme.ThemeTone.LIGHT;
            gridScroll = 0.0f;
            gridTargetScroll = 0.0f;
            host.playClick();
            return true;
        }
        if (isInside(mx, my, l.darkX, l.barY, l.darkW, l.barH)) {
            selectedToneTab = Theme.ThemeTone.DARK;
            gridScroll = 0.0f;
            gridTargetScroll = 0.0f;
            host.playClick();
            return true;
        }
        if (isInside(mx, my, l.autoSwX, l.barY, l.autoSwW, l.barH)) {
            boolean next = !tm.isAutoSwitchOnModeChange();
            tm.setAutoSwitchOnModeChange(next);
            host.playClick();
            host.showToast("Auto-Switch on Light/Dark: " + (next ? "ON" : "OFF"));
            return true;
        }
        if (isInside(mx, my, l.sysX, l.barY, l.sysW, l.barH)) {
            SystemTheme.setStyle(ClickGuiStyle.SYSTEM);
            glassPopoverOpen = false;
            host.playClick();
            host.showToast("Style: System");
            return true;
        }
        if (isInside(mx, my, l.optX, l.barY, l.optW, l.barH)) {
            SystemTheme.setStyle(ClickGuiStyle.OPTICUME);
            host.playClick();
            host.showToast("Style: Opticume");
            return true;
        }
        if (SystemTheme.isOpticumeStyle() && l.glassW > 0.0f && isInside(mx, my, l.glassX, l.barY, l.glassW, l.barH)) {
            glassPopoverOpen = !glassPopoverOpen;
            host.playClick();
            return true;
        }
        if (isInside(mx, my, l.prevX, l.barY, l.prevW, l.barH)) {
            hudPreview.toggleVisible();
            host.playClick();
            return true;
        }
        return false;
    }

    private boolean handleEditorClick(double mx, double my, ThemeManager tm, Theme current,
                                      float ex, float ey, float ew, float eh, ClickGuiScreen host) {
        float ePad = 8.0f;
        float eix = ex + ePad;
        float eiw = ew - ePad * 2.0f;
        boolean modifiedPreset = current.isModifiedPreset();

        // Header action buttons (right to left)
        float rx = eix + eiw;
        if (tm.getThemes().size() > 1) {
            rx -= 14.0f;
            if (isInside(mx, my, rx - 2.0f, ey + 7.0f, 16.0f, 16.0f)) {
                commitOrCancelHex(false);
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
            rx -= 4.0f;
        }
        if (modifiedPreset) {
            float rstW = 16.0f;
            rx -= rstW;
            if (isInside(mx, my, rx, ey + 7.5f, rstW, 14.0f)) {
                commitOrCancelHex(false);
                tm.resetPresetTheme(current);
                openColorKey = null;
                host.playClick();
                host.showToast("Reset preset: " + current.getName());
                return true;
            }
            rx -= 4.0f;
        }
        float autoW = 16.0f;
        rx -= autoW;
        if (isInside(mx, my, rx, ey + 7.5f, autoW, 14.0f)) {
            tm.setAutoTheme(current.getTone(), current);
            host.playClick();
            host.showToast("Auto " + current.getTone().name() + ": " + current.getName());
            return true;
        }

        // Sub-tabs row: [ Colors | Shimmer | Font ]
        float subRowY = ey + 36.5f;
        float subRowH = 16.0f;
        float tabGap = 3.0f;
        float tabW = Math.max(28.0f, (eiw - tabGap * 2.0f) / 3.0f);
        if (isInside(mx, my, eix, subRowY, tabW, subRowH)) {
            editorTab = 0;
            host.playClick();
            return true;
        }
        if (isInside(mx, my, eix + tabW + tabGap, subRowY, tabW, subRowH)) {
            commitOrCancelHex(true);
            typingName = false;
            editorTab = 1;
            host.playClick();
            return true;
        }
        if (isInside(mx, my, eix + (tabW + tabGap) * 2.0f, subRowY, tabW, subRowH)) {
            commitOrCancelHex(true);
            typingName = false;
            editorTab = 2;
            host.playClick();
            return true;
        }

        float listY = subRowY + subRowH + 5.0f;
        if (editorTab != 0) {
            typingName = false;
            float listBottom = ey + eh - ePad;
            float listH = Math.max(16.0f, listBottom - listY);
            if (editorTab == 1) {
                return handleShimmerTabClick(mx, my, tm, current, eix, listY, eiw, listH, host);
            }
            return handleFontTabClick(mx, my, eix, listY, eiw, listBottom, host);
        }

        // Bottom bars (Colors tab only)
        float barH = 19.0f;
        float barY = ey + eh - ePad - barH;
        float clipBarH = 18.0f;
        float clipBarY = barY - 4.0f - clipBarH;
        float btnW = 48.0f;
        float fieldW = eiw - btnW - 5.0f;

        if (isInside(mx, my, eix, barY, fieldW, barH)) {
            commitOrCancelHex(true);
            typingName = true;
            return true;
        }
        typingName = false;

        if (isInside(mx, my, eix + eiw - btnW, barY, btnW, barH)) {
            commitOrCancelHex(true);
            createTheme(host);
            return true;
        }

        float clipBtnW = (eiw - 5.0f) * 0.5f;
        float pasteBtnX = eix + clipBtnW + 5.0f;
        if (isInside(mx, my, eix, clipBarY, clipBtnW, clipBarH)) {
            commitOrCancelHex(true);
            String code = tm.exportThemeCode(current);
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(code);
            }
            host.showToast("Copied theme code");
            return true;
        }
        if (isInside(mx, my, pasteBtnX, clipBarY, clipBtnW, clipBarH)) {
            commitOrCancelHex(true);
            Minecraft mc = Minecraft.getInstance();
            String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
            try {
                Theme imported = tm.importThemeCode(clip);
                selectedToneTab = imported.getTone();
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

        float listBottom = clipBarY - 5.0f;
        float listH = Math.max(16.0f, listBottom - listY);

        // Colors tab: active inline picker drag
        boolean single = current.isSingleColor();
        if (openColorKey != null && my >= listY && my < listBottom
                && !(single && Theme.KEY_SECONDARY.equals(openColorKey))) {
            float hueY = pickerY + pickerSvH + 4.0f;
            float alphaY = hueY + 8.0f + 4.0f;
            if (isInside(mx, my, pickerX, pickerY, pickerW, pickerSvH)) {
                commitOrCancelHex(true);
                dragMode = 1;
                updateDrag(mx, my);
                return true;
            }
            if (isInside(mx, my, pickerX, hueY - 2.0f, pickerW, 12.0f)) {
                commitOrCancelHex(true);
                dragMode = 2;
                updateDrag(mx, my);
                return true;
            }
            if (isInside(mx, my, pickerX, alphaY - 2.0f, pickerW, 12.0f)) {
                commitOrCancelHex(true);
                dragMode = 3;
                updateDrag(mx, my);
                return true;
            }
        }

        float ry = listY - editorScroll;
        float singleRowH = 17.0f;
        float rowH = 18.0f;
        float rowGap = 3.0f;
        float rowW = editorMaxScroll > 1.0f ? eiw - 5.0f : eiw;
        if (isInside(mx, my, eix, ry, rowW, singleRowH) && my >= listY && my < listBottom) {
            boolean nextSingle = !current.isSingleColor();
            current.setSingleColor(nextSingle);
            if (nextSingle) {
                if (Theme.KEY_SECONDARY.equals(openColorKey)) openColorKey = null;
                if (Theme.KEY_SECONDARY.equals(editingHexKey)) commitOrCancelHex(false);
            }
            tm.saveTheme(current);
            host.playClick();
            host.showToast(nextSingle ? "Single Color: ON" : "Dual Color: ON");
            return true;
        }
        ry += singleRowH + rowGap;
        for (Map.Entry<String, Integer> entry : current.getElements().entrySet()) {
            String key = entry.getKey();
            if (single && Theme.KEY_SECONDARY.equals(key)) continue;
            int col = entry.getValue();
            if (isInside(mx, my, eix, ry, rowW, rowH) && my >= listY && my < listBottom) {
                if (Theme.KEY_MUTED.equals(key)) {
                    String labelText = rowW < 176.0f ? "Inactive" : key;
                    float autoX = eix + 6.0f + Render2DHelper.getTextWidth(labelText, 0.68f) + 4.0f;
                    if (isInside(mx, my, autoX, ry + 2.0f, 24.0f, 14.0f)) {
                        commitOrCancelHex(true);
                        current.setAutoMuted(!current.isAutoMuted());
                        tm.saveTheme(current);
                        host.playClick();
                        return true;
                    }
                }

                float swSize = 11.0f;
                float swX = eix + rowW - 5.5f - swSize;
                String hexText = key.equals(editingHexKey) ? hexBuffer : getElementHex(key, col);
                float chipW = Math.max(46.0f, Math.min(62.0f, Render2DHelper.getTextWidth(hexText, 0.60f) + 10.0f));
                float chipX = swX - chipW - 4.0f;
                if (isInside(mx, my, chipX - 1.0f, ry, chipW + 2.0f, rowH)) {
                    startHexEdit(key, col);
                    host.playClick();
                    return true;
                }

                commitOrCancelHex(true);
                openColorKey = key.equals(openColorKey) ? null : key;
                return true;
            }
            ry += rowH + rowGap;
            if (key.equals(openColorKey)) {
                ry += 44.0f + 4.0f + 8.0f + 4.0f + 8.0f + 4.0f;
            }
        }
        commitOrCancelHex(true);
        return true;
    }

    private boolean handleFontTabClick(double mx, double my, float ix, float listY, float iw, float listBottom, ClickGuiScreen host) {
        if (my < listY || my >= listBottom) return false;
        float listH = Math.max(16.0f, listBottom - listY);
        float cy = listY;
        float cardGap = 2.0f;
        float cardH = Math.min(18.0f, Math.max(13.0f, (listH - 54.0f - cardGap * 4.0f) / 5.0f));
        for (FontPreferences.FontFamily fam : FontPreferences.FontFamily.values()) {
            if (isInside(mx, my, ix, cy, iw, cardH)) {
                FontPreferences.setFamily(fam);
                host.playClick();
                host.showToast("Font: " + fam.getDisplayName());
                return true;
            }
            cy += cardH + cardGap;
        }
        cy += 1.0f;
        float slH = 16.5f;
        float chipW = 24.0f;
        float chipX = ix + iw - chipW - 4.0f;
        if (isInside(mx, my, chipX, cy + 2.2f, chipW, 11.0f)) {
            FontPreferences.setScale(FontPreferences.DEFAULT_SCALE);
            host.playClick();
            return true;
        }
        if (isInside(mx, my, ix, cy, iw, slH)) {
            draggingFontScale = true;
            fontSliderX = ix + 4.0f;
            fontSliderW = Math.max(40.0f, iw - 36.0f);
            updateFontScaleDrag(mx);
            return true;
        }
        cy += slH + cardGap;
        float togW = (iw - cardGap) * 0.5f;
        float togH = 14.5f;
        if (isInside(mx, my, ix, cy, togW, togH)) {
            boolean next = !FontPreferences.isShadowEnabled();
            FontPreferences.setShadowEnabled(next);
            host.playClick();
            return true;
        }
        if (isInside(mx, my, ix + togW + cardGap, cy, togW, togH)) {
            boolean next = !FontPreferences.isApplyToVanillaUi();
            FontPreferences.setApplyToVanillaUi(next);
            host.playClick();
            return true;
        }
        cy += togH + cardGap;
        float rstH = 13.5f;
        if (isInside(mx, my, ix, cy, iw, rstH)) {
            FontPreferences.resetDefaults();
            host.playClick();
            host.showToast("Font reset to SF Pro");
            return true;
        }
        return true;
    }

    private void updateFontScaleDrag(double mx) {
        float t = Mth.clamp((float) ((mx - fontSliderX) / Math.max(1.0f, fontSliderW)), 0.0f, 1.0f);
        float s = FontPreferences.MIN_SCALE + t * (FontPreferences.MAX_SCALE - FontPreferences.MIN_SCALE);
        FontPreferences.setScale(s, false);
    }

    private boolean handleShimmerTabClick(double mx, double my, ThemeManager tm, Theme current,
                                          float ix, float listY, float iw, float listH, ClickGuiScreen host) {
        if (current.isSingleColor()) {
            float btnW = Math.min(130.0f, iw - 20.0f);
            float btnX = ix + (iw - btnW) * 0.5f;
            float btnY = listY + 38.0f;
            if (isInside(mx, my, btnX, btnY, btnW, 18.0f)) {
                current.setSingleColor(false);
                tm.saveTheme(current);
                host.playClick();
                return true;
            }
            return true;
        }

        if (isInside(mx, my, ix, listY, iw, 19.0f)) {
            draggingShimmerSpeed = true;
            shimmerSliderX = ix;
            shimmerSliderW = Math.max(1.0f, iw);
            updateShimmerSpeedDrag(mx);
            return true;
        }

        float qaY = listY + 21.0f;
        float qaH = 15.0f;
        float qaW = (iw - 4.0f) * 0.5f;
        if (isInside(mx, my, ix, qaY, qaW, qaH)) {
            current.setShimmerScopes(EnumSet.allOf(ThemeShimmerScope.class));
            tm.saveTheme(current);
            host.playClick();
            return true;
        }
        if (isInside(mx, my, ix + qaW + 4.0f, qaY, qaW, qaH)) {
            current.setShimmerScopes(EnumSet.noneOf(ThemeShimmerScope.class));
            tm.saveTheme(current);
            host.playClick();
            return true;
        }

        ThemeShimmerScope[] scopes = ThemeShimmerScope.values();
        float gridY = qaY + qaH + 5.0f;
        float colGap = 4.0f;
        float rowGap = 3.5f;
        float cellW = (iw - colGap) * 0.5f;
        float cellH = Math.min(22.0f, Math.max(15.0f, (listH - (gridY - listY) - rowGap * 3.0f) / 4.0f));
        for (int i = 0; i < scopes.length; i++) {
            float cx = ix + (i % 2) * (cellW + colGap);
            float cy = gridY + (i / 2) * (cellH + rowGap);
            if (isInside(mx, my, cx, cy, cellW, cellH)) {
                ThemeShimmerScope sc = scopes[i];
                current.setShimmerEnabled(sc, !current.isShimmerEnabled(sc));
                tm.saveTheme(current);
                host.playClick();
                return true;
            }
        }
        return true;
    }

    private void startHexEdit(String key, int currentCol) {
        if (!key.equals(editingHexKey)) {
            commitOrCancelHex(true);
        }
        editingHexKey = key;
        hexOriginalArgb = currentCol;
        int a = (currentCol >>> 24) & 0xFF;
        hexBuffer = HexColorParser.formatHex(currentCol, a < 255);
        hexSelectAll = true;
    }

    private void commitOrCancelHex(boolean commit) {
        if (editingHexKey == null) return;
        Theme current = ThemeManager.getInstance().getCurrentTheme();
        OptionalInt parsed = commit
                ? HexColorParser.parseHex(hexBuffer, (hexOriginalArgb >>> 24) & 0xFF)
                : OptionalInt.empty();
        if (parsed.isPresent()) {
            current.setElementColor(editingHexKey, parsed.getAsInt());
            ThemeManager.getInstance().saveTheme(current);
        } else {
            current.setElementColor(editingHexKey, hexOriginalArgb);
        }
        editingHexKey = null;
        hexBuffer = "";
        hexSelectAll = false;
    }

    private void tryLiveApplyHex(boolean allowShort3) {
        if (editingHexKey == null) return;
        String clean = hexBuffer.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        else if (clean.startsWith("0x") || clean.startsWith("0X")) clean = clean.substring(2);
        if (!allowShort3 && clean.length() != 6 && clean.length() != 8) {
            return;
        }
        OptionalInt parsed = HexColorParser.parseHex(hexBuffer, (hexOriginalArgb >>> 24) & 0xFF);
        if (parsed.isPresent()) {
            ThemeManager.getInstance().getCurrentTheme().setElementColor(editingHexKey, parsed.getAsInt());
        }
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

    private void updateShimmerSpeedDrag(double mx) {
        float t = Mth.clamp((float) ((mx - shimmerSliderX) / shimmerSliderW), 0.0f, 1.0f);
        float speed = Theme.MIN_SHIMMER_SPEED + t * (Theme.MAX_SHIMMER_SPEED - Theme.MIN_SHIMMER_SPEED);
        ThemeManager.getInstance().getCurrentTheme().setShimmerSpeed(speed);
    }

    public boolean mouseDragged(double mx, double my) {
        if (draggingGlassIdx >= 0) {
            updateGlassSliderDrag(mx);
            return true;
        }
        if (draggingShimmerSpeed) {
            updateShimmerSpeedDrag(mx);
            return true;
        }
        if (draggingFontScale) {
            updateFontScaleDrag(mx);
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
        if (draggingShimmerSpeed) {
            ThemeManager.getInstance().saveTheme(ThemeManager.getInstance().getCurrentTheme());
            draggingShimmerSpeed = false;
        }
        if (draggingFontScale) {
            FontPreferences.setScale(FontPreferences.getRawScale(), true);
            draggingFontScale = false;
        }
        if (dragMode != 0) {
            Theme current = ThemeManager.getInstance().getCurrentTheme();
            ThemeManager.getInstance().saveTheme(current);
            dragMode = 0;
        }
    }

    private void updateDrag(double mx, double my) {
        ThemeManager tm = ThemeManager.getInstance();
        Theme current = tm.getCurrentTheme();
        if (openColorKey == null) return;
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
            host.showToast("Reserved theme name");
            return;
        }
        selectedToneTab = created.getTone();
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
        if (glassPopoverOpen) {
            return true;
        }
        if (editorMaxScroll > 0.0f && lastEditorW > 0.0f
                && mx >= lastEditorX && mx <= lastEditorX + lastEditorW
                && my >= lastListY && my <= lastListBottom) {
            editorTargetScroll = SmoothScrollUtil.clampTarget(
                    editorTargetScroll - (float) (verticalAmount * 24.0f), editorMaxScroll);
            return true;
        }
        return mouseScrolled(verticalAmount);
    }

    public boolean keyPressed(KeyEvent input, ClickGuiScreen host) {
        if (input == null) return false;
        int key = input.key();
        boolean ctrl = input.hasControlDownWithQuirk();

        if (glassPopoverOpen) {
            if (key == InputConstants.KEY_ESCAPE) {
                glassPopoverOpen = false;
                return true;
            }
            return false;
        }

        if (editorTab != 0) {
            typingName = false;
            return false;
        }

        if (editingHexKey != null) {
            Minecraft mc = Minecraft.getInstance();
            if (ctrl && key == InputConstants.KEY_A) {
                hexSelectAll = true;
                return true;
            }
            if (ctrl && key == InputConstants.KEY_C) {
                if (mc != null && mc.keyboardHandler != null) {
                    int col = ThemeManager.getInstance().getCurrentTheme().getElementColor(editingHexKey, hexOriginalArgb);
                    mc.keyboardHandler.setClipboard(HexColorParser.formatHex(col, ((col >>> 24) & 0xFF) < 255));
                    host.showToast("Copied HEX");
                }
                return true;
            }
            if (ctrl && key == InputConstants.KEY_V) {
                if (mc != null && mc.keyboardHandler != null) {
                    String clip = mc.keyboardHandler.getClipboard();
                    if (clip != null) {
                        StringBuilder filtered = new StringBuilder();
                        for (int i = 0; i < clip.length() && filtered.length() < 10; i++) {
                            char c = clip.charAt(i);
                            if (c == '#' || c == 'x' || c == 'X' || Character.digit(c, 16) >= 0) {
                                filtered.append(c);
                            }
                        }
                        hexBuffer = filtered.toString();
                        hexSelectAll = false;
                        tryLiveApplyHex(true);
                    }
                }
                return true;
            }
            if (key == InputConstants.KEY_BACKSPACE) {
                if (hexSelectAll) {
                    hexBuffer = "";
                    hexSelectAll = false;
                } else if (!hexBuffer.isEmpty()) {
                    hexBuffer = hexBuffer.substring(0, hexBuffer.length() - 1);
                }
                tryLiveApplyHex(false);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                commitOrCancelHex(true);
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                commitOrCancelHex(false);
                return true;
            }
            return true;
        }

        if (!typingName) return false;
        if (ctrl && key == InputConstants.KEY_V) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                String clip = mc.keyboardHandler.getClipboard();
                if (clip != null) {
                    for (int i = 0; i < clip.length() && newName.length() < 20; i++) {
                        char chr = clip.charAt(i);
                        if (Character.isLetterOrDigit(chr) || chr == '_' || chr == '-' || chr == ' ') {
                            newName.append(chr);
                        }
                    }
                }
            }
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE && !newName.isEmpty()) {
            newName.deleteCharAt(newName.length() - 1);
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            createTheme(host);
        } else if (key == InputConstants.KEY_ESCAPE) {
            typingName = false;
        }
        return true;
    }

    public boolean keyPressed(int key, ClickGuiScreen host) {
        if (glassPopoverOpen && key == InputConstants.KEY_ESCAPE) {
            glassPopoverOpen = false;
            return true;
        }
        if (editorTab != 0) {
            typingName = false;
            return false;
        }
        if (editingHexKey != null) {
            if (key == InputConstants.KEY_BACKSPACE) {
                if (hexSelectAll) {
                    hexBuffer = "";
                    hexSelectAll = false;
                } else if (!hexBuffer.isEmpty()) {
                    hexBuffer = hexBuffer.substring(0, hexBuffer.length() - 1);
                }
                tryLiveApplyHex(false);
            } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                commitOrCancelHex(true);
            } else if (key == InputConstants.KEY_ESCAPE) {
                commitOrCancelHex(false);
            }
            return true;
        }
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
        if (ch == null || ch.isEmpty()) return false;
        if (editorTab != 0) {
            typingName = false;
            return false;
        }
        if (editingHexKey != null) {
            char chr = ch.charAt(0);
            if (chr == '#' || chr == 'x' || chr == 'X' || Character.digit(chr, 16) >= 0) {
                if (hexSelectAll) {
                    hexBuffer = "";
                    hexSelectAll = false;
                }
                if (hexBuffer.length() < 10) {
                    hexBuffer += Character.toUpperCase(chr);
                    tryLiveApplyHex(false);
                }
            }
            return true;
        }
        if (!typingName) return false;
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
