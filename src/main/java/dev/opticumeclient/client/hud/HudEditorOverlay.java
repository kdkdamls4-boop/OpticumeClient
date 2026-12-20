package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.RunSetting;
import dev.opticumeclient.client.setting.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compact right-click popover overlay for editing individual HUD widgets in ChatScreen and ClickGUI HUD Editor mode.
 * Pure-Java positioning and slider math are exposed statically for unit testing without Minecraft/OpenGL.
 */
public final class HudEditorOverlay {
    public record OverlayBounds(float x, float y, float w, float h) {
    }

    public static final float OVERLAY_W = 166.0f;
    public static final float BASE_OVERLAY_H = 128.0f;
    public static final float WATERMARK_EXTRA_H = 22.0f;
    public static final float TOP_SAFE_Y_HUD_EDITOR = 42.0f;
    public static final float TOP_SAFE_Y_DEFAULT = 6.0f;

    private HudManager.DraggableWidget targetWidget = null;
    private float openAnim = 0.0f;
    private boolean draggingScaleSlider = false;
    private NumberSetting draggingNumSetting = null;
    private float dragNumX = 0.0f;
    private float dragNumW = 1.0f;
    private float settingsScroll = 0.0f;
    private float settingsMaxScroll = 0.0f;
    private OverlayBounds lastBounds = new OverlayBounds(0.0f, 0.0f, OVERLAY_W, BASE_OVERLAY_H);
    private float lastSliderX = 0.0f;
    private float lastSliderW = 1.0f;

    private int cachedScaleBits = Integer.MIN_VALUE;
    private String cachedScaleText = "1.00x";

    public boolean isOpen() {
        return targetWidget != null;
    }

    public boolean isVisible() {
        return targetWidget != null || openAnim > 0.01f;
    }

    public HudManager.DraggableWidget getTargetWidget() {
        return targetWidget;
    }

    public boolean isDraggingSlider() {
        return draggingScaleSlider || draggingNumSetting != null;
    }

    public void open(HudManager.DraggableWidget widget) {
        if (widget == null) {
            close();
            return;
        }
        this.targetWidget = widget;
        this.draggingScaleSlider = false;
        this.draggingNumSetting = null;
        this.settingsScroll = 0.0f;
    }

    public void close() {
        this.targetWidget = null;
        this.draggingScaleSlider = false;
        this.draggingNumSetting = null;
        this.settingsScroll = 0.0f;
    }

    public void closeImmediate() {
        this.targetWidget = null;
        this.draggingScaleSlider = false;
        this.draggingNumSetting = null;
        this.settingsScroll = 0.0f;
        this.openAnim = 0.0f;
    }

    public void handleMouseScroll(double verticalAmount) {
        if (!isOpen() || settingsMaxScroll <= 0.5f) return;
        settingsScroll = Mth.clamp(settingsScroll - (float) (verticalAmount * 18.0), 0.0f, settingsMaxScroll);
    }

    public boolean isPointInside(double mx, double my) {
        return isOpen() && isPointInBounds(toLocalX(mx), toLocalY(my), lastBounds);
    }

    public static boolean isPointInBounds(double mx, double my, OverlayBounds b) {
        return b != null && mx >= b.x() && mx <= b.x() + b.w() && my >= b.y() && my <= b.y() + b.h();
    }

    public static float computeOverlayHeight(String widgetName) {
        return "Watermark".equals(widgetName) ? BASE_OVERLAY_H + WATERMARK_EXTRA_H : BASE_OVERLAY_H;
    }

    public static float computeFullOverlayHeight(String widgetName, int settingCount, float maxScreenH) {
        float base = computeOverlayHeight(widgetName);
        if (settingCount <= 0) return base;
        float secH = 16.0f + Math.min(156.0f, settingCount * 19.0f + 6.0f);
        float cap = Math.max(base, Math.min(312.0f, maxScreenH - 24.0f));
        return Math.min(cap, base + secH);
    }

    private static List<Setting<?>> collectQuickSettings(Module owner) {
        if (owner == null) return List.of();
        List<Setting<?>> out = new ArrayList<>();
        for (Setting<?> s : owner.getSettings()) {
            if (s == null || !s.isVisible()) continue;
            String n = s.getName();
            if ("PosX".equalsIgnoreCase(n) || "PosY".equalsIgnoreCase(n)) continue;
            if (s instanceof BooleanSetting || s instanceof ModeSetting || s instanceof NumberSetting || s instanceof RunSetting) {
                out.add(s);
            }
        }
        return out;
    }

