package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Tooltip and macOS Dock floating label renderer for {@link ClickGuiScreen}.
 */
final class ClickGuiTooltipRenderer {
    private ClickGuiTooltipRenderer() {
    }

    static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    static void renderDockTooltip(GuiGraphicsExtractor context, String dockTooltipLabel, float dockTooltipY,
                                  float rightX, float winY, float winH, float alpha) {
        float tw = Render2DHelper.getTextWidth(dockTooltipLabel, 0.78f) + 12.0f;
        float th = 16.0f;
        float dx = rightX + 5.0f;
        float dy = Mth.clamp(dockTooltipY - th * 0.5f, winY + 4.0f, winY + winH - th - 4.0f);
        Render2DHelper.drawGlow(context, dx, dy + 1.0f, tw, th, 6.0f, SystemTheme.fade(0xFF000000, alpha * 0.55f));
        Render2DHelper.drawRoundedRectFloat(context, dx, dy, tw, th, 5.0f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.96f));
        Render2DHelper.drawRoundedOutlineFloat(context, dx, dy, tw, th, 5.0f, 0.9f,
                ColorUtils.withAlphaFactor(ThemeManager.getInstance().getAccentColor(0), alpha * 0.75f));
        Render2DHelper.drawScaledText(context, dockTooltipLabel, dx + 6.0f, dy + 4.5f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.78f, false);
    }

    static void renderTooltip(GuiGraphicsExtractor context, String title, String desc,
                              int mouseX, int mouseY, int screenW, int screenH, float alpha) {
        float maxW = 200.0f;
        float maxTextW = maxW - 14.0f;

        List<String> lines = new ArrayList<>();
        if (desc != null && !desc.isEmpty()) {
            String[] words = desc.split(" ");
            StringBuilder sb = new StringBuilder();
            for (String w : words) {
                String test = sb.length() == 0 ? w : sb + " " + w;
                if (Render2DHelper.getTextWidth(test, 0.70f) > maxTextW) {
                    if (sb.length() > 0) {
                        lines.add(sb.toString());
                        sb.setLength(0);
                    }
                    sb.append(w);
                } else {
                    sb = new StringBuilder(test);
                }
            }
            if (sb.length() > 0) lines.add(sb.toString());
        }
        if (lines.isEmpty()) lines.add(desc != null ? desc : "");

        float longestLineW = 0.0f;
        for (String line : lines) {
            longestLineW = Math.max(longestLineW, Render2DHelper.getTextWidth(line, 0.70f));
        }

        float tw = Math.min(maxW, Math.max(Render2DHelper.getTextWidth(title, 0.80f), longestLineW) + 14.0f);
        float th = 18.0f + lines.size() * 9.5f;
        float tx = Math.min(screenW - tw - 6.0f, Math.max(6.0f, mouseX + 10.0f));
        float ty = Math.min(screenH - th - 6.0f, Math.max(6.0f, mouseY + 12.0f));

        Render2DHelper.drawRoundedRectFloat(context, tx, ty, tw, th, 6.0f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.96f));
        Render2DHelper.drawRoundedOutlineFloat(context, tx, ty, tw, th, 6.0f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(title, 0.80f, tw - 12.0f),
                tx + 7.0f, ty + 5.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.80f, false);

        for (int i = 0; i < lines.size(); i++) {
            Render2DHelper.drawScaledText(context, lines.get(i),
                    tx + 7.0f, ty + 16.0f + i * 9.5f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.70f, false);
        }
    }
}
