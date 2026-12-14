package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.CornerArcRenderState;
import dev.opticumeclient.client.render.KawaseBlurRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * Manages {@link ClickGuiScreen} window bounds, drag/resize state, size presets,
 * dual-style shell rendering, persistence, and the HUD Editor top bar.
 */
public final class ClickGuiWindowController {
    private static final String[] SIZE_NAMES = {"Compact", "Normal", "Large", "Mini"};
    private static final float[][] SIZE_DIMS = {
            {625.0f, 375.0f},
            {700.0f, 420.0f},
            {785.0f, 470.0f},
            {545.0f, 335.0f}
    };

    private static float windowOffsetX = 0.0f;
    private static float windowOffsetY = 0.0f;
    private static int sizePresetIdx = 0;
    private static float targetWinW = 625.0f;
    private static float targetWinH = 375.0f;

    private static float lastWinX = -1.0f;
    private static float lastWinY = -1.0f;
    private static float lastWinW = 625.0f;
    private static float lastWinH = 375.0f;
    private static float lastCenterX = 0.0f;
    private static float lastCenterY = 0.0f;
    private static float lastScale = 1.0f;
    private static float lastShiftY = 0.0f;
    private static boolean lastClosing = false;
    private static boolean lastHudEditorOnly = false;

    private boolean draggingWindow = false;
    private boolean resizingWindow = false;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private float dragStartOffX;
    private float dragStartOffY;
    private float resizeStartW;
    private float resizeStartH;

    void loadFromConfig() {
        try {
            sizePresetIdx = Integer.parseInt(MenuConfigStore.getString("clickGuiSizePreset", "0"));
            if (sizePresetIdx < 0 || sizePresetIdx >= SIZE_NAMES.length) sizePresetIdx = 0;
            targetWinW = Float.parseFloat(MenuConfigStore.getString("clickGuiWinW", String.valueOf(SIZE_DIMS[sizePresetIdx][0])));
            targetWinH = Float.parseFloat(MenuConfigStore.getString("clickGuiWinH", String.valueOf(SIZE_DIMS[sizePresetIdx][1])));
        } catch (Throwable ignored) {
            sizePresetIdx = 0;
            targetWinW = SIZE_DIMS[0][0];
            targetWinH = SIZE_DIMS[0][1];
        }
    }

    static boolean isMouseOverWindow(float mouseX, float mouseY) {
        if (lastHudEditorOnly || lastClosing || lastWinW <= 0.0f || lastWinH <= 0.0f) return false;
        float sc = Math.max(0.05f, lastScale);
        float lx = lastCenterX + (mouseX - lastCenterX) / sc;
        float ly = lastCenterY + (mouseY - lastCenterY - lastShiftY) / sc;
        return lx >= lastWinX && lx <= lastWinX + lastWinW
                && ly >= lastWinY && ly <= lastWinY + lastWinH;
    }

    void setTransform(float centerX, float centerY, float scale, float shiftY, boolean closing) {
        lastCenterX = centerX;
        lastCenterY = centerY;
        lastScale = scale;
        lastShiftY = shiftY;
        lastClosing = closing;
    }

    void setHudEditorOnly(boolean hudEditorOnly) {
        lastHudEditorOnly = hudEditorOnly;
    }

    float getLastWinX() {
        return lastWinX;
    }

    float getLastWinY() {
        return lastWinY;
    }

    float getLastWinW() {
        return lastWinW;
    }

    float getLastWinH() {
        return lastWinH;
    }

    String getSizePresetLabel() {
        return SIZE_NAMES[sizePresetIdx];
    }

    String cycleSizePreset() {
        sizePresetIdx = (sizePresetIdx + 1) % SIZE_NAMES.length;
        targetWinW = SIZE_DIMS[sizePresetIdx][0];
        targetWinH = SIZE_DIMS[sizePresetIdx][1];
        saveWindowDimensions();
        return SIZE_NAMES[sizePresetIdx];
    }

    void computeWindowBounds(int screenW, int screenH, float[] out4) {
        float maxWinW = Math.max(220.0f, screenW - 12.0f);
        float maxWinH = Math.max(160.0f, screenH - 12.0f);
        float minWinW = Math.min(480.0f, maxWinW);
        float minWinH = Math.min(290.0f, maxWinH);
        float winW = Mth.clamp(targetWinW, minWinW, maxWinW);
        float winH = Mth.clamp(targetWinH, minWinH, maxWinH);
        float maxOffX = Math.max(0.0f, (screenW - winW) * 0.5f - 4.0f);
        float maxOffY = Math.max(0.0f, (screenH - winH) * 0.5f - 4.0f);
        windowOffsetX = Mth.clamp(windowOffsetX, -maxOffX, maxOffX);
        windowOffsetY = Mth.clamp(windowOffsetY, -maxOffY, maxOffY);

        float winX = (screenW - winW) * 0.5f + windowOffsetX;
        float winY = (screenH - winH) * 0.5f + windowOffsetY;
        lastWinX = winX;
        lastWinY = winY;
        lastWinW = winW;
        lastWinH = winH;
        ClickGuiScreen.WINDOW_WIDTH = winW;
        ClickGuiScreen.WINDOW_HEIGHT = winH;
        out4[0] = winX;
        out4[1] = winY;
        out4[2] = winW;
        out4[3] = winH;
    }

