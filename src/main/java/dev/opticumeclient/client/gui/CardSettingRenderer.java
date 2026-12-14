package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.setting.BindSetting;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.GroupSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.RunSetting;
import dev.opticumeclient.client.setting.Setting;
import dev.opticumeclient.client.setting.TextSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Renders and handles clicks for all {@link Setting} control types inside {@link SystemModuleCard},
 * including zero-boxing animation maps, smooth {@link ColorSetting}/{@link ModeSetting} popovers,
 * and collapsible {@link GroupSetting} hierarchies.
 */
final class CardSettingRenderer {
    static final float SEG_CELL_H = 17.0f;
    static final float GROUP_HEADER_H = 20.0f;

    private CardSettingRenderer() {
    }

    static float getSettingHeight(SystemModuleCard card, Setting<?> s, float innerW) {
        if (s instanceof BooleanSetting) return 16.0f;
        if (s instanceof BindSetting) return 18.0f;
        if (s instanceof NumberSetting) return 24.0f;
        if (s instanceof RunSetting) return 18.0f;
        if (s instanceof TextSetting) return 20.0f;
        if (s instanceof ModeSetting ms) {
            List<String> modes = ms.getModes();
            if (modes.size() <= 6) {
                int cols = computeSegmentedCols(modes, innerW);
                int rows = Math.max(1, (modes.size() + cols - 1) / cols);
                return 13.0f + rows * SEG_CELL_H + 2.0f;
            }
            float anim = card.getSubExpandAnim(ms);
            if (anim <= 0.002f) {
                return 18.0f;
            }
            int cols = computeSegmentedCols(modes, innerW);
            int rows = Math.max(1, (modes.size() + cols - 1) / cols);
            float extraH = 0.5f + rows * SEG_CELL_H + 2.0f;
            return 18.0f + extraH * anim;
        }
        if (s instanceof MultiBoxSetting mbs) {
            List<String> opts = mbs.getOptions();
            int cols = computeSegmentedCols(opts, innerW);
            int rows = Math.max(1, (opts.size() + cols - 1) / cols);
            return 13.0f + rows * SEG_CELL_H + 2.0f;
        }
        if (s instanceof ColorSetting cs) {
            float anim = card.getSubExpandAnim(cs);
            return anim <= 0.002f ? 18.0f : 18.0f + 106.0f * anim;
        }
        if (s instanceof GroupSetting gs) {
            float anim = card.getSubExpandAnim(gs);
            if (anim <= 0.002f) {
                return GROUP_HEADER_H;
            }
            float childInnerW = Math.max(60.0f, innerW - 7.0f);
            float bodyH = computeGroupBodyHeight(card, gs, childInnerW);
            return GROUP_HEADER_H + bodyH * anim;
        }
        return 16.0f;
    }

    private static float computeGroupBodyHeight(SystemModuleCard card, GroupSetting gs, float childInnerW) {
        List<Setting<?>> children = gs.getChildren();
        float bodyH = 4.0f;
        boolean any = false;
        for (int i = 0, n = children.size(); i < n; i++) {
            Setting<?> child = children.get(i);
            if (!child.isVisible()) continue;
            any = true;
            bodyH += getSettingHeight(card, child, childInnerW) + SystemModuleCard.SETTING_GAP;
        }
        return any ? bodyH : 0.0f;
    }

    static int computeSegmentedCols(List<String> options, float width) {
        int n = options.size();
        if (n <= 1) return 1;
        if (n == 2) return 2;
        float widest = 0.0f;
        for (int i = 0; i < n; i++) {
            widest = Math.max(widest, Render2DHelper.getTextWidth(options.get(i), 0.68f) + 14.0f);
        }
        widest = Math.max(widest, 36.0f);
        int fit = Math.max(1, Math.min(n, (int) (width / widest)));
        fit = Math.min(fit, 3);
        int rows = (n + fit - 1) / fit;
        return Math.max(1, (n + rows - 1) / rows);
    }