    public static OverlayBounds computeOverlayBounds(
            float widgetX, float widgetY, float widgetW, float widgetH,
            float overlayW, float overlayH, float screenW, float screenH, float topSafeY
    ) {
        float minX = 6.0f;
        float maxX = Math.max(minX, screenW - overlayW - 6.0f);
        float minY = Math.max(6.0f, topSafeY);
        float maxY = Math.max(minY, screenH - overlayH - 6.0f);

        float candX = widgetX;
        float belowY = widgetY + widgetH + 6.0f;
        float aboveY = widgetY - overlayH - 6.0f;
        float candY;

        boolean belowFits = belowY <= maxY;
        boolean aboveFits = aboveY >= minY;
        if (belowFits) {
            candY = belowY;
        } else if (aboveFits) {
            candY = aboveY;
        } else {
            // Tall widget: prefer side placement (right then left) if space allows
            float rightX = widgetX + widgetW + 6.0f;
            float leftX = widgetX - overlayW - 6.0f;
            if (rightX <= maxX) {
                candX = rightX;
            } else if (leftX >= minX) {
                candX = leftX;
            }
            candY = widgetY + Math.max(0.0f, (widgetH - overlayH) * 0.5f);
        }

        float fx = clamp(candX, minX, maxX);
        float fy = clamp(candY, minY, maxY);
        return new OverlayBounds(fx, fy, overlayW, overlayH);
    }

    public static float computeSliderScale(double mx, float sliderX, float sliderW) {
        if (Double.isNaN(mx) || Float.isNaN(sliderX) || Float.isNaN(sliderW)) {
            return 1.0f;
        }
        float t = (float) Math.max(0.0, Math.min(1.0, (mx - sliderX) / Math.max(1.0f, sliderW)));
        float raw = 0.55f + t * (1.65f - 0.55f);
        return clamp(raw, 0.55f, 1.65f);
    }

    private float currentScale() {
        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        return Mth.lerp(a, 0.92f, 1.0f);
    }

    private float currentSlideY() {
        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        return (1.0f - a) * -5.0f;
    }

    private double toLocalX(double mx) {
        float sc = Math.max(0.05f, currentScale());
        float cx = lastBounds.x() + lastBounds.w() * 0.5f;
        return cx + (mx - cx) / sc;
    }

    private double toLocalY(double my) {
        float sc = Math.max(0.05f, currentScale());
        float cy = lastBounds.y() + lastBounds.h() * 0.5f;
        return cy + (my - cy - currentSlideY()) / sc;
    }

