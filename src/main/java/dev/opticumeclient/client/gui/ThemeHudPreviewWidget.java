package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.hud.HudPanelRenderer;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

/**
 * Collapsible, zero-FBO live HUD preview widget inside {@link ThemesPage} that renders
 * Watermark, ArrayList, TargetHUD, and Hotkeys in real time against Day/Night/Grid backdrops.
 */
public final class ThemeHudPreviewWidget {
    public enum BackdropMode {
        NIGHT("Night"),
        DAY("Day"),
        GRID("Grid");

        private final String label;

        BackdropMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public BackdropMode next() {
            BackdropMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum PreviewFocus {
        ALL("All"),
        WATERMARK("WM"),
        TARGET("Target"),
        LIST("List");

        private final String label;

        PreviewFocus(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private boolean visible = false;
    private boolean expanded = true;
    private BackdropMode backdrop = BackdropMode.NIGHT;
    private PreviewFocus focus = PreviewFocus.ALL;

    private float headerX, headerY, headerW, headerH;
    private float bgChipX, bgChipY, bgChipW, bgChipH;
    private final float[] focusChipX = new float[4];
    private final float[] focusChipW = new float[4];
    private float focusChipY, focusChipH;

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public void toggleVisible() {
        this.visible = !this.visible;
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    public BackdropMode getBackdrop() {
        return backdrop;
    }

    public void setBackdrop(BackdropMode backdrop) {
        if (backdrop != null) {
            this.backdrop = backdrop;
        }
    }

    public PreviewFocus getFocus() {
        return focus;
    }

    public void setFocus(PreviewFocus focus) {
        if (focus != null) {
            this.focus = focus;
        }
    }

    public float getHeight(float availH) {
        if (!visible) return 0.0f;
        if (!expanded) return 20.0f;
        return availH < 240.0f ? 84.0f : (availH < 290.0f ? 98.0f : 112.0f);
    }

    public void render(GuiGraphicsExtractor context, float x, float y, float w, float h,
                       int mouseX, int mouseY, float alpha) {
        if (!visible || w < 60.0f || h < 18.0f || alpha <= 0.01f) {
            return;
        }
        TextureAssets.ensureInitialized();
        ThemeManager tm = ThemeManager.getInstance();
        int accent = tm.getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 7.0f,
                SystemTheme.fade(SystemTheme.bg(), alpha * 0.90f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 7.0f, 0.9f,
                SystemTheme.fade(SystemTheme.border(), alpha));

        // Header bar (20px)
        headerX = x;
        headerY = y;
        headerW = w;
        headerH = 20.0f;

        boolean hdrHov = isInside(mouseX, mouseY, x, y, w, headerH);
        Render2DHelper.drawRoundedRectFloat(context, x + 5.5f, y + 6.5f, 6.0f, 6.0f, 3.0f,
                ColorUtils.withAlphaFactor(accent, alpha));
        String title = expanded ? "HUD Preview [-]" : "HUD Preview [+]";
        Render2DHelper.drawScaledText(context, title, x + 15.0f, y + 6.5f,
                SystemTheme.fade(hdrHov ? SystemTheme.foreground() : SystemTheme.mutedFg(), alpha), 0.68f, false);

        if (expanded) {
            // Focus chips on right + Backdrop cycle chip
            float chipH = 13.0f;
            float chipY = y + 3.5f;
            float rx = x + w - 5.0f;

            PreviewFocus[] focuses = PreviewFocus.values();
            boolean compact = w < 255.0f;
            float fGap = 2.0f;
            focusChipY = chipY;
            focusChipH = chipH;
            for (int i = focuses.length - 1; i >= 0; i--) {
                String lbl = focuses[i].getLabel();
                float cw = Render2DHelper.getTextWidth(lbl, 0.58f) + (compact ? 6.0f : 8.0f);
                rx -= cw;
                focusChipX[i] = rx;
                focusChipW[i] = cw;
                boolean act = focus == focuses[i];
                boolean hov = isInside(mouseX, mouseY, rx, chipY, cw, chipH);
                int cBg = act ? ColorUtils.withAlpha(accent, 52) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
                Render2DHelper.drawRoundedRectFloat(context, rx, chipY, cw, chipH, 3.5f,
                        ColorUtils.withAlphaFactor(cBg, alpha));
                if (act) {
                    Render2DHelper.drawRoundedOutlineFloat(context, rx, chipY, cw, chipH, 3.5f, 0.75f,
                            ColorUtils.withAlphaFactor(accent, alpha * 0.85f));
                }
                Render2DHelper.drawScaledText(context, lbl, rx + (cw - Render2DHelper.getTextWidth(lbl, 0.58f)) * 0.5f,
                        chipY + 4.0f,
                        SystemTheme.fade(act ? accent : SystemTheme.mutedFg(), alpha), 0.58f, false);
                rx -= fGap;
            }

            String bgLbl = backdrop.getLabel();
            bgChipW = Render2DHelper.getTextWidth(bgLbl, 0.58f) + 9.0f;
            bgChipH = chipH;
            bgChipY = chipY;
            bgChipX = rx - 4.0f - bgChipW;
            boolean bgHov = isInside(mouseX, mouseY, bgChipX, bgChipY, bgChipW, bgChipH);
            Render2DHelper.drawRoundedRectFloat(context, bgChipX, bgChipY, bgChipW, bgChipH, 3.5f,
                    SystemTheme.fade(bgHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, bgChipX, bgChipY, bgChipW, bgChipH, 3.5f, 0.75f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
            Render2DHelper.drawScaledText(context, bgLbl,
                    bgChipX + (bgChipW - Render2DHelper.getTextWidth(bgLbl, 0.58f)) * 0.5f, bgChipY + 4.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.58f, false);
        }

        if (!expanded || h <= headerH + 6.0f) {
            return;
        }

        float cx = x + 4.0f;
        float cy = y + headerH;
        float cw = w - 8.0f;
        float ch = h - headerH - 4.0f;

        context.enableScissor(Math.round(cx), Math.round(cy), Math.round(cx + cw), Math.round(cy + ch));
        try {
            renderBackdrop(context, cx, cy, cw, ch, alpha);
            renderMiniWidgets(context, tm, cx, cy, cw, ch, alpha);
        } finally {
            context.disableScissor();
        }
        Render2DHelper.drawRoundedOutlineFloat(context, cx, cy, cw, ch, 4.5f, 0.75f,
                SystemTheme.fade(SystemTheme.border(), alpha * 0.7f));
    }

    private void renderBackdrop(GuiGraphicsExtractor context, float x, float y, float w, float h, float alpha) {
        switch (backdrop) {
            case DAY -> {
                int skyTop = ColorUtils.withAlphaFactor(0xFF60A5FA, alpha);
                int skyBot = ColorUtils.withAlphaFactor(0xFFDBEAFE, alpha);
                Render2DHelper.drawGradientRoundedRectFloat(context, x, y, w, h, 4.5f, skyTop, skyBot, skyBot, skyTop);
                float horizonH = Math.max(14.0f, h * 0.28f);
                Render2DHelper.drawGradientRoundedRectFloat(context, x, y + h - horizonH, w, horizonH, 2.0f,
                        ColorUtils.withAlphaFactor(0xFF4ADE80, alpha),
                        ColorUtils.withAlphaFactor(0xFF16A34A, alpha),
                        ColorUtils.withAlphaFactor(0xFF15803D, alpha),
                        ColorUtils.withAlphaFactor(0xFF22C55E, alpha));
            }
            case NIGHT -> {
                int top = ColorUtils.withAlphaFactor(0xFF090D1C, alpha);
                int bot = ColorUtils.withAlphaFactor(0xFF172554, alpha);
                Render2DHelper.drawGradientRoundedRectFloat(context, x, y, w, h, 4.5f, top, bot, bot, top);
                int starCol = ColorUtils.rgba(226, 232, 240, Math.round(145 * alpha));
                Render2DHelper.drawCircle(context, x + w * 0.14f, y + h * 0.22f, 0.9f, starCol);
                Render2DHelper.drawCircle(context, x + w * 0.42f, y + h * 0.16f, 0.7f, starCol);
                Render2DHelper.drawCircle(context, x + w * 0.68f, y + h * 0.28f, 1.0f, starCol);
                Render2DHelper.drawCircle(context, x + w * 0.86f, y + h * 0.18f, 0.8f, starCol);
            }
            case GRID -> {
                boolean dark = SystemTheme.isDark();
                int cA = ColorUtils.withAlphaFactor(dark ? 0xFF1F2430 : 0xFFE2E8F0, alpha);
                int cB = ColorUtils.withAlphaFactor(dark ? 0xFF2B3242 : 0xFFF1F5F9, alpha);
                Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 4.5f, cA);
                float cell = 10.0f;
                int cols = (int) Math.ceil(w / cell);
                int rows = (int) Math.ceil(h / cell);
                for (int r = 0; r < rows; r++) {
                    for (int c = (r & 1); c < cols; c += 2) {
                        float rx = x + c * cell;
                        float ry = y + r * cell;
                        Render2DHelper.drawRect(context, rx, ry, Math.min(cell, x + w - rx), Math.min(cell, y + h - ry), cB);
                    }
                }
            }
        }
    }

    private void renderMiniWidgets(GuiGraphicsExtractor context, ThemeManager tm,
                                   float cx, float cy, float cw, float ch, float alpha) {
        float virtualW = Math.max(255.0f, cw);
        float virtualH = Math.max(82.0f, ch);
        float scale = Math.min(cw / virtualW, ch / virtualH);

        Matrix3x2fStack pose = context.pose();
        pose.pushMatrix();
        try {
            pose.translate(cx, cy);
            pose.scale(scale, scale);

            float vw = cw / scale;
            float vh = ch / scale;

            if (focus == PreviewFocus.ALL) {
                renderMiniWatermark(context, tm, 6.0f, 6.0f, alpha);
                renderMiniArrayList(context, tm, vw - 6.0f, 6.0f, alpha);
                renderMiniTargetHud(context, tm, 6.0f, vh - 40.0f, alpha);
                renderMiniHotkeys(context, tm, vw - 84.0f, vh - 42.0f, 78.0f, alpha);
            } else if (focus == PreviewFocus.WATERMARK) {
                renderMiniWatermark(context, tm, (vw - 142.0f) * 0.5f, (vh - 18.0f) * 0.5f, alpha);
            } else if (focus == PreviewFocus.TARGET) {
                renderMiniTargetHud(context, tm, (vw - 134.0f) * 0.5f, (vh - 34.0f) * 0.5f, alpha);
            } else if (focus == PreviewFocus.LIST) {
                renderMiniArrayList(context, tm, (vw + 94.0f) * 0.5f, (vh - 36.0f) * 0.5f, alpha);
            }
        } finally {
            pose.popMatrix();
        }
    }

    private static void renderMiniWatermark(GuiGraphicsExtractor context, ThemeManager tm, float x, float y, float alpha) {
        int widgetAcc = tm.getAccentColor(ThemeShimmerScope.HUD_WIDGETS, 0);
        int textAcc = tm.getAccentColor(ThemeShimmerScope.HUD_TEXT, 0);
        float w = 142.0f;
        float h = 17.0f;
        HudPanelRenderer.drawSurface(context, "Watermark", x, y, w, h, 4.5f, Math.round(230 * alpha), 32);
        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_HUD_BOLT, x + 5.0f, y + 4.0f, 8.5f, 8.5f,
                ColorUtils.withAlphaFactor(widgetAcc, alpha));
        HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_SEMIBOLD, "Opticume",
                x + 16.0f, y + 4.8f, 6.8f, ColorUtils.withAlphaFactor(textAcc, alpha));
        float brandW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_SEMIBOLD, "Opticume", 6.8f);
        HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_MEDIUM, " | 144 FPS | 24 ms",
                x + 16.5f + brandW, y + 4.9f, 6.5f, HudPanelRenderer.hudTextColor(alpha));
    }

    private static void renderMiniArrayList(GuiGraphicsExtractor context, ThemeManager tm, float rightX, float y, float alpha) {
        String[] mods = {"OpticumeAura", "TargetESP", "Velocity"};
        String[] tags = {"Grim", "", "0%"};
        boolean dark = SystemTheme.isDark();
        float rowH = 11.5f;
        for (int i = 0; i < mods.length; i++) {
            int wave = tm.getAccentColor(ThemeShimmerScope.HUD_ARRAYLIST, i * 18);
            int txtWave = tm.getAccentColor(ThemeShimmerScope.HUD_TEXT, i * 18);
            int txtCol = dark ? txtWave : SystemTheme.contrastOn(SystemTheme.surface()) == 0xFF0A0A0A
                    ? SystemTheme.foreground() : txtWave;
            if (!dark) {
                txtCol = ColorUtils.interpolateColor(txtWave, 0xFF0A0A0A, 0.35f);
            }
            float nameW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_MEDIUM, mods[i], 6.4f);
            float tagW = tags[i].isEmpty() ? 0.0f : (HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_MEDIUM, " " + tags[i], 6.0f));
            float pillW = nameW + tagW + 10.0f;
            float px = rightX - pillW;
            float py = y + i * (rowH + 1.5f);

            int bg = SystemTheme.fade(SystemTheme.surface(), 0.90f * alpha);
            Render2DHelper.drawRoundedRectFloat(context, px, py, pillW, rowH, 3.0f, bg);
            Render2DHelper.drawRoundedRectFloat(context, rightX - 2.0f, py + 1.5f, 2.0f, rowH - 3.0f, 1.0f,
                    ColorUtils.withAlphaFactor(wave, alpha));
            HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_MEDIUM, mods[i],
                    px + 4.0f, py + 2.6f, 6.4f, ColorUtils.withAlphaFactor(txtCol, alpha));
            if (!tags[i].isEmpty()) {
                HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_MEDIUM, " " + tags[i],
                        px + 4.0f + nameW, py + 2.8f, 6.0f, HudPanelRenderer.hudMutedColor(alpha));
            }
        }
    }

    private static void renderMiniTargetHud(GuiGraphicsExtractor context, ThemeManager tm, float x, float y, float alpha) {
        int[] pair = new int[2];
        tm.getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int c1 = pair[0];
        int c2 = pair[1];
        float w = 134.0f;
        float h = 34.0f;
        HudPanelRenderer.drawSurface(context, "TargetHUD", x, y, w, h, 5.0f, Math.round(230 * alpha), 34);

        float headS = 22.0f;
        float hx = x + 5.5f;
        float hy = y + (h - headS) * 0.5f;
        Render2DHelper.drawRoundedRectFloat(context, hx, hy, headS, headS, 4.0f,
                SystemTheme.fade(SystemTheme.subtleContainer(), alpha));
        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_HUD_USER, hx + 4.5f, hy + 4.5f, 13.0f, 13.0f,
                ColorUtils.withAlphaFactor(c1, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, hx - 0.5f, hy - 0.5f, headS + 1.0f, headS + 1.0f, 4.5f, 1.0f,
                ColorUtils.withAlphaFactor(c1, alpha * 0.85f));

        float cx = hx + headS + 6.0f;
        float cw = w - (cx - x) - 6.0f;
        HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_SEMIBOLD, "Steve",
                cx, y + 6.0f, 6.8f, HudPanelRenderer.hudTextColor(alpha));

        // WIN pill
        float winW = 20.0f;
        Render2DHelper.drawRoundedRectFloat(context, x + w - 5.5f - winW, y + 5.5f, winW, 8.5f, 2.5f,
                ColorUtils.withAlpha(0xFF16A34A, Math.round(52 * alpha)));
        Render2DHelper.drawScaledText(context, "WIN", x + w - 5.5f - winW + 3.5f, y + 7.2f,
                ColorUtils.withAlpha(SystemTheme.isDark() ? 0xFF4ADE80 : 0xFF15803D, Math.round(255 * alpha)), 0.52f, false);

        // Pulsing HP bar
        float pulse = (float) (0.72 + 0.14 * Math.sin(System.currentTimeMillis() / 550.0));
        float barY = y + h - 12.0f;
        float barH = 6.5f;
        Render2DHelper.drawRoundedRectFloat(context, cx, barY, cw, barH, 3.0f,
                SystemTheme.fade(SystemTheme.subtleContainer(), alpha));
        float fillW = Math.max(6.0f, cw * Mth.clamp(pulse, 0.2f, 1.0f));
        Render2DHelper.drawGradientRoundedRectFloat(context, cx, barY, fillW, barH, 3.0f,
                ColorUtils.withAlphaFactor(c1, alpha), ColorUtils.withAlphaFactor(c1, alpha),
                ColorUtils.withAlphaFactor(c2, alpha), ColorUtils.withAlphaFactor(c2, alpha));
        int hpTxtCol = SystemTheme.isDark()
                ? ColorUtils.rgba(255, 255, 255, Math.round(245 * alpha))
                : SystemTheme.fade(SystemTheme.contrastOn(ColorUtils.interpolateColor(c1, c2, 0.5f)), alpha);
        Render2DHelper.drawScaledText(context, "16.5 HP", cx + cw * 0.25f, barY + 1.2f, hpTxtCol, 0.52f, false);
    }

    private static void renderMiniHotkeys(GuiGraphicsExtractor context, ThemeManager tm, float x, float y, float w, float alpha) {
        int acc = tm.getAccentColor(ThemeShimmerScope.HUD_WIDGETS, 0);
        float h = 36.0f;
        float headerH = 13.0f;
        HudPanelRenderer.drawHeaderPanel(context, "BindsHUD", x, y, w, h, headerH, 4.5f,
                TextureAssets.DESIRE_HUD_LAYERS, "Hotkeys", alpha);
        float ry = y + headerH + 2.5f;
        Render2DHelper.drawScaledText(context, "Aura", x + 5.0f, ry + 1.0f, HudPanelRenderer.hudTextColor(alpha), 0.56f, false);
        Render2DHelper.drawScaledText(context, "[R]", x + w - 16.0f, ry + 1.0f, ColorUtils.withAlphaFactor(acc, alpha), 0.56f, false);
        ry += 9.5f;
        Render2DHelper.drawScaledText(context, "Speed", x + 5.0f, ry + 1.0f, HudPanelRenderer.hudTextColor(alpha), 0.56f, false);
        Render2DHelper.drawScaledText(context, "[V]", x + w - 16.0f, ry + 1.0f, ColorUtils.withAlphaFactor(acc, alpha), 0.56f, false);
    }

    public boolean mouseClicked(double mx, double my, int button, ClickGuiScreen host) {
        if (!visible || button != 0) return false;
        if (!isInside(mx, my, headerX, headerY, headerW, headerH)) return false;

        if (expanded) {
            PreviewFocus[] focuses = PreviewFocus.values();
            for (int i = 0; i < focuses.length; i++) {
                if (isInside(mx, my, focusChipX[i], focusChipY, focusChipW[i], focusChipH)) {
                    focus = focuses[i];
                    if (host != null) host.playClick();
                    return true;
                }
            }
            if (isInside(mx, my, bgChipX, bgChipY, bgChipW, bgChipH)) {
                backdrop = backdrop.next();
                if (host != null) host.playClick();
                return true;
            }
        }
        expanded = !expanded;
        if (host != null) host.playClick();
        return true;
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
