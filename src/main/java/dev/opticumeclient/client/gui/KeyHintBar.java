package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Compact contextual bottom hint bar inside the right column of {@link ClickGuiScreen}.
 * Uses zero per-frame allocations and adapts to {@link ClickGuiStyle}.
 */
final class KeyHintBar {
    static final float BAR_HEIGHT = 18.0f;

    private static final String[][] HINTS_BINDING = {
            {"Key", "Bind"},
            {"Del/Esc", "Unbind"},
            {"RMB", "Clear"}
    };
    private static final String[][] HINTS_SEARCH = {
            {"Up/Down", "Navigate"},
            {"Enter", "Jump"},
            {"Esc", "Close"}
    };
    private static final String[][] HINTS_MODULES = {
            {"LMB", "Toggle"},
            {"RMB", "Settings"},
            {"Star", "Favorite"},
            {"Ctrl+F", "Search"},
            {"Esc", "Close"}
    };
    private static final String[][] HINTS_SUBPAGE = {
            {"Scroll", "List"},
            {"Ctrl+F", "Search"},
            {"Esc", "Close"}
    };

    private KeyHintBar() {
    }

    static void render(GuiGraphicsExtractor context, float x, float y, float w,
                       boolean bindingActive, boolean searchOpen, boolean modulePage, float alpha) {
        if (w <= 30.0f || alpha <= 0.01f) {
            return;
        }
        boolean opticume = SystemTheme.isOpticumeStyle();
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        if (opticume) {
            Render2DHelper.drawRoundedRectFloat(context, x, y, w, BAR_HEIGHT, 0.0f,
                    SystemTheme.fade(SystemTheme.bg(), alpha * 0.42f));
        } else {
            Render2DHelper.drawRoundedRectFloat(context, x, y, w, BAR_HEIGHT, 0.0f,
                    SystemTheme.fade(SystemTheme.surface(), alpha * 0.72f));
        }

        String[][] hints;
        if (bindingActive) {
            hints = HINTS_BINDING;
        } else if (searchOpen) {
            hints = HINTS_SEARCH;
        } else if (modulePage) {
            hints = HINTS_MODULES;
        } else {
            hints = HINTS_SUBPAGE;
        }

        // Reserve 18px on the right to clear the bottom-right resize grip
        float maxRight = x + w - 18.0f;
        float curX = x + 9.0f;
        float chipH = 12.0f;
        float chipY = y + (BAR_HEIGHT - chipH) * 0.5f;
        float textY = chipY + 3.0f;

        int chipBg = opticume
                ? ColorUtils.interpolateColor(SystemTheme.elevated(), accent, 0.16f)
                : SystemTheme.elevated();
        int chipBorder = opticume
                ? ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.32f)
                : SystemTheme.border();
        int keyCol = opticume ? ColorUtils.interpolateColor(SystemTheme.foreground(), accent, 0.25f) : SystemTheme.foreground();
        int labelCol = SystemTheme.mutedFg();

        context.enableScissor(Math.round(x), Math.round(y), Math.round(x + w - 14.0f), Math.round(y + BAR_HEIGHT));
        try {
            for (int i = 0; i < hints.length; i++) {
                String keyText = hints[i][0];
                String actionText = hints[i][1];
                float keyW = Render2DHelper.getTextWidth(keyText, 0.62f) + 8.0f;
                float actionW = Render2DHelper.getTextWidth(actionText, 0.64f);
                float totalEntryW = keyW + 4.0f + actionW;

                if (curX + totalEntryW > maxRight) {
                    break;
                }

                Render2DHelper.drawRoundedRectFloat(context, curX, chipY, keyW, chipH, 3.0f,
                        SystemTheme.fade(chipBg, alpha * 0.92f));
                Render2DHelper.drawRoundedOutlineFloat(context, curX, chipY, keyW, chipH, 3.0f, 0.8f,
                        SystemTheme.fade(chipBorder, alpha * 0.88f));
                Render2DHelper.drawScaledText(context, keyText, curX + 4.0f, textY,
                        SystemTheme.fade(keyCol, alpha), 0.62f, false);

                Render2DHelper.drawScaledText(context, actionText, curX + keyW + 4.0f, textY,
                        SystemTheme.fade(labelCol, alpha * 0.90f), 0.64f, false);

                curX += totalEntryW + 10.0f;
            }
        } finally {
            context.disableScissor();
        }
    }
}