    static void renderSetting(
            SystemModuleCard card,
            GuiGraphicsExtractor context,
            float dt,
            Setting<?> s,
            float sx,
            float sy,
            float sw,
            float mouseX,
            float mouseY,
            float alpha,
            int accent,
            ClickGuiScreen host,
            ClickGuiScreen.HoverTarget outHover,
            Map<BooleanSetting, float[]> boolAnims,
            Map<NumberSetting, float[]> sliderVisual,
            Map<Setting<?>, float[]> segCellAnims,
            Map<RunSetting, float[]> runAnims
    ) {
        float labelScale = 0.76f;

        if (!(s instanceof GroupSetting)) {
            if (SystemModuleCard.isInside(mouseX, mouseY, sx, sy, sw, getSettingHeight(card, s, sw))
                    && s.getDescription() != null && !s.getDescription().isBlank()) {
                outHover.title = s.getName();
                outHover.description = s.getDescription();
            }
        }

        if (s instanceof BooleanSetting bs) {
            float[] animState = boolAnims.get(bs);
            if (animState == null) {
                animState = new float[]{bs.isEnabled() ? 1.0f : 0.0f};
                boolAnims.put(bs, animState);
            }
            float anim = animState[0];
            anim += ((bs.isEnabled() ? 1.0f : 0.0f) - anim) * (1.0f - (float) Math.exp(-16.0f * dt));
            animState[0] = anim;

            boolean hov = SystemModuleCard.isInside(mouseX, mouseY, sx, sy, sw, 16.0f);
            String label = Render2DHelper.trimToWidth(bs.getName(), labelScale, sw - 20.0f);
            Render2DHelper.drawScaledText(context, label, sx, sy + 4.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);

            float boxS = 12.5f;
            float bx = sx + sw - boxS;
            float by = sy + 1.5f;
            int offBox = ColorUtils.withAlpha(accent, hov ? 64 : 46);
            int boxCol = ColorUtils.interpolateColor(offBox, accent, anim);
            Render2DHelper.drawRoundedRectFloat(context, bx, by, boxS, boxS, 3.6f,
                    ColorUtils.withAlphaFactor(boxCol, alpha));
            if (anim > 0.05f) {
                Render2DHelper.drawCircle(context, bx + boxS * 0.5f, by + boxS * 0.5f, 2.3f * anim,
                        ColorUtils.rgba(255, 255, 255, Math.round(255.0f * alpha * anim)));
            }
            return;
        }

        if (s instanceof NumberSetting ns) {
            double range = Math.max(1.0E-6, ns.getMax() - ns.getMin());
            float targetFrac = (float) Mth.clamp((ns.getValue() - ns.getMin()) / range, 0.0, 1.0);
            float[] visState = sliderVisual.get(ns);
            if (visState == null) {
                visState = new float[]{targetFrac};
                sliderVisual.put(ns, visState);
            }
            float vis = visState[0];
            vis += (targetFrac - vis) * (1.0f - (float) Math.exp(-20.0f * dt));
            visState[0] = vis;

            String valStr = ns.getFormattedValue();
            float valW = Render2DHelper.getTextWidth(valStr, 0.74f);
            String label = Render2DHelper.trimToWidth(ns.getName(), labelScale, sw - valW - 8.0f);
            Render2DHelper.drawScaledText(context, label, sx, sy + 1.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);
            Render2DHelper.drawScaledText(context, valStr, sx + sw - valW, sy + 1.0f,
                    ColorUtils.withAlphaFactor(accent, alpha), 0.74f, false);

            float trackY = sy + 14.5f;
            float trackH = 2.6f;
            boolean hov = SystemModuleCard.isInside(mouseX, mouseY, sx - 2.0f, trackY - 5.0f, sw + 4.0f, 12.0f);
            int trackBase = SystemTheme.isDark() ? 0xFFFFFFFF : 0xFF0A0A0A;
            int trackBg = ColorUtils.withAlpha(ColorUtils.interpolateColor(trackBase, accent, 0.14f),
                    Math.round((SystemTheme.isDark() ? 24 : 32) * alpha));
            Render2DHelper.drawRoundedRectFloat(context, sx, trackY, sw, trackH, trackH * 0.5f, trackBg);
            float fillW = Math.max(0.0f, sw * vis);
            if (fillW > 0.8f) {
                Render2DHelper.drawRoundedRectFloat(context, sx, trackY, fillW, trackH, trackH * 0.5f,
                        ColorUtils.withAlphaFactor(accent, alpha));
            }
            float knobR = hov ? 3.5f : 2.9f;
            float kx = Mth.clamp(sx + fillW, sx + knobR, sx + sw - knobR);
            float ky = trackY + trackH * 0.5f;
            Render2DHelper.drawCircle(context, kx, ky, knobR + 0.8f,
                    SystemTheme.fade(SystemTheme.sliderKnobBorder(), alpha));
            Render2DHelper.drawCircle(context, kx, ky, knobR,
                    ColorUtils.rgba(255, 255, 255, Math.round(255.0f * alpha)));
            return;
        }

        if (s instanceof ModeSetting ms) {
            String curMode = ms.getMode() != null ? ms.getMode() : "";
            List<String> modes = ms.getModes();
            float curW = Render2DHelper.getTextWidth(curMode, 0.72f);
            String label = Render2DHelper.trimToWidth(ms.getName(), labelScale, Math.max(24.0f, sw - curW - 8.0f));
            Render2DHelper.drawScaledText(context, label, sx, sy + 1.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);

            if (modes.size() <= 6) {
                Render2DHelper.drawScaledText(context, curMode, sx + sw - curW, sy + 1.0f,
                        ColorUtils.withAlphaFactor(accent, alpha), 0.72f, false);
                renderSegmentedGrid(context, dt, ms, modes, ms.getIndex(),
                        sx, sy + 13.0f, sw, mouseX, mouseY, alpha, accent, true, segCellAnims);
            } else {
                float chipW = Math.min(sw * 0.58f, Math.max(46.0f, curW + 18.0f));
                float chipX = sx + sw - chipW;
                boolean open = card.isLargeModeExpanded(ms);
                float anim = card.getSubExpandAnim(ms);
                int chipAlpha = Math.round(30.0f + 26.0f * anim);
                float outlineFactor = 0.45f + 0.45f * anim;
                Render2DHelper.drawRoundedRectFloat(context, chipX, sy + 0.5f, chipW, 15.0f, 4.5f,
                        ColorUtils.withAlphaFactor(ColorUtils.withAlpha(accent, chipAlpha), alpha));
                Render2DHelper.drawRoundedOutlineFloat(context, chipX, sy + 0.5f, chipW, 15.0f, 4.5f, 0.9f,
                        ColorUtils.withAlphaFactor(accent, alpha * outlineFactor));
                Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(curMode, 0.68f, chipW - 14.0f),
                        chipX + 5.0f, sy + 4.5f, ColorUtils.withAlphaFactor(accent, alpha), 0.68f, false);
                Render2DHelper.drawScaledText(context, open ? "▲" : "▼", chipX + chipW - 9.0f, sy + 4.5f,
                        ColorUtils.withAlphaFactor(accent, alpha * 0.8f), 0.58f, false);
                if (anim > 0.01f) {
                    int cols = computeSegmentedCols(modes, sw);
                    int rows = Math.max(1, (modes.size() + cols - 1) / cols);
                    float extraH = 0.5f + rows * SEG_CELL_H + 2.0f;
                    float gridAlpha = alpha * Mth.clamp(anim, 0.0f, 1.0f);
                    float slideY = (1.0f - anim) * -3.0f;
                    boolean clip = anim < 0.995f;
                    if (clip) {
                        int scY1 = Math.round(sy + 18.0f);
                        int scY2 = Math.max(scY1, Math.round(sy + 18.0f + extraH * anim + 1.0f));
                        context.enableScissor(Math.round(sx - 1.0f), scY1, Math.round(sx + sw + 1.0f), scY2);
                    }
                    try {
                        renderSegmentedGrid(context, dt, ms, modes, ms.getIndex(),
                                sx, sy + 18.5f + slideY, sw, mouseX, mouseY, gridAlpha, accent, true, segCellAnims);
                    } finally {
                        if (clip) {
                            context.disableScissor();
                        }
                    }
                }
            }
            return;
        }

