package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * Manages {@link ClickGuiScreen} window bounds, drag/resize state, size presets,
 * persistence, and the HUD Editor top bar.
 */
final class ClickGuiWindowController {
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
        if (lastHudEditorOnly) return false;
        return mouseX >= lastWinX && mouseX <= lastWinX + lastWinW
                && mouseY >= lastWinY && mouseY <= lastWinY + lastWinH;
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

    float[] computeWindowBounds(int screenW, int screenH) {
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
        return new float[]{winX, winY, winW, winH};
    }

    void renderShellChrome(GuiGraphicsExtractor context, float winX, float winY, float winW, float winH,
                           int mouseX, int mouseY, float alpha, ClickGuiScreen.HoverTarget hoverTarget) {
        Render2DHelper.drawRoundedOutlineFloat(context, winX, winY, winW, winH, 10.0f, 1.0f,
                SystemTheme.fade(SystemTheme.border(), alpha));
        boolean gripHov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, winX + winW - 14.0f, winY + winH - 14.0f, 14.0f, 14.0f);
        int gripCol = SystemTheme.fade(gripHov || resizingWindow ? SystemTheme.primary() : SystemTheme.mutedFg(),
                alpha * (gripHov || resizingWindow ? 0.95f : 0.45f));
        Render2DHelper.drawRect(context, winX + winW - 9.0f, winY + winH - 5.0f, 4.0f, 1.0f, gripCol);
        Render2DHelper.drawRect(context, winX + winW - 5.0f, winY + winH - 9.0f, 1.0f, 5.0f, gripCol);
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
                hovReset ? SystemTheme.onPrimary() : SystemTheme.foreground(), false);

        boolean hov = ClickGuiTooltipRenderer.isInside(mouseX, mouseY, dx, dy, doneW, 18.0f);
        Render2DHelper.drawRoundedRectFloat(context, dx, dy, doneW, 18.0f, 5.0f,
                hov ? SystemTheme.primary() : SystemTheme.elevated());
        Render2DHelper.drawCenteredText(context, "Done", dx + doneW * 0.5f, dy + 5.0f,
                hov ? SystemTheme.onPrimary() : SystemTheme.foreground(), false);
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