    void renderShellBackground(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH, float alpha) {
        if (!SystemTheme.isOpticumeStyle()) {
            // SYSTEM style: clean Shadcn/Zinc surface with zero Kawase backdrop blur
            Render2DHelper.drawGlow(context, winX, winY + 2.0f, winW, winH, 8.0f,
                    SystemTheme.fade(0xFF000000, alpha * 0.36f));
            Render2DHelper.drawRoundedRectFloat(context, winX, winY, winW, winH, 10.0f,
                    SystemTheme.fade(SystemTheme.surface(), alpha * 0.96f));
            return;
        }

        // OPTICUME style: Liquid Glass + conditional KawaseBlurRenderer + theme glow + top specular bevel
        int primary = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_BORDERS, 0);

        Render2DHelper.drawGlow(context, winX, winY + 3.0f, winW, winH, 11.0f,
                SystemTheme.fade(0xFF000000, alpha * 0.48f));
        Render2DHelper.drawGlow(context, winX, winY, winW, winH, 9.0f,
                ColorUtils.withAlpha(primary, Math.round(32.0f * alpha)));

        float glassBlur = SystemTheme.getGlassBlur();
        boolean allowGlass = AdaptiveVisualsController.getInstance().isLiquidGlassAllowed() && glassBlur > 0.01f;
        if (allowGlass) {
            int passes = SystemTheme.getBlurPasses();
            float offset = SystemTheme.getBlurOffset();
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.level != null && mc.player != null) {
                KawaseBlurRenderer.requestWorldBlur(passes, offset);
            } else if (mc != null && mc.level == null && passes > 0) {
                context.nextStratum();
                context.blurBeforeThisStratum();
                KawaseBlurRenderer.requestMenuBlur(passes, offset);
            }
            int tintArgb = ColorUtils.withAlpha(SystemTheme.surface(), SystemTheme.isDark() ? 196 : 210);
            Render2DHelper.drawBlurredRoundedRect(
                    context, winX, winY, winW, winH, 10.0f,
                    tintArgb, alpha * 0.96f,
                    SystemTheme.getGlassRefraction(), 5.0f,
                    SystemTheme.getGlassFresnel(), SystemTheme.getGlassIntensity()
            );
        } else {
            Render2DHelper.drawRoundedRectFloat(context, winX, winY, winW, winH, 10.0f,
                    SystemTheme.fade(SystemTheme.surface(), alpha * 0.92f));
        }

        int specCol = ColorUtils.withAlpha(0xFFFFFFFF, Math.round((SystemTheme.isDark() ? 40.0f : 72.0f) * alpha));
        Render2DHelper.drawRoundedRectFloat(context, winX + 12.0f, winY + 1.0f, Math.max(0.0f, winW - 24.0f), 1.0f, 0.5f, specCol);
    }

    void renderShellChrome(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH,
                           int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        if (!SystemTheme.isOpticumeStyle()) {
            Render2DHelper.drawRoundedOutlineFloat(context, winX, winY, winW, winH, 10.0f, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        } else {
            int[] pair = new int[2];
            ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.GUI_BORDERS, 0, 30, pair);
            int primary = pair[0];
            int secondary = pair[1];
            int borderBase = SystemTheme.border();
            int cTL = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, primary, 0.58f), alpha);
            int cBL = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, secondary, 0.42f), alpha);
            int cBR = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, secondary, 0.62f), alpha);
            int cTR = SystemTheme.fade(ColorUtils.interpolateColor(borderBase, primary, 0.42f), alpha);
            Render2DHelper.drawGradientRoundedOutlineFloat(context, winX, winY, winW, winH, 10.0f, 1.0f, cTL, cBL, cBR, cTR);
            Render2DHelper.drawRoundedCornerArcs(context, winX, winY, winW, winH, 10.0f, 2.2f, 1.3f, 0.68f,
                    CornerArcRenderState.CORNER_ALL, ColorUtils.withAlphaFactor(primary, alpha * 0.85f));
        }

        boolean gripHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, winX + winW - 14.0f, winY + winH - 14.0f, 14.0f, 14.0f);
        int gripAccent = SystemTheme.isOpticumeStyle()
                ? ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_BORDERS, 0)
                : SystemTheme.primary();
        int gripCol = SystemTheme.fade(gripHov || resizingWindow ? gripAccent : SystemTheme.mutedFg(),
                alpha * (gripHov || resizingWindow ? 0.95f : 0.52f));
        Render2DHelper.drawRoundedCornerArcs(context, winX, winY, winW, winH, 10.0f, 3.0f,
                gripHov || resizingWindow ? 1.75f : 1.35f, 0.62f, CornerArcRenderState.CORNER_BR, gripCol);
        if (gripHov) {
            hoverTarget.title = "Resize Window";
            hoverTarget.description = "Drag corner to resize ClickGUI window";
        }
    }

    boolean tryStartResize(double mx, double my, int button) {
        if (button == 0 && ClickGuiTooltipRenderer.isInside(mx, my, lastWinX + lastWinW - 14.0f, lastWinY + lastWinH - 14.0f, 14.0f, 14.0f)) {
            resizingWindow = true;
            dragStartMouseX = mx;
            dragStartMouseY = my;
            resizeStartW = targetWinW;
            resizeStartH = targetWinH;
            return true;
        }
        return false;
    }

    void startDrag(double mx, double my) {
        draggingWindow = true;
        dragStartMouseX = mx;
        dragStartMouseY = my;
        dragStartOffX = windowOffsetX;
        dragStartOffY = windowOffsetY;
    }

    boolean handleMouseDragged(double mx, double my, int screenW, int screenH) {
        if (resizingWindow) {
            float maxResizeW = Math.min(840.0f, Math.max(220.0f, screenW - 12.0f));
            float maxResizeH = Math.min(520.0f, Math.max(160.0f, screenH - 12.0f));
            targetWinW = Mth.clamp(resizeStartW + (float) (mx - dragStartMouseX) * 2.0f,
                    Math.min(480.0f, maxResizeW), maxResizeW);
            targetWinH = Mth.clamp(resizeStartH + (float) (my - dragStartMouseY) * 2.0f,
                    Math.min(290.0f, maxResizeH), maxResizeH);
            return true;
        }
        if (draggingWindow) {
            windowOffsetX = dragStartOffX + (float) (mx - dragStartMouseX);
            windowOffsetY = dragStartOffY + (float) (my - dragStartMouseY);
            return true;
        }
        return false;
    }

    void handleMouseReleased() {
        if (resizingWindow) {
            resizingWindow = false;
            saveWindowDimensions();
        }
        draggingWindow = false;
    }

    private static void saveWindowDimensions() {
        MenuConfigStore.save(obj -> {
            obj.addProperty("clickGuiSizePreset", String.valueOf(sizePresetIdx));
            obj.addProperty("clickGuiWinW", String.valueOf(Math.round(targetWinW)));
            obj.addProperty("clickGuiWinH", String.valueOf(Math.round(targetWinH)));
        });
    }

    static void renderHudEditorBar(GuiGraphicsExtractor context, int screenW, int mouseX, int mouseY) {
        float barW = 360.0f;
        float barH = 26.0f;
        float bx = (screenW - barW) * 0.5f;
        float by = 10.0f;
        Render2DHelper.drawRoundedRectFloat(context, bx, by, barW, barH, 8.0f, SystemTheme.fade(SystemTheme.surface(), 0.94f));
        Render2DHelper.drawRoundedOutlineFloat(context, bx, by, barW, barH, 8.0f, 1.0f, SystemTheme.border());
        Render2DHelper.drawScaledText(context, "HUD Editor  •  Drag widgets cleanly", bx + 12.0f, by + 9.0f,
                SystemTheme.foreground(), 0.82f, false);

        float doneW = 54.0f;
        float resetW = 74.0f;
        float dx = bx + barW - doneW - 6.0f;
        float rx = bx + barW - doneW - resetW - 12.0f;
        float dy = by + 4.0f;

        boolean hovReset = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, rx, dy, resetW, 18.0f);
        Render2DHelper.drawRoundedRectFloat(context, rx, dy, resetW, 18.0f, 5.0f,
                hovReset ? SystemTheme.DANGER : SystemTheme.elevated());
        Render2DHelper.drawCenteredText(context, "Reset HUD", rx + resetW * 0.5f, dy + 5.0f,
                hovReset ? SystemTheme.contrastOn(SystemTheme.DANGER) : SystemTheme.foreground(), false);

        boolean hov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, dx, dy, doneW, 18.0f);
        Render2DHelper.drawRoundedRectFloat(context, dx, dy, doneW, 18.0f, 5.0f,
                hov ? SystemTheme.primary() : SystemTheme.elevated());
        Render2DHelper.drawCenteredText(context, "Done", dx + doneW * 0.5f, dy + 5.0f,
                hov ? SystemTheme.onPrimary() : SystemTheme.foreground(), false);
    }

    public static boolean isOverHudEditorBar(double mx, double my, int screenW) {
        float barW = 360.0f;
        float barH = 26.0f;
        float bx = (screenW - barW) * 0.5f;
        float by = 10.0f;
        return mx >= bx && mx <= bx + barW && my >= by && my <= by + barH;
    }

    static int clickHudEditorBar(double mx, double my, int screenW) {
        float barW = 360.0f;
        float bx = (screenW - barW) * 0.5f;
        float doneW = 54.0f;
        float resetW = 74.0f;
        float dx = bx + barW - doneW - 6.0f;
        float rx = bx + barW - doneW - resetW - 12.0f;

        if (ClickGuiTooltipRenderer.isInside(mx, my, rx, 14.0f, resetW, 18.0f)) {
            HudManager.getInstance().resetAllLayouts();
            return 1;
        }
        if (ClickGuiTooltipRenderer.isInside(mx, my, dx, 14.0f, doneW, 18.0f)) {
            return 2;
        }
        return 0;
    }
}