        if (s instanceof MultiBoxSetting mbs) {
            List<String> opts = mbs.getOptions();
            int onCount = 0;
            for (int i = 0, n = opts.size(); i < n; i++) {
                if (mbs.isEnabled(opts.get(i))) onCount++;
            }
            String countStr = onCount + "/" + opts.size();
            float cntW = Render2DHelper.getTextWidth(countStr, 0.72f);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(mbs.getName(), labelScale, sw - cntW - 8.0f),
                    sx, sy + 1.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);
            Render2DHelper.drawScaledText(context, countStr, sx + sw - cntW, sy + 1.0f,
                    ColorUtils.withAlphaFactor(accent, alpha), 0.72f, false);

            renderSegmentedGrid(context, dt, mbs, opts, -1,
                    sx, sy + 13.0f, sw, mouseX, mouseY, alpha, accent, false, segCellAnims);
            return;
        }

        if (s instanceof TextSetting ts) {
            float fw = Math.min(110.0f, sw * 0.58f);
            float fx = sx + sw - fw;
            boolean focused = host != null && host.isTextSettingFocused(ts);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(ts.getName(), labelScale, sw - fw - 8.0f),
                    sx, sy + 5.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);
            Render2DHelper.drawRoundedRectFloat(context, fx, sy + 1.0f, fw, 17.0f, 4.5f,
                    ColorUtils.withAlphaFactor(ColorUtils.withAlpha(accent, focused ? 42 : 28), alpha));
            if (focused) {
                Render2DHelper.drawRoundedOutlineFloat(context, fx, sy + 1.0f, fw, 17.0f, 4.5f, 0.9f,
                        ColorUtils.withAlphaFactor(accent, alpha * 0.75f));
            }
            String val = ts.getText();
            String disp = val.isEmpty() && !focused ? ts.getPlaceholder() : val;
            int col = val.isEmpty() && !focused ? SystemTheme.mutedFg() : SystemTheme.foreground();
            String trim = Render2DHelper.trimToWidth(disp, 0.68f, fw - 10.0f);
            Render2DHelper.drawScaledText(context, trim, fx + 5.0f, sy + 6.0f, SystemTheme.fade(col, alpha), 0.68f, false);
            if (focused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                float cx = fx + 5.0f + Render2DHelper.getTextWidth(trim, 0.68f) + 1.0f;
                Render2DHelper.drawRect(context, cx, sy + 4.0f, 1.0f, 10.0f, ColorUtils.withAlphaFactor(accent, alpha));
            }
            return;
        }

        if (s instanceof BindSetting bs) {
            boolean isBindActive = host != null && host.isBindingSettingActive(bs);
            String valStr = isBindActive ? "Press key" : bs.getBindLabel();
            float txtW = Render2DHelper.getTextWidth(valStr, 0.72f);
            float labelMax = Math.max(24.0f, sw - txtW - 18.0f);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(bs.getName(), labelScale, labelMax),
                    sx, sy + 4.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);

            boolean active = isBindActive || bs.isBound();
            boolean hov = SystemModuleCard.isInside(mouseX, mouseY, sx, sy, sw, 18.0f);
            float pulse = isBindActive ? (0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 160.0)) : 1.0f;
            int col = active ? ColorUtils.withAlphaFactor(accent, alpha * pulse)
                    : SystemTheme.fade(hov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha * 0.8f);
            Render2DHelper.drawScaledText(context, valStr, sx + sw - txtW, sy + 4.0f, col, 0.72f, false);
            Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_KEYBOARD_BIG,
                    sx + sw - txtW - 12.0f, sy + 3.0f, 9.0f, 9.0f, col);
            return;
        }

        if (s instanceof RunSetting rs) {
            float[] anim = runAnims.get(rs);
            if (anim == null) {
                anim = new float[2];
                runAnims.put(rs, anim);
            }
            float bw = 46.0f;
            float bh = 16.0f;
            float bx = sx + sw - bw;
            boolean hov = SystemModuleCard.isInside(mouseX, mouseY, bx, sy + 1.0f, bw, bh);
            anim[0] += ((hov ? 1.0f : 0.0f) - anim[0]) * (1.0f - (float) Math.exp(-18.0f * dt));
            anim[1] += (0.0f - anim[1]) * (1.0f - (float) Math.exp(-7.0f * dt));
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(rs.getName(), labelScale, sw - bw - 8.0f),
                    sx, sy + 4.5f, SystemTheme.fade(SystemTheme.foreground(), alpha), labelScale, false);
            int fill = ColorUtils.interpolateColor(accent, 0xFFFFFFFF, Math.min(0.6f, anim[0] * 0.25f + anim[1] * 0.5f));
            Render2DHelper.drawRoundedRectFloat(context, bx, sy + 1.0f, bw, bh, 4.5f,
                    ColorUtils.withAlphaFactor(fill, alpha));
            Render2DHelper.drawCenteredText(context, "Run", bx + bw * 0.5f, sy + 5.0f,
                    SystemTheme.fade(SystemTheme.contrastOn(fill), alpha), false);
            return;
        }

        if (s instanceof ColorSetting cs) {
            CardColorPickerWidget.renderRow(context, cs, sx, sy, sw, labelScale, accent, alpha,
                    card.isColorPickerExpanded(cs), card.getSubExpandAnim(cs));
            return;
        }

        if (s instanceof GroupSetting gs) {
            renderGroupSetting(card, context, dt, gs, sx, sy, sw, mouseX, mouseY, alpha, accent, host, outHover,
                    boolAnims, sliderVisual, segCellAnims, runAnims);
        }
    }

    private static void renderGroupSetting(
            SystemModuleCard card,
            GuiGraphicsExtractor context,
            float dt,
            GroupSetting gs,
            float sx,
            float sy,
            float sw,
            float mouseX,
            float mouseY,
            float alpha,
            int accent,
            ClickGuiScreen host,
            ClickGuiScreen.HoverTarget outHover,
            Map<BooleanSetting, float[]> boolAnims,
            Map<NumberSetting, float[]> sliderVisual,
            Map<Setting<?>, float[]> segCellAnims,
            Map<RunSetting, float[]> runAnims
    ) {
        float anim = card.getSubExpandAnim(gs);
        boolean expanded = gs.isExpanded();
        boolean hovHeader = SystemModuleCard.isInside(mouseX, mouseY, sx, sy, sw, GROUP_HEADER_H);
        if (hovHeader && gs.getDescription() != null && !gs.getDescription().isBlank()) {
            outHover.title = gs.getName();
            outHover.description = gs.getDescription();
        }

        List<Setting<?>> children = gs.getChildren();
        int visibleCount = 0;
        for (int i = 0, n = children.size(); i < n; i++) {
            if (children.get(i).isVisible()) visibleCount++;
        }

        if (!SystemTheme.isOpticumeStyle()) {
            int hdrBg = ColorUtils.interpolateColor(SystemTheme.surface(), SystemTheme.elevated(),
                    Math.min(1.0f, (hovHeader ? 0.55f : 0.0f) + anim * 0.35f));
            int hdrBorder = ColorUtils.interpolateColor(SystemTheme.border(), accent, anim * 0.45f);
            Render2DHelper.drawRoundedRectFloat(context, sx, sy, sw, GROUP_HEADER_H, 5.0f, SystemTheme.fade(hdrBg, alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, sx, sy, sw, GROUP_HEADER_H, 5.0f, 0.85f,
                    SystemTheme.fade(hdrBorder, alpha));
        } else {
            int fill = ColorUtils.withAlpha(accent, Math.round((16.0f + 16.0f * anim + (hovHeader ? 8.0f : 0.0f)) * alpha));
            int hdrBorder = ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.30f + 0.45f * anim);
            Render2DHelper.drawRoundedRectFloat(context, sx, sy, sw, GROUP_HEADER_H, 5.0f, fill);
            Render2DHelper.drawRoundedOutlineFloat(context, sx, sy, sw, GROUP_HEADER_H, 5.0f, 0.85f,
                    SystemTheme.fade(hdrBorder, alpha));
        }

        // Accent bar on left
        int barCol = ColorUtils.interpolateColor(SystemTheme.mutedFg(), accent, 0.45f + 0.55f * anim);
        Render2DHelper.drawRoundedRectFloat(context, sx + 5.0f, sy + (GROUP_HEADER_H - 9.0f) * 0.5f, 2.0f, 9.0f, 1.0f,
                ColorUtils.withAlphaFactor(barCol, alpha));

        String rightMeta = visibleCount + " " + (expanded ? "▲" : "▼");
        float metaW = Render2DHelper.getTextWidth(rightMeta, 0.64f);
        Render2DHelper.drawScaledText(context, rightMeta, sx + sw - metaW - 6.0f, sy + 6.5f,
                ColorUtils.withAlphaFactor(expanded ? accent : SystemTheme.mutedFg(), alpha), 0.64f, false);

        String title = Render2DHelper.trimToWidth(gs.getName(), 0.75f, Math.max(20.0f, sw - metaW - 22.0f));
        int titleCol = ColorUtils.interpolateColor(SystemTheme.foreground(), accent, anim * 0.35f);
        Render2DHelper.drawScaledText(context, title, sx + 10.5f, sy + 6.0f,
                SystemTheme.fade(titleCol, alpha), 0.75f, false);

        if (anim > 0.01f) {
            float childInnerW = Math.max(60.0f, sw - 7.0f);
            float bodyH = computeGroupBodyHeight(card, gs, childInnerW);
            if (bodyH > 0.5f) {
                float childAlpha = alpha * Mth.clamp(anim, 0.0f, 1.0f);
                boolean clip = anim < 0.995f;
                float clipBottom = sy + GROUP_HEADER_H + bodyH * anim;
                if (clip) {
                    int scY1 = Math.round(sy + GROUP_HEADER_H);
                    int scY2 = Math.max(scY1, Math.round(clipBottom + 1.0f));
                    context.enableScissor(Math.round(sx - 1.0f), scY1, Math.round(sx + sw + 1.0f), scY2);
                }
                try {
                    int guideCol = ColorUtils.interpolateColor(SystemTheme.border(), accent, 0.55f * anim);
                    float lineH = Math.max(0.0f, (bodyH - 4.0f) * anim);
                    if (lineH > 0.5f) {
                        Render2DHelper.drawRoundedRectFloat(context, sx + 2.5f, sy + GROUP_HEADER_H + 2.0f,
                                1.2f, lineH, 0.6f, ColorUtils.withAlphaFactor(guideCol, childAlpha));
                    }

                    float cx = sx + 7.0f;
                    float cy = sy + GROUP_HEADER_H + 4.0f;
                    for (int i = 0, n = children.size(); i < n; i++) {
                        Setting<?> child = children.get(i);
                        if (!child.isVisible()) continue;
                        if (clip && cy > clipBottom) break;
                        float ch = getSettingHeight(card, child, childInnerW);
                        renderSetting(card, context, dt, child, cx, cy, childInnerW, mouseX, mouseY,
                                childAlpha, accent, host, outHover, boolAnims, sliderVisual, segCellAnims, runAnims);
                        cy += ch + SystemModuleCard.SETTING_GAP;
                    }
                } finally {
                    if (clip) {
                        context.disableScissor();
                    }
                }
            }
        }
    }

    private static void renderSegmentedGrid(
            GuiGraphicsExtractor context,
            float dt,
            Setting<?> setting,
            List<String> options,
            int selectedModeIndex,
            float sx,
            float gridTopY,
            float sw,
            float mouseX,
            float mouseY,
            float alpha,
            int accent,
            boolean isMode,
            Map<Setting<?>, float[]> segCellAnims
    ) {
        if (options.isEmpty()) return;
        int cols = computeSegmentedCols(options, sw);
        int rows = Math.max(1, (options.size() + cols - 1) / cols);
        float cellW = sw / cols;
        float totalH = rows * SEG_CELL_H;

        int containerBase = SystemTheme.isDark() ? 0xFFFFFFFF : 0xFF0A0A0A;
        int containerCol = isMode
                ? ColorUtils.withAlpha(accent, Math.round(30.0f * alpha))
                : ColorUtils.withAlpha(ColorUtils.interpolateColor(containerBase, accent, 0.14f),
                        Math.round((SystemTheme.isDark() ? 16.0f : 22.0f) * alpha));
        Render2DHelper.drawRoundedRectFloat(context, sx, gridTopY, sw, totalH, 5.0f, containerCol);

        float[] anims = segCellAnims.get(setting);
        if (anims == null || anims.length != options.size()) {
            anims = new float[options.size()];
            segCellAnims.put(setting, anims);
        }

        MultiBoxSetting mbs = setting instanceof MultiBoxSetting m ? m : null;
        float rate = 1.0f - (float) Math.exp(-18.0f * dt);

        for (int i = 0; i < options.size(); i++) {
            String opt = options.get(i);
            boolean active = isMode ? (i == selectedModeIndex) : (mbs != null && mbs.isEnabled(opt));
            anims[i] += ((active ? 1.0f : 0.0f) - anims[i]) * rate;

            float cx = sx + (i % cols) * cellW;
            float cy = gridTopY + (i / cols) * SEG_CELL_H;
            boolean hov = SystemModuleCard.isInside(mouseX, mouseY, cx, cy, cellW, SEG_CELL_H);

            float on = anims[i];
            if (on > 0.01f) {
                float pad = 1.2f;
                float bx = cx + pad;
                float by = cy + pad;
                float bw = cellW - pad * 2.0f;
                float bh = SEG_CELL_H - pad * 2.0f;
                float r = 4.2f;

                Render2DHelper.drawRoundedRectFloat(context, bx, by, bw, bh, r,
                        ColorUtils.withAlpha(accent, Math.round(36.0f * alpha * on)));
                int clearBot = ColorUtils.withAlpha(accent, 0);
                int glowBot = ColorUtils.withAlpha(accent, Math.round(74.0f * alpha * on));
                Render2DHelper.drawGradientRoundedRectFloat(context, bx, by, bw, bh, r,
                        clearBot, glowBot, glowBot, clearBot);

                Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GLOW,
                        bx + bw * 0.05f, by + bh * 0.45f, bw * 0.9f, bh * 0.85f,
                        ColorUtils.withAlpha(accent, Math.round(62.0f * alpha * on)));

                drawOpenOutline(context, bx, by, bw, bh, r, ColorUtils.withAlpha(accent, Math.round(255.0f * alpha * on)));
            }

            int idleText = hov ? SystemTheme.foreground() : SystemTheme.mutedFg();
            int txtCol = ColorUtils.interpolateColor(idleText, accent, on);
            String trim = Render2DHelper.trimToWidth(opt, 0.68f, cellW - 7.0f);
            float tw = Render2DHelper.getTextWidth(trim, 0.68f);
            Render2DHelper.drawScaledText(context, trim, cx + (cellW - tw) * 0.5f, cy + (SEG_CELL_H - 6.5f) * 0.5f,
                    ColorUtils.withAlphaFactor(txtCol, alpha), 0.68f, false);
        }
    }

    private static void drawOpenOutline(GuiGraphicsExtractor context, float x, float y, float w, float h, float r, int color) {
        int baseA = (color >>> 24) & 0xFF;
        if (baseA <= 2) return;
        int topClear = ColorUtils.withAlpha(color, 0);
        Render2DHelper.drawGradientRoundedOutlineFloat(context, x, y, w, h, r, 0.85f, topClear, color, color, topClear);
    }

    static boolean handleSettingClick(SystemModuleCard card, Setting<?> s, double mx, double my,
                                      float sx, float sy, float sw, int button, ClickGuiScreen host,
                                      Map<RunSetting, float[]> runAnims) {
        if (s instanceof GroupSetting gs) {
            if (my <= sy + GROUP_HEADER_H) {
                host.setFocusedTextSetting(null, null);
                if (button == 0 || button == 1) {
                    gs.toggleExpanded();
                    return true;
                }
                return false;
            }
            if (gs.isExpanded() && card.getSubExpandAnim(gs) > 0.5f) {
                float cx = sx + 7.0f;
                float cw = Math.max(60.0f, sw - 7.0f);
                float cy = sy + GROUP_HEADER_H + 4.0f;
                List<Setting<?>> children = gs.getChildren();
                for (int i = 0, n = children.size(); i < n; i++) {
                    Setting<?> child = children.get(i);
                    if (!child.isVisible()) continue;
                    float ch = getSettingHeight(card, child, cw);
                    if (SystemModuleCard.isInside(mx, my, cx, cy, cw, ch)) {
                        return handleSettingClick(card, child, mx, my, cx, cy, cw, button, host, runAnims);
                    }
                    cy += ch + SystemModuleCard.SETTING_GAP;
                }
            }
            host.setFocusedTextSetting(null, null);
            return false;
        }

        if (!(s instanceof TextSetting)) {
            host.setFocusedTextSetting(null, null);
        }

        if (s instanceof BindSetting bs) {
            if (button == 1) {
                bs.setValue(BindSetting.UNBOUND);
                host.setBindingSettingActive(null);
            } else if (button == 0) {
                host.setBindingSettingActive(host.isBindingSettingActive(bs) ? null : bs);
            }
            return true;
        }
        if (s instanceof BooleanSetting bs && button == 0) {
            bs.toggle();
            return true;
        }
        if (s instanceof NumberSetting ns && button == 0) {
            host.startSliderDrag(ns, sx, sw);
            updateSliderValue(ns, mx, sx, sw);
            return true;
        }
        if (s instanceof RunSetting rs && button == 0) {
            float[] anim = runAnims.get(rs);
            if (anim == null) {
                anim = new float[2];
                runAnims.put(rs, anim);
            }
            anim[1] = 1.0f;
            rs.run();
            return true;
        }
        if (s instanceof TextSetting ts && button == 0) {
            float fw = Math.min(110.0f, sw * 0.58f);
            float fx = sx + sw - fw;
            if (mx >= fx) {
                host.setFocusedTextSetting(card.module, host.isTextSettingFocused(ts) ? null : ts);
                return true;
            }
            host.setFocusedTextSetting(null, null);
            return false;
        }
        if (s instanceof ModeSetting ms) {
            if (button == 1) {
                ms.cycle(false);
                return true;
            }
            if (button == 0) {
                List<String> modes = ms.getModes();
                if (modes.size() <= 6) {
                    return clickSegmentedGrid(modes, sx, sy + 13.0f, sw, mx, my, idx -> ms.setMode(modes.get(idx)));
                } else {
                    if (my <= sy + 17.0f) {
                        card.toggleExpandedLargeMode(ms);
                        return true;
                    }
                    if (card.isLargeModeExpanded(ms) && card.getSubExpandAnim(ms) > 0.5f) {
                        return clickSegmentedGrid(modes, sx, sy + 18.5f, sw, mx, my, idx -> ms.setMode(modes.get(idx)));
                    }
                }
            }
        }
        if (s instanceof MultiBoxSetting mbs && button == 0) {
            List<String> opts = mbs.getOptions();
            return clickSegmentedGrid(opts, sx, sy + 13.0f, sw, mx, my, idx -> mbs.toggle(opts.get(idx)));
        }
        if (s instanceof ColorSetting cs && button == 0) {
            return CardColorPickerWidget.handleClick(card, cs, mx, my, sx, sy, sw, host);
        }
        return false;
    }

    private static boolean clickSegmentedGrid(List<String> options, float sx, float topY, float sw,
                                              double mx, double my, IntConsumer onPick) {
        if (options.isEmpty()) return false;
        int cols = computeSegmentedCols(options, sw);
        float cellW = sw / cols;
        for (int i = 0; i < options.size(); i++) {
            float cx = sx + (i % cols) * cellW;
            float cy = topY + (i / cols) * SEG_CELL_H;
            if (SystemModuleCard.isInside(mx, my, cx, cy, cellW, SEG_CELL_H)) {
                onPick.accept(i);
                return true;
            }
        }
        return false;
    }

    static void updateSliderValue(NumberSetting ns, double mx, float sx, float sw) {
        double frac = Mth.clamp((mx - sx) / Math.max(1.0, sw), 0.0, 1.0);
        ns.setValueClamped(ns.getMin() + frac * (ns.getMax() - ns.getMin()));
    }
}
