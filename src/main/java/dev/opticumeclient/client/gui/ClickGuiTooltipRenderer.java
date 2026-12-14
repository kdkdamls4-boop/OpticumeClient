package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.modules.visuals.CustomFontModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tooltip and macOS Dock floating label renderer for {@link ClickGuiScreen}
 * with bounded word-wrap caching (zero {@code split(" ")} per frame), smooth fade/scale animation,
 * and {@link ClickGuiStyle} visual differentiation.
 */
public final class ClickGuiTooltipRenderer {
    @FunctionalInterface
    public interface TextWidthMeasurer {
        float measure(String text);
    }

    private static final int MAX_WRAP_CACHE = 16;

    private record WrapKey(String desc, int maxWidthBits, String fontStyle, int fontScaleBits) {
    }

    private record WrapEntry(List<String> lines, float longestLineW) {
    }

    private static final Map<WrapKey, WrapEntry> WRAP_CACHE = new LinkedHashMap<>(24, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<WrapKey, WrapEntry> eldest) {
            return size() > MAX_WRAP_CACHE;
        }
    };

    private static float tooltipAnim = 0.0f;
    private static String lastTitle = null;
    private static String lastDesc = null;
    private static int lastMouseX = 0;
    private static int lastMouseY = 0;

    private static float dockAnim = 0.0f;
    private static String lastDockLabel = null;
    private static float smoothedDockY = 0.0f;

    private ClickGuiTooltipRenderer() {
    }

    static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    static void resetAnimations() {
        tooltipAnim = 0.0f;
        lastTitle = null;
        lastDesc = null;
        dockAnim = 0.0f;
        lastDockLabel = null;
        smoothedDockY = 0.0f;
    }

    static void renderDockTooltip(GuiGraphicsExtractor context, String dockTooltipLabel, float dockTooltipY,
                                  float rightX, float winY, float winH, float alpha) {
        renderDockTooltip(context, dockTooltipLabel, dockTooltipY, rightX, winY, winH, 0.016f, alpha);
    }

    static void renderDockTooltip(GuiGraphicsExtractor context, String dockTooltipLabel, float dockTooltipY,
                                  float rightX, float winY, float winH, float dt, float alpha) {
        boolean active = dockTooltipLabel != null && !dockTooltipLabel.isEmpty();
        if (active) {
            if (dockAnim <= 0.02f || !Objects.equals(lastDockLabel, dockTooltipLabel)) {
                if (dockAnim <= 0.02f) {
                    smoothedDockY = dockTooltipY;
                }
            }
            lastDockLabel = dockTooltipLabel;
        }

        float rate = 1.0f - (float) Math.exp(-18.0f * Math.max(0.0001f, dt));
        dockAnim += ((active ? 1.0f : 0.0f) - dockAnim) * rate;
        if (active) {
            smoothedDockY += (dockTooltipY - smoothedDockY) * rate;
        }
        if (dockAnim <= 0.01f || lastDockLabel == null) {
            if (!active) {
                dockAnim = 0.0f;
                lastDockLabel = null;
            }
            return;
        }

        float a = alpha * Mth.clamp(dockAnim, 0.0f, 1.0f);
        float tw = Render2DHelper.getTextWidth(lastDockLabel, 0.78f) + 12.0f;
        float th = 16.0f;
        float dx = rightX + 5.0f + (1.0f - dockAnim) * -4.0f;
        float dy = Mth.clamp(smoothedDockY - th * 0.5f, winY + 4.0f, winY + winH - th - 4.0f);
        boolean opticume = SystemTheme.isOpticumeStyle();
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_BORDERS, 0);

        if (opticume) {
            Render2DHelper.drawGlow(context, dx, dy + 1.0f, tw, th, 6.0f, SystemTheme.fade(0xFF000000, a * 0.55f));
            Render2DHelper.drawRoundedRectFloat(context, dx, dy, tw, th, 5.0f, SystemTheme.fade(SystemTheme.bg(), a * 0.94f));
            Render2DHelper.drawRoundedOutlineFloat(context, dx, dy, tw, th, 5.0f, 0.9f,
                    ColorUtils.withAlphaFactor(accent, a * 0.78f));
        } else {
            Render2DHelper.drawRoundedRectFloat(context, dx, dy, tw, th, 5.0f, SystemTheme.fade(SystemTheme.bg(), a * 0.97f));
            Render2DHelper.drawRoundedOutlineFloat(context, dx, dy, tw, th, 5.0f, 0.9f,
                    SystemTheme.fade(SystemTheme.border(), a));
        }
        Render2DHelper.drawScaledText(context, lastDockLabel, dx + 6.0f, dy + 4.5f,
                SystemTheme.fade(SystemTheme.foreground(), a), 0.78f, false);
    }

    static void renderTooltip(GuiGraphicsExtractor context, String title, String desc,
                              int mouseX, int mouseY, int screenW, int screenH, float alpha) {
        renderTooltip(context, title, desc, mouseX, mouseY, screenW, screenH, 0.016f, alpha);
    }

    static void renderTooltip(GuiGraphicsExtractor context, String title, String desc,
                              int mouseX, int mouseY, int screenW, int screenH, float dt, float alpha) {
        boolean active = title != null && desc != null;
        if (active) {
            lastTitle = title;
            lastDesc = desc;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }

        float rate = 1.0f - (float) Math.exp(-20.0f * Math.max(0.0001f, dt));
        tooltipAnim += ((active ? 1.0f : 0.0f) - tooltipAnim) * rate;
        if (tooltipAnim <= 0.01f || lastTitle == null || lastDesc == null) {
            if (!active) {
                tooltipAnim = 0.0f;
                lastTitle = null;
                lastDesc = null;
            }
            return;
        }

        float maxW = 200.0f;
        float maxTextW = maxW - 14.0f;
        WrapEntry wrapped = getOrWrap(lastDesc, maxTextW);
        List<String> lines = wrapped.lines();

        float tw = Math.min(maxW, Math.max(Render2DHelper.getTextWidth(lastTitle, 0.80f), wrapped.longestLineW()) + 14.0f);
        float th = 18.0f + lines.size() * 9.5f;
        float tx = Math.min(screenW - tw - 6.0f, Math.max(6.0f, lastMouseX + 10.0f));
        float ty = Math.min(screenH - th - 6.0f, Math.max(6.0f, lastMouseY + 12.0f));

        float a = alpha * Mth.clamp(tooltipAnim, 0.0f, 1.0f);
        float sc = Mth.lerp(tooltipAnim, 0.96f, 1.0f);
        float cx = tx + tw * 0.5f;
        float cy = ty + th * 0.5f;

        boolean opticume = SystemTheme.isOpticumeStyle();
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_BORDERS, 0);

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.scale(sc, sc);
        pose.translate(-cx, -cy);
        try {
            if (opticume) {
                Render2DHelper.drawGlow(context, tx, ty + 2.0f, tw, th, 7.0f,
                        SystemTheme.fade(0xFF000000, a * 0.50f));
                Render2DHelper.drawRoundedRectFloat(context, tx, ty, tw, th, 6.0f,
                        SystemTheme.fade(SystemTheme.bg(), a * 0.92f));
                Render2DHelper.drawRoundedOutlineFloat(context, tx, ty, tw, th, 6.0f, 1.0f,
                        SystemTheme.fade(ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.42f), a));
            } else {
                Render2DHelper.drawRoundedRectFloat(context, tx, ty, tw, th, 6.0f,
                        SystemTheme.fade(SystemTheme.bg(), a * 0.97f));
                Render2DHelper.drawRoundedOutlineFloat(context, tx, ty, tw, th, 6.0f, 1.0f,
                        SystemTheme.fade(SystemTheme.border(), a));
            }
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(lastTitle, 0.80f, tw - 12.0f),
                    tx + 7.0f, ty + 5.0f, SystemTheme.fade(SystemTheme.foreground(), a), 0.80f, false);

            for (int i = 0; i < lines.size(); i++) {
                Render2DHelper.drawScaledText(context, lines.get(i),
                        tx + 7.0f, ty + 16.0f + i * 9.5f, SystemTheme.fade(SystemTheme.mutedFg(), a), 0.70f, false);
            }
        } finally {
            pose.popMatrix();
        }
    }

    private static WrapEntry getOrWrap(String desc, float maxTextW) {
        CustomFontModule customFont = CustomFontModule.getInstance();
        String fontStyle = (customFont != null && customFont.isEnabled()) ? customFont.getFontStyle() : "Vanilla";
        float fontScale = (customFont != null && customFont.isEnabled()) ? customFont.getFontScale() : 1.0f;
        WrapKey key = new WrapKey(desc, Float.floatToIntBits(maxTextW), fontStyle, Float.floatToIntBits(fontScale));

        WrapEntry cached = WRAP_CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        List<String> lines = wrapLines(desc, maxTextW, s -> Render2DHelper.getTextWidth(s, 0.70f));
        float longestLineW = 0.0f;
        for (int i = 0, n = lines.size(); i < n; i++) {
            longestLineW = Math.max(longestLineW, Render2DHelper.getTextWidth(lines.get(i), 0.70f));
        }

        WrapEntry entry = new WrapEntry(lines, longestLineW);
        WRAP_CACHE.put(key, entry);
        return entry;
    }

    /**
     * Pure-Java word-wrap with binary character splitting for words exceeding {@code maxTextW}
     * and explicit newline support.
     */
    public static List<String> wrapLines(String desc, float maxTextW, TextWidthMeasurer measurer) {
        if (desc == null || desc.isEmpty()) {
            return List.of("");
        }
        TextWidthMeasurer measure = measurer != null ? measurer : s -> s != null ? s.length() * 6.0f : 0.0f;
        float safeMaxW = Math.max(8.0f, maxTextW);

        List<String> lines = new ArrayList<>();
        StringBuilder lineBuf = new StringBuilder();
        int len = desc.length();
        int lineStart = 0;

        while (lineStart <= len) {
            int nl = desc.indexOf('\n', lineStart);
            int lineEnd = (nl >= 0) ? nl : len;

            int pos = lineStart;
            while (pos < lineEnd) {
                int space = desc.indexOf(' ', pos);
                int wordEnd = (space >= 0 && space < lineEnd) ? space : lineEnd;
                String word = desc.substring(pos, wordEnd);
                pos = (space >= 0 && space < lineEnd) ? (space + 1) : lineEnd;

                if (word.isEmpty()) {
                    continue;
                }

                if (lineBuf.length() > 0) {
                    int prevLen = lineBuf.length();
                    lineBuf.append(' ').append(word);
                    if (measure.measure(lineBuf.toString()) <= safeMaxW) {
                        continue;
                    }
                    lineBuf.setLength(prevLen);
                    lines.add(lineBuf.toString());
                    lineBuf.setLength(0);
                }

                if (measure.measure(word) <= safeMaxW) {
                    lineBuf.append(word);
                } else {
                    appendSplitLongWord(word, safeMaxW, measure, lines, lineBuf);
                }
            }

            if (nl >= 0) {
                lines.add(lineBuf.toString());
                lineBuf.setLength(0);
                lineStart = nl + 1;
                if (lineStart == len) {
                    lines.add("");
                    break;
                }
            } else {
                break;
            }
        }

        if (lineBuf.length() > 0) {
            lines.add(lineBuf.toString());
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return Collections.unmodifiableList(lines);
    }

    private static void appendSplitLongWord(String word, float maxTextW, TextWidthMeasurer measure,
                                            List<String> lines, StringBuilder lineBuf) {
        int start = 0;
        int wLen = word.length();
        while (start < wLen) {
            if (measure.measure(word.substring(start)) <= maxTextW) {
                lineBuf.append(word, start, wLen);
                break;
            }
            int lo = start + 1;
            int hi = wLen;
            int best = lo;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                if (mid < wLen && Character.isLowSurrogate(word.charAt(mid)) && mid > start + 1) {
                    mid--;
                }
                if (mid <= start) {
                    mid = start + 1;
                }
                if (measure.measure(word.substring(start, mid)) <= maxTextW) {
                    best = mid;
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            if (best < wLen && Character.isHighSurrogate(word.charAt(best - 1)) && Character.isLowSurrogate(word.charAt(best))) {
                if (best - 1 > start) {
                    best--;
                } else {
                    best++;
                }
            }
            best = Math.max(start + 1, Math.min(wLen, best));
            lines.add(word.substring(start, best));
            start = best;
        }
    }
}
