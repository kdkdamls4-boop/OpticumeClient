package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.UiSpring;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Draggable BPS speed widget: defaults to a compact 20px capsule counter matching
 * {@link CoordinatesHud}, with an optional {@code Graph} history mode.
 */
public class BpsGraphHud extends Module {
    public static final float COMPACT_HEIGHT = 20.0f;
    public static final float COMPACT_MIN_WIDTH = 66.0f;
    public static final float GRAPH_WIDTH = 136.0f;
    public static final float GRAPH_HEIGHT = 48.0f;
    private static final int BPS_SAMPLES = 44;

    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 8.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 190.0, 0.0, 1080.0, 1.0);
    private final ModeSetting style = new ModeSetting("Style", "Режим отображения виджета скорости",
            "Compact", "Compact", "Graph");
    private final BooleanSetting smooth = new BooleanSetting("Smooth", "Плавное сглаживание отображаемой скорости", true);

    private final HudManager.DraggableWidget dragWidget;
    private final float[] bpsHistory = new float[BPS_SAMPLES];
    private final UiSpring bpsSpring = new UiSpring(0.0f, 180.0f, 0.90f);
    private final int[] accentPair = new int[2];

    private int bpsWriteIndex = 0;
    private long lastBpsSampleMs = 0L;
    private long lastRenderNanos = System.nanoTime();
    private double currentBps = 0.0;
    private double peakBps = 0.0;
    private long lastFormattedTenths = 0L;
    private String cachedNumStr = "0.0";
    private String cachedBpsStr = "0.0 BPS";
    private float cachedBpsW = 42.0f;

    public BpsGraphHud() {
        super("BPSGraph", "Компактный счётчик скорости игрока в блоках/сек (BPS)", Category.HUD);
        addSetting(posX);
        addSetting(posY);
        addSetting(style);
        addSetting(smooth);
        setEnabled(true);

        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "BPS Graph",
                posX.getFloatValue(),
                posY.getFloatValue(),
                74.0f,
                COMPACT_HEIGHT,
                this::isEnabled,
                (newX, newY) -> {
                    posX.setValue((double) Math.round(newX));
                    posY.setValue((double) Math.round(newY));
                }
        ));
    }

    public boolean isCompactStyle() {
        return style.is("Compact");
    }

    public float getPreferredWidth() {
        return isCompactStyle() ? Math.max(COMPACT_MIN_WIDTH, 74.0f) : GRAPH_WIDTH;
    }

    public float getPreferredHeight() {
        return isCompactStyle() ? COMPACT_HEIGHT : GRAPH_HEIGHT;
    }

    public static float computeCompactWidth(float numWidth, float unitWidth) {
        return Math.max(COMPACT_MIN_WIDTH, 6.5f + 9.0f + 4.5f + numWidth + 2.8f + unitWidth + 7.5f);
    }

    private void updateFormattedValue(float shownBps) {
        long tenths = Math.max(0L, Math.round(shownBps * 10.0));
        if (tenths != lastFormattedTenths) {
            lastFormattedTenths = tenths;
            cachedNumStr = (tenths / 10) + "." + (tenths % 10);
            cachedBpsStr = cachedNumStr + " BPS";
            cachedBpsW = Render2DHelper.getTextWidth(cachedBpsStr, 0.74f);
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        double dx = mc.player.getX() - mc.player.xOld;
        double dz = mc.player.getZ() - mc.player.zOld;
        this.currentBps = Math.hypot(dx, dz) * 20.0;
        if (this.currentBps > this.peakBps) {
            this.peakBps = this.currentBps;
        } else {
            this.peakBps = Math.max(this.currentBps, this.peakBps * 0.992);
        }

        long now = System.currentTimeMillis();
        if (now - lastBpsSampleMs >= 45L) {
            bpsHistory[bpsWriteIndex] = (float) this.currentBps;
            bpsWriteIndex = (bpsWriteIndex + 1) % BPS_SAMPLES;
            lastBpsSampleMs = now;
        }

        if (!smooth.isEnabled()) {
            updateFormattedValue((float) currentBps);
        }
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;
        TextureAssets.ensureInitialized();

        long nowNanos = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (nowNanos - lastRenderNanos) / 1.0e9f));
        lastRenderNanos = nowNanos;

        float shownBps;
        if (smooth.isEnabled()) {
            shownBps = Math.max(0.0f, bpsSpring.update((float) currentBps, dt));
            if (currentBps < 0.01 && shownBps < 0.04f) {
                shownBps = 0.0f;
            }
        } else {
            bpsSpring.reset((float) currentBps);
            shownBps = (float) currentBps;
        }
        updateFormattedValue(shownBps);

        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, accentPair);
        boolean dark = SystemTheme.isDark();
        boolean systemStyle = !SystemTheme.isOpticumeStyle();
        int surface = SystemTheme.surface();
        int c1 = systemStyle ? SystemTheme.primary() : (!dark ? SystemTheme.ensureContrastOn(accentPair[0], surface) : accentPair[0]);
        int c2 = systemStyle ? SystemTheme.mutedFg() : (!dark ? SystemTheme.ensureContrastOn(accentPair[1], surface) : accentPair[1]);

        dragWidget.syncExternalPosition(posX.getFloatValue(), posY.getFloatValue());

        if (isCompactStyle()) {
            renderCompact(context, c1, systemStyle, dark, surface);
        } else {
            renderGraph(context, c1, c2, systemStyle, dark, surface);
        }
    }

    private void renderCompact(GuiGraphicsExtractor context, int iconAccent, boolean systemStyle, boolean dark, int surface) {
        float numSize = 8.2f;
        float unitSize = 5.8f;
        float numW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_SEMIBOLD, cachedNumStr, numSize);
        float unitW = HudPanelRenderer.measureHud(OpticumeFonts.KEY_HUD_MEDIUM, "BPS", unitSize);
        float w = computeCompactWidth(numW, unitW);
        float h = COMPACT_HEIGHT;

        dragWidget.setBounds(w, h);
        float x = dragWidget.getX();
        float y = dragWidget.getY();

        HudPanelRenderer.beginWidget("BPS Graph");
        try {
            HudPanelRenderer.drawSurface(context, "BPS Graph", x, y, w, h, 5.5f, 220, 36);

            float cy = y + h * 0.5f;
            HudPanelRenderer.drawGlowIcon(context, TextureAssets.SPEED_ICON, x + 6.5f, cy, 9.0f, iconAccent, 1.0f);

            float numX = x + 6.5f + 9.0f + 4.5f;
            HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_SEMIBOLD, cachedNumStr,
                    numX, y + 5.8f, numSize, HudPanelRenderer.hudTextColor(1.0f));

            int textAccent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_TEXT, 0);
            int unitColor = systemStyle
                    ? SystemTheme.mutedFg()
                    : (!dark ? SystemTheme.ensureContrastOn(textAccent, surface) : textAccent);
            HudPanelRenderer.drawHudText(context, OpticumeFonts.KEY_HUD_MEDIUM, "BPS",
                    numX + numW + 2.8f, y + 7.2f, unitSize, unitColor);
        } finally {
            HudPanelRenderer.endWidget();
        }
    }

    private void renderGraph(GuiGraphicsExtractor context, int c1, int c2, boolean systemStyle, boolean dark, int surface) {
        float w = GRAPH_WIDTH;
        float h = GRAPH_HEIGHT;
        dragWidget.setBounds(w, h);
        float x = dragWidget.getX();
        float y = dragWidget.getY();

        HudPanelRenderer.beginWidget("BPS Graph");
        try {
            HudPanelRenderer.drawSurface(context, "BPS Graph", x, y, w, h, 6.0f, 220, 38);

            Render2DHelper.drawTextureFloat(context, TextureAssets.SPEED_ICON, x + 6.0f, y + 4.5f, 10.0f, 10.0f, c1);
            Render2DHelper.drawScaledText(context, "Speed", x + 19.0f, y + 5.5f, HudPanelRenderer.hudTextColor(1.0f), 0.76f, false);

            int bpsCol = systemStyle ? SystemTheme.foreground() : (!dark ? SystemTheme.ensureContrastOn(c2, surface) : c2);
            cachedBpsW = Render2DHelper.getTextWidth(cachedBpsStr, 0.74f);
            Render2DHelper.drawScaledText(context, cachedBpsStr, x + w - cachedBpsW - 6.0f, y + 5.5f, bpsCol, 0.74f, dark);

            float graphX = x + 6.0f;
            float graphY = y + 17.0f;
            float graphW = w - 12.0f;
            float graphH = h - 22.0f;
            float maxScale = Math.max(12.0f, (float) peakBps + 2.0f);

            Render2DHelper.drawRoundedRectFloat(context, graphX, graphY, graphW, graphH, 3.0f, SystemTheme.subtleContainer());

            float stepW = graphW / (BPS_SAMPLES - 1);
            float prevY = 0.0f;
            for (int i = 0; i < BPS_SAMPLES; i++) {
                int idx = (bpsWriteIndex + i) % BPS_SAMPLES;
                float v = Math.min(maxScale, bpsHistory[idx]);
                float norm = v / maxScale;
                float px = graphX + i * stepW;
                float py = graphY + graphH - norm * (graphH - 3.0f) - 1.2f;

                int col = ColorUtils.interpolateColor(c1, c2, (float) i / (BPS_SAMPLES - 1));
                int fillCol = ColorUtils.withAlpha(col, dark ? 48 : 36);
                if (i > 0) {
                    float topY = Math.min(prevY, py);
                    float colH = Math.max(1.0f, (graphY + graphH) - topY);
                    Render2DHelper.drawRoundedRectFloat(context, px - stepW, topY, stepW + 0.5f, colH, 0.5f, fillCol);
                    float segH = Math.max(1.3f, Math.abs(py - prevY) + 1.0f);
                    Render2DHelper.drawRoundedRectFloat(context, px - stepW, topY, stepW + 0.5f, segH, 0.6f, col);
                }
                prevY = py;
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }
}