    public void render(GuiGraphicsExtractor context, float dt, float mouseX, float mouseY,
                       float screenW, float screenH, boolean inHudEditorMode, HudManager manager) {
        boolean wantOpen = targetWidget != null && !targetWidget.isDragging();
        float rate = 1.0f - (float) Math.exp(-18.0f * Math.min(0.05f, Math.max(0.0001f, dt)));
        openAnim += ((wantOpen ? 1.0f : 0.0f) - openAnim) * rate;
        if (Math.abs((wantOpen ? 1.0f : 0.0f) - openAnim) < 0.002f) {
            openAnim = wantOpen ? 1.0f : 0.0f;
        }
        if (!wantOpen && openAnim <= 0.01f) {
            return;
        }
        HudManager.DraggableWidget w = targetWidget;
        if (w == null) return;

        Module ownerForSize = manager != null ? manager.resolveOwnerModule(w) : w.getOwnerModule();
        List<Setting<?>> quickSettings = collectQuickSettings(ownerForSize);
        float overlayH = computeFullOverlayHeight(w.getName(), quickSettings.size(), screenH);
        float topSafeY = inHudEditorMode ? TOP_SAFE_Y_HUD_EDITOR : TOP_SAFE_Y_DEFAULT;
        lastBounds = computeOverlayBounds(w.getX(), w.getY(), w.getScaledWidth(), w.getScaledHeight(),
                OVERLAY_W, overlayH, screenW, screenH, topSafeY);

        float bx = lastBounds.x();
        float by = lastBounds.y();
        float bw = lastBounds.w();
        float bh = lastBounds.h();

        float a = Mth.clamp(openAnim, 0.0f, 1.0f);
        float sc = currentScale();
        float slideY = currentSlideY();
        float cx = bx + bw * 0.5f;
        float cy = by + bh * 0.5f;
        double lmx = toLocalX(mouseX);
        double lmy = toLocalY(mouseY);

        boolean opticume = SystemTheme.isOpticumeStyle();
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 28, pair);
        int accent = pair[0];
        int secondary = pair[1];

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        pose.translate(cx, cy + slideY);
        pose.scale(sc, sc);
        pose.translate(-cx, -cy);
        try {
            float rad = 7.5f;
            if (opticume) {
                Render2DHelper.drawGlow(context, bx, by + 1.5f, bw, bh, 8.0f,
                        SystemTheme.fade(0xFF000000, a * 0.50f));
                Render2DHelper.drawGlow(context, bx, by, bw, bh, 6.0f,
                        ColorUtils.withAlpha(accent, Math.round(24.0f * a)));
                if (AdaptiveVisualsController.getInstance().isLiquidGlassAllowed()) {
                    int tintArgb = ColorUtils.withAlpha(SystemTheme.surface(), SystemTheme.isDark() ? 196 : 210);
                    Render2DHelper.drawBlurredRoundedRect(context, bx, by, bw, bh, rad, tintArgb, a * 0.96f,
                            SystemTheme.getGlassRefraction(), 4.0f, SystemTheme.getGlassFresnel(), SystemTheme.getGlassIntensity());
                } else {
                    Render2DHelper.drawRoundedRectFloat(context, bx, by, bw, bh, rad,
                            SystemTheme.fade(SystemTheme.surface(), a * 0.94f));
                }
                int borderBase = SystemTheme.border();
                int cTL = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, accent, 0.55f), a);
                int cBR = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, secondary, 0.55f), a);
                Render2DHelper.drawGradientRoundedOutlineFloat(context, bx, by, bw, bh, rad, 1.0f, cTL, cTL, cBR, cBR);
            } else {
                Render2DHelper.drawGlow(context, bx, by + 1.5f, bw, bh, 6.0f,
                        SystemTheme.fade(0xFF000000, a * 0.35f));
                Render2DHelper.drawRoundedRectFloat(context, bx, by, bw, bh, rad,
                        SystemTheme.fade(SystemTheme.surface(), a * 0.98f));
                Render2DHelper.drawRoundedOutlineFloat(context, bx, by, bw, bh, rad, 1.0f,
                        SystemTheme.fade(SystemTheme.border(), a));
            }

            float pad = 8.0f;
            float ix = bx + pad;
            float iw = bw - pad * 2.0f;

            // Row 1: Title + Enabled toggle
            Module owner = manager != null ? manager.resolveOwnerModule(w) : w.getOwnerModule();
            boolean modEnabled = owner != null ? owner.isEnabled() : w.isEnabled();
            float toggleW = 36.0f;
            float toggleH = 14.0f;
            float toggleX = ix + iw - toggleW;
            float toggleY = by + 8.0f;
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(w.getName(), 0.78f, iw - toggleW - 6.0f),
                    ix, by + 11.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.78f, false);

            int togBg = modEnabled ? accent : SystemTheme.elevated();
            int togOut = modEnabled ? accent : SystemTheme.border();
            Render2DHelper.drawRoundedRectFloat(context, toggleX, toggleY, toggleW, toggleH, 4.5f,
                    ColorUtils.withAlphaFactor(togBg, a));
            Render2DHelper.drawRoundedOutlineFloat(context, toggleX, toggleY, toggleW, toggleH, 4.5f, 0.85f,
                    ColorUtils.withAlphaFactor(togOut, a));
            String togTxt = modEnabled ? "ON" : "OFF";
            int togCol = modEnabled ? SystemTheme.contrastOn(accent) : SystemTheme.mutedFg();
            Render2DHelper.drawScaledText(context, togTxt,
                    toggleX + (toggleW - Render2DHelper.getTextWidth(togTxt, 0.62f)) * 0.5f,
                    toggleY + 4.0f, ColorUtils.withAlphaFactor(togCol, a), 0.62f, false);

            Render2DHelper.drawRect(context, ix, by + 27.0f, iw, 1.0f, SystemTheme.fade(SystemTheme.border(), a * 0.75f));

            // Row 2: Scale slider + 1.0x reset chip
            float scaleY = by + 33.0f;
            float wScale = w.getScale();
            int scaleBits = Float.floatToIntBits(wScale);
            if (scaleBits != cachedScaleBits) {
                cachedScaleBits = scaleBits;
                cachedScaleText = String.format(Locale.US, "%.2fx", wScale);
            }

            float chip1xW = 24.0f;
            float chip1xX = ix + iw - chip1xW;
            boolean hov1x = isInside(lmx, lmy, chip1xX, scaleY - 1.0f, chip1xW, 12.0f);
            Render2DHelper.drawRoundedRectFloat(context, chip1xX, scaleY - 1.0f, chip1xW, 12.0f, 3.0f,
                    SystemTheme.fade(hov1x ? SystemTheme.elevated() : SystemTheme.bg(), a));
            Render2DHelper.drawRoundedOutlineFloat(context, chip1xX, scaleY - 1.0f, chip1xW, 12.0f, 3.0f, 0.8f,
                    SystemTheme.fade(hov1x ? accent : SystemTheme.border(), a));
            Render2DHelper.drawScaledText(context, "1.0x",
                    chip1xX + (chip1xW - Render2DHelper.getTextWidth("1.0x", 0.56f)) * 0.5f,
                    scaleY + 2.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.56f, false);

            float valW = Render2DHelper.getTextWidth(cachedScaleText, 0.66f);
            Render2DHelper.drawScaledText(context, "Scale", ix, scaleY + 1.0f,
                    SystemTheme.fade(SystemTheme.mutedFg(), a), 0.68f, false);
            Render2DHelper.drawScaledText(context, cachedScaleText, chip1xX - valW - 5.0f, scaleY + 1.0f,
                    ColorUtils.withAlphaFactor(accent, a), 0.66f, false);

            lastSliderX = ix;
            lastSliderW = iw;
            float trackY = by + 50.0f;
            float trackH = 3.0f;
            float frac = Mth.clamp((wScale - 0.55f) / (1.65f - 0.55f), 0.0f, 1.0f);
            boolean hovSlider = draggingScaleSlider || isInside(lmx, lmy, ix - 2.0f, trackY - 5.0f, iw + 4.0f, 13.0f);
            Render2DHelper.drawRoundedRectFloat(context, ix, trackY, iw, trackH, 1.5f,
                    SystemTheme.fade(SystemTheme.elevated(), a));
            float fillW = Math.max(3.0f, iw * frac);
            Render2DHelper.drawRoundedRectFloat(context, ix, trackY, fillW, trackH, 1.5f,
                    ColorUtils.withAlphaFactor(accent, a));
            float knobX = Mth.clamp(ix + iw * frac, ix + 3.0f, ix + iw - 3.0f);
            float knobR = hovSlider ? 3.5f : 2.9f;
            float knobCy = trackY + trackH * 0.5f;
            Render2DHelper.drawCircle(context, knobX, knobCy, knobR + 0.8f,
                    SystemTheme.fade(SystemTheme.sliderKnobBorder(), a));
            Render2DHelper.drawCircle(context, knobX, knobCy, knobR,
                    SystemTheme.fade(SystemTheme.isDark() ? 0xFFFFFFFF : SystemTheme.primary(), a));

            // Row 3: Background mode chips (Global / Glass / Solid)
            float bgLabelY = by + 62.0f;
            Render2DHelper.drawScaledText(context, "Background", ix, bgLabelY,
                    SystemTheme.fade(SystemTheme.mutedFg(), a), 0.68f, false);
            InterfaceModule iface = InterfaceModule.getInstance();
            String curMode = iface != null ? iface.getWidgetBgOverride(w.getName()) : "global";
            float chipY = by + 74.0f;
            float chipH = 16.0f;
            float chipGap = 4.0f;
            float chipW = (iw - chipGap * 2.0f) / 3.0f;
            drawBgChip(context, ix, chipY, chipW, chipH, "Global", "global".equals(curMode), accent, lmx, lmy, a);
            drawBgChip(context, ix + chipW + chipGap, chipY, chipW, chipH, "Glass", "glass".equals(curMode), accent, lmx, lmy, a);
            drawBgChip(context, ix + (chipW + chipGap) * 2.0f, chipY, chipW, chipH, "Solid", "solid".equals(curMode), accent, lmx, lmy, a);

            // Row 4: Reset Position
            float resetY = by + 98.0f;
            float resetH = 19.0f;
            boolean hovReset = isInside(lmx, lmy, ix, resetY, iw, resetH);
            Render2DHelper.drawRoundedRectFloat(context, ix, resetY, iw, resetH, 4.5f,
                    SystemTheme.fade(hovReset ? SystemTheme.DANGER : SystemTheme.elevated(), a));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, resetY, iw, resetH, 4.5f, 0.85f,
                    SystemTheme.fade(hovReset ? SystemTheme.DANGER : SystemTheme.border(), a));
            Render2DHelper.drawScaledText(context, "Reset Pos",
                    ix + (iw - Render2DHelper.getTextWidth("Reset Pos", 0.70f)) * 0.5f,
                    resetY + 6.0f,
                    SystemTheme.fade(hovReset ? SystemTheme.contrastOn(SystemTheme.DANGER) : SystemTheme.foreground(), a), 0.70f, false);

            // Optional Row 5 for Watermark: Center / Corner
            float extraTopY = by + BASE_OVERLAY_H;
            if ("Watermark".equals(w.getName())) {
                float wmY = by + 123.0f;
                float wmH = 17.0f;
                float wmW = (iw - 4.0f) * 0.5f;
                drawBgChip(context, ix, wmY, wmW, wmH, "Center", false, accent, lmx, lmy, a);
                drawBgChip(context, ix + wmW + 4.0f, wmY, wmW, wmH, "Corner", false, accent, lmx, lmy, a);
                extraTopY = by + BASE_OVERLAY_H + WATERMARK_EXTRA_H;
            }

            // Full module settings section (scrollable)
            if (!quickSettings.isEmpty() && extraTopY + 20.0f < by + bh) {
                Render2DHelper.drawRect(context, ix, extraTopY - 2.0f, iw, 1.0f, SystemTheme.fade(SystemTheme.border(), a * 0.72f));
                Render2DHelper.drawScaledText(context, "Module Settings", ix, extraTopY + 3.0f,
                        SystemTheme.fade(SystemTheme.mutedFg(), a), 0.62f, false);

                float listY = extraTopY + 14.0f;
                float listBottom = by + bh - 6.0f;
                float listH = Math.max(10.0f, listBottom - listY);
                float totalH = quickSettings.size() * 19.0f;
                settingsMaxScroll = Math.max(0.0f, totalH - listH);
                settingsScroll = Mth.clamp(settingsScroll, 0.0f, settingsMaxScroll);

                float contentW = settingsMaxScroll > 0.5f ? (iw - 5.0f) : iw;
                context.enableScissor(Math.round(ix - 2.0f), Math.round(listY), Math.round(ix + iw + 2.0f), Math.round(listBottom));
                try {
                    float sy = listY - settingsScroll;
                    for (Setting<?> s : quickSettings) {
                        if (sy + 18.0f >= listY && sy <= listBottom) {
                            renderQuickSettingRow(context, s, ix, sy, contentW, accent, lmx, lmy, a);
                        }
                        sy += 19.0f;
                    }
                } finally {
                    context.disableScissor();
                }
                if (settingsMaxScroll > 0.5f) {
                    float thumbH = Math.max(14.0f, listH * (listH / totalH));
                    float thumbY = listY + (settingsScroll / settingsMaxScroll) * (listH - thumbH);
                    Render2DHelper.drawRoundedRectFloat(context, ix + iw - 2.2f, thumbY, 2.0f, thumbH, 1.0f,
                            SystemTheme.fade(SystemTheme.border(), a));
                }
            } else {
                settingsMaxScroll = 0.0f;
                settingsScroll = 0.0f;
            }
        } finally {
            pose.popMatrix();
        }
    }

    private void renderQuickSettingRow(GuiGraphicsExtractor context, Setting<?> s, float x, float y, float w,
                                       int accent, double lmx, double lmy, float a) {
        if (s instanceof BooleanSetting bs) {
            boolean on = bs.isEnabled();
            float pillW = 30.0f;
            float pillH = 13.0f;
            float pillX = x + w - pillW;
            float pillY = y + 2.0f;
            boolean hov = isInside(lmx, lmy, x, y, w, 17.0f);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(bs.getName(), 0.64f, w - pillW - 5.0f),
                    x, y + 5.0f, SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), a), 0.64f, false);
            Render2DHelper.drawRoundedRectFloat(context, pillX, pillY, pillW, pillH, 4.0f,
                    ColorUtils.withAlphaFactor(on ? accent : SystemTheme.elevated(), a));
            Render2DHelper.drawRoundedOutlineFloat(context, pillX, pillY, pillW, pillH, 4.0f, 0.75f,
                    ColorUtils.withAlphaFactor(on ? accent : SystemTheme.border(), a));
            String lbl = on ? "ON" : "OFF";
            Render2DHelper.drawScaledText(context, lbl,
                    pillX + (pillW - Render2DHelper.getTextWidth(lbl, 0.54f)) * 0.5f,
                    pillY + 3.8f, ColorUtils.withAlphaFactor(on ? SystemTheme.contrastOn(accent) : SystemTheme.mutedFg(), a), 0.54f, false);
        } else if (s instanceof ModeSetting ms) {
            String val = ms.getMode() != null ? ms.getMode() : "";
            float valMaxW = Math.min(76.0f, w * 0.54f);
            String shown = Render2DHelper.trimToWidth(val, 0.58f, valMaxW - 8.0f);
            float pillW = Math.max(36.0f, Math.min(valMaxW, Render2DHelper.getTextWidth(shown, 0.58f) + 10.0f));
            float pillH = 13.0f;
            float pillX = x + w - pillW;
            float pillY = y + 2.0f;
            boolean hov = isInside(lmx, lmy, pillX, pillY, pillW, pillH);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(ms.getName(), 0.64f, w - pillW - 5.0f),
                    x, y + 5.0f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.64f, false);
            Render2DHelper.drawRoundedRectFloat(context, pillX, pillY, pillW, pillH, 3.5f,
                    SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.bg(), a));
            Render2DHelper.drawRoundedOutlineFloat(context, pillX, pillY, pillW, pillH, 3.5f, 0.75f,
                    ColorUtils.withAlphaFactor(hov ? accent : SystemTheme.border(), a));
            Render2DHelper.drawScaledText(context, shown,
                    pillX + (pillW - Render2DHelper.getTextWidth(shown, 0.58f)) * 0.5f,
                    pillY + 3.8f, SystemTheme.fade(SystemTheme.foreground(), a), 0.58f, false);
        } else if (s instanceof NumberSetting ns) {
            String valStr = formatNumber(ns);
            float valW = Render2DHelper.getTextWidth(valStr, 0.58f);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(ns.getName(), 0.60f, w - valW - 6.0f),
                    x, y + 1.5f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.60f, false);
            Render2DHelper.drawScaledText(context, valStr, x + w - valW, y + 1.5f,
                    ColorUtils.withAlphaFactor(accent, a), 0.58f, false);
            float trackY = y + 11.5f;
            double min = ns.getMin();
            double max = ns.getMax();
            float frac = Mth.clamp((float) ((ns.getValue() - min) / Math.max(1e-6, max - min)), 0.0f, 1.0f);
            Render2DHelper.drawRoundedRectFloat(context, x, trackY, w, 2.8f, 1.4f, SystemTheme.fade(SystemTheme.elevated(), a));
            Render2DHelper.drawRoundedRectFloat(context, x, trackY, Math.max(3.0f, w * frac), 2.8f, 1.4f, ColorUtils.withAlphaFactor(accent, a));
            float kx = Mth.clamp(x + w * frac, x + 2.5f, x + w - 2.5f);
            Render2DHelper.drawCircle(context, kx, trackY + 1.4f, 2.5f,
                    SystemTheme.fade(SystemTheme.isDark() ? 0xFFFFFFFF : SystemTheme.primary(), a));
        } else if (s instanceof RunSetting rs) {
            boolean hov = isInside(lmx, lmy, x, y + 1.0f, w, 15.0f);
            Render2DHelper.drawRoundedRectFloat(context, x, y + 1.0f, w, 15.0f, 4.0f,
                    SystemTheme.fade(hov ? SystemTheme.elevated() : SystemTheme.bg(), a));
            Render2DHelper.drawRoundedOutlineFloat(context, x, y + 1.0f, w, 15.0f, 4.0f, 0.75f,
                    ColorUtils.withAlphaFactor(hov ? accent : SystemTheme.border(), a));
            String lbl = Render2DHelper.trimToWidth(rs.getName(), 0.62f, w - 8.0f);
            Render2DHelper.drawScaledText(context, lbl,
                    x + (w - Render2DHelper.getTextWidth(lbl, 0.62f)) * 0.5f,
                    y + 5.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.62f, false);
        }
    }

    private static String formatNumber(NumberSetting ns) {
        return ns.getFormattedValue();
    }

    private static void updateNumberSettingFromMouse(NumberSetting ns, double mx, float sx, float sw) {
        double frac = Math.max(0.0, Math.min(1.0, (mx - sx) / Math.max(1.0f, sw)));
        double raw = ns.getMin() + frac * (ns.getMax() - ns.getMin());
        ns.setValueClamped(raw);
    }

    public boolean handleMousePress(double screenMx, double screenMy, int button,
                                    float screenW, float screenH, HudManager manager) {
        if (!isOpen() || (button != 0 && button != 1)) return false;
        double mx = toLocalX(screenMx);
        double my = toLocalY(screenMy);
        if (!isPointInBounds(mx, my, lastBounds)) {
            return false;
        }
        HudManager.DraggableWidget w = targetWidget;
        if (w == null) return false;

        float bx = lastBounds.x();
        float by = lastBounds.y();
        float bw = lastBounds.w();
        float bh = lastBounds.h();
        float pad = 8.0f;
        float ix = bx + pad;
        float iw = bw - pad * 2.0f;

        // Check scrollable Module Settings section first (supports LMB and RMB for ModeSetting)
        Module owner = manager != null ? manager.resolveOwnerModule(w) : w.getOwnerModule();
        List<Setting<?>> quickSettings = collectQuickSettings(owner);
        float extraTopY = "Watermark".equals(w.getName()) ? (by + BASE_OVERLAY_H + WATERMARK_EXTRA_H) : (by + BASE_OVERLAY_H);
        if (!quickSettings.isEmpty() && extraTopY + 20.0f < by + bh) {
            float listY = extraTopY + 14.0f;
            float listBottom = by + bh - 6.0f;
            if (my >= listY && my <= listBottom && mx >= ix && mx <= ix + iw) {
                float contentW = settingsMaxScroll > 0.5f ? (iw - 5.0f) : iw;
                float sy = listY - settingsScroll;
                for (Setting<?> s : quickSettings) {
                    if (my >= sy && my <= sy + 18.0f) {
                        if (s instanceof BooleanSetting bs && button == 0) {
                            bs.setValue(!bs.isEnabled());
                            ConfigManager.getInstance().saveHudChangeQuietly();
                            return true;
                        } else if (s instanceof ModeSetting ms) {
                            ms.cycle(button != 1);
                            ConfigManager.getInstance().saveHudChangeQuietly();
                            return true;
                        } else if (s instanceof NumberSetting ns && button == 0) {
                            draggingNumSetting = ns;
                            dragNumX = ix;
                            dragNumW = contentW;
                            updateNumberSettingFromMouse(ns, mx, ix, contentW);
                            return true;
                        } else if (s instanceof RunSetting rs && button == 0) {
                            rs.run();
                            ConfigManager.getInstance().saveHudChangeQuietly();
                            return true;
                        }
                        return true;
                    }
                    sy += 19.0f;
                }
                return true;
            }
        }
        if (button != 0) return true;

        // Enabled toggle
        float toggleW = 36.0f;
        float toggleX = ix + iw - toggleW;
        if (isInside(mx, my, toggleX, by + 8.0f, toggleW, 14.0f)) {
            if (owner != null) {
                owner.setEnabled(!owner.isEnabled());
                ConfigManager.getInstance().saveHudChangeQuietly();
            }
            return true;
        }

        // 1.0x reset chip
        float scaleY = by + 33.0f;
        float chip1xW = 24.0f;
        float chip1xX = ix + iw - chip1xW;
        if (isInside(mx, my, chip1xX, scaleY - 1.0f, chip1xW, 12.0f)) {
            w.setScale(1.0f);
            ConfigManager.getInstance().saveHudChangeQuietly();
            return true;
        }

        // Scale slider
        float trackY = by + 50.0f;
        if (isInside(mx, my, ix - 2.0f, trackY - 5.0f, iw + 4.0f, 13.0f)) {
            draggingScaleSlider = true;
            lastSliderX = ix;
            lastSliderW = iw;
            w.setScale(computeSliderScale(mx, ix, iw));
            return true;
        }

        // Background mode chips
        InterfaceModule iface = InterfaceModule.getInstance();
        float chipY = by + 74.0f;
        float chipH = 16.0f;
        float chipGap = 4.0f;
        float chipW = (iw - chipGap * 2.0f) / 3.0f;
        if (isInside(mx, my, ix, chipY, chipW, chipH)) {
            if (iface != null) iface.setWidgetBgOverride(w.getName(), "global");
            return true;
        }
        if (isInside(mx, my, ix + chipW + chipGap, chipY, chipW, chipH)) {
            if (iface != null) iface.setWidgetBgOverride(w.getName(), "glass");
            return true;
        }
        if (isInside(mx, my, ix + (chipW + chipGap) * 2.0f, chipY, chipW, chipH)) {
            if (iface != null) iface.setWidgetBgOverride(w.getName(), "solid");
            return true;
        }

        // Reset Pos
        float resetY = by + 98.0f;
        if (isInside(mx, my, ix, resetY, iw, 19.0f)) {
            w.resetPosition();
            ConfigManager.getInstance().saveHudChangeQuietly();
            return true;
        }

        // Watermark quick chips
        if ("Watermark".equals(w.getName())) {
            float wmY = by + 123.0f;
            float wmH = 17.0f;
            float wmW = (iw - 4.0f) * 0.5f;
            WatermarkHud wm = ModuleManager.getInstance().getModule(WatermarkHud.class);
            if (isInside(mx, my, ix, wmY, wmW, wmH)) {
                if (wm != null) wm.setAutoCenter(true);
                w.setPosition((screenW - w.getScaledWidth()) * 0.5f, 6.0f);
                ConfigManager.getInstance().saveHudChangeQuietly();
                return true;
            }
            if (isInside(mx, my, ix + wmW + 4.0f, wmY, wmW, wmH)) {
                if (wm != null) wm.setAutoCenter(false);
                w.setPosition(6.0f, 6.0f);
                ConfigManager.getInstance().saveHudChangeQuietly();
                return true;
            }
        }
        return true;
    }

    public void handleMouseDrag(double screenMx) {
        if (targetWidget == null) return;
        double mx = toLocalX(screenMx);
        if (draggingNumSetting != null) {
            updateNumberSettingFromMouse(draggingNumSetting, mx, dragNumX, dragNumW);
            return;
        }
        if (!draggingScaleSlider) return;
        targetWidget.setScale(computeSliderScale(mx, lastSliderX, lastSliderW));
    }

    public void handleMouseRelease() {
        boolean changed = false;
        if (draggingScaleSlider) {
            draggingScaleSlider = false;
            changed = true;
        }
        if (draggingNumSetting != null) {
            draggingNumSetting = null;
            changed = true;
        }
        if (changed) {
            ConfigManager.getInstance().saveHudChangeQuietly();
        }
    }

    private static void drawBgChip(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                   String label, boolean active, int accent, double lmx, double lmy, float a) {
        boolean hov = isInside(lmx, lmy, x, y, w, h);
        int bg = active ? accent : (hov ? SystemTheme.elevated() : SystemTheme.bg());
        int outline = active ? accent : SystemTheme.border();
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.0f, ColorUtils.withAlphaFactor(bg, a));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 4.0f, 0.85f, ColorUtils.withAlphaFactor(outline, a));
        int tc = active ? SystemTheme.contrastOn(accent) : (hov ? SystemTheme.foreground() : SystemTheme.mutedFg());
        Render2DHelper.drawScaledText(context, label,
                x + (w - Render2DHelper.getTextWidth(label, 0.64f)) * 0.5f,
                y + 5.0f, ColorUtils.withAlphaFactor(tc, a), 0.64f, false);
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
