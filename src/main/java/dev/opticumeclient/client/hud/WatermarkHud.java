package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.render.font.FontPreferences;
import dev.opticumeclient.client.modules.visuals.NoRenderModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.mixin.BossHealthOverlayAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

import java.time.LocalTime;
import java.util.Objects;

/**
 * Draggable Watermark HUD widget (Relic two-row pills or Modern glass capsule).
 */
public class WatermarkHud extends Module {
    private final BooleanSetting autoCenter = new BooleanSetting(
            "Auto Center", "Всегда центрировать ватермарку по горизонтали экрана", true);
    private final BooleanSetting avoidIsland = new BooleanSetting(
            "Avoid Island", "Плавно отодвигаться вниз от DynamicIsland при его раскрытии", true);
    private final BooleanSetting showUser = new BooleanSetting(
            "Show User", "Показывать ник игрока", true);
    private final BooleanSetting showFps = new BooleanSetting(
            "Show FPS", "Показывать FPS", true);
    private final BooleanSetting showPing = new BooleanSetting(
            "Show Ping", "Показывать пинг", true);
    private final BooleanSetting showTime = new BooleanSetting(
            "Show Time", "Показывать время", true);
    private final BooleanSetting showServer = new BooleanSetting(
            "Show Server", "Показывать адрес сервера", true);
    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 396.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 44.0, 0.0, 1080.0, 1.0);
    private final HudManager.DraggableWidget dragWidget;
    private final float[] islandBoundsBuf = new float[4];

    private String cachedFpsStr = "0 FPS";
    private String cachedFpsVal = "0";
    private int lastFps = Integer.MIN_VALUE;
    private String cachedPingStr = "0 ms";
    private String cachedPingVal = "0";
    private int lastPing = Integer.MIN_VALUE;
    private String cachedBpsStr = "0.0 BPS";
    private long lastBpsTenths = Long.MIN_VALUE;
    private String cachedXyzStr = "0 0 0";
    private int lastPx = Integer.MIN_VALUE, lastPy = Integer.MIN_VALUE, lastPz = Integer.MIN_VALUE;
    private String cachedUser = "Player";
    private long lastMinuteEpoch = -1L;
    private String cachedHourStr = "00";
    private String cachedMinStr = "00";
    private String cachedTimeStr = "00:00";
    private String lastRawHost = "";
    private String domPart0 = "";
    private String domPart1 = "singleplayer";
    private String domPart2 = "";

    private float cachedTitleW = 58.0f;
    private float cachedUserW = 30.0f;
    private float cachedFpsW = 32.0f;
    private float cachedPingW = 28.0f;
    private float cachedBpsW = 42.0f;
    private float cachedXyzW = 48.0f;
    private float cachedTotalW = 270.0f;
    private String lastModernFontStyle;
    private float lastModernFontScale = Float.NaN;
    private boolean lastModUser = true, lastModFps = true, lastModPing = true;

    private String relicLastFontStyle;
    private float relicLastFontScale = Float.NaN;
    private String relicLastUser;
    private String relicLastFpsVal;
    private String relicLastHour;
    private String relicLastMin;
    private String relicLastHost;
    private String relicLastPingVal;
    private float relicNameW, relicFpsValW, relicFpsSubW, relicTimeW, relicHourW, relicColonW;
    private float relicDomW0, relicDomW1, relicDomW, relicPingValW, relicPingSubW;

    private float wmBossShift = 0.0f;

    public WatermarkHud() {
        super("Watermark", "Ватермарка клиента (ник, FPS, пинг, сервер, координаты)", Category.HUD);
        addSetting(autoCenter);
        addSetting(avoidIsland);
        addSetting(showUser);
        addSetting(showFps);
        addSetting(showPing);
        addSetting(showTime);
        addSetting(showServer);
        addSetting(posX);
        addSetting(posY);
        setEnabled(false);

        InterfaceModule iface = InterfaceModule.getInstance();
        boolean relic = iface == null || iface.isRelicWatermark();
        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "Watermark",
                posX.getFloatValue(),
                posY.getFloatValue(),
                relic ? 168.0f : 270.0f,
                relic ? 42.5f : 22.0f,
                this::isEnabled,
                this::onWidgetMoved
        ));
    }

    public boolean isAutoCenterEnabled() {
        return autoCenter.isEnabled();
    }

    public void setAutoCenter(boolean enabled) {
        autoCenter.setValue(enabled);
    }

    private void onWidgetMoved(float newX, float newY) {
        posY.setValue((double) Math.round(newY));
        float newCenterX = newX + dragWidget.getScaledWidth() * 0.5f;
        if (autoCenter.isEnabled()) {
            Minecraft m = Minecraft.getInstance();
            float screenW = (m != null && m.getWindow() != null) ? m.getWindow().getGuiScaledWidth() : 960.0f;
            if (Math.abs(newCenterX - screenW * 0.5f) > 14.0f) {
                autoCenter.setValue(false);
                posX.setValue((double) Math.round(newX));
            }
        } else {
            posX.setValue((double) Math.round(newX));
        }
    }

    private void applyHorizontalAlignment() {
        if (autoCenter.isEnabled() && !dragWidget.isDragging() && mc.getWindow() != null) {
            float screenW = mc.getWindow().getGuiScaledWidth();
            float centeredX = Math.max(2.0f, (screenW - dragWidget.getScaledWidth()) * 0.5f);
            dragWidget.syncExternalPosition(centeredX, posY.getFloatValue());
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        double dx = mc.player.getX() - mc.player.xOld;
        double dz = mc.player.getZ() - mc.player.zOld;
        long bpsTenths = Math.round(Math.hypot(dx, dz) * 200.0);

        boolean textChanged = false;
        int fps = mc.getFps();
        if (fps != lastFps) {
            lastFps = fps;
            cachedFpsVal = Integer.toString(fps);
            cachedFpsStr = cachedFpsVal + " FPS";
            textChanged = true;
        }
        int ping = HudAlertBus.getPlayerPing(mc);
        if (ping != lastPing) {
            lastPing = ping;
            cachedPingVal = Integer.toString(ping);
            cachedPingStr = cachedPingVal + " ms";
            textChanged = true;
        }
        if (bpsTenths != lastBpsTenths) {
            lastBpsTenths = bpsTenths;
            cachedBpsStr = (bpsTenths / 10) + "." + (bpsTenths % 10) + " BPS";
            textChanged = true;
        }
        BlockPos pos = mc.player.blockPosition();
        if (pos.getX() != lastPx || pos.getY() != lastPy || pos.getZ() != lastPz) {
            lastPx = pos.getX();
            lastPy = pos.getY();
            lastPz = pos.getZ();
            cachedXyzStr = lastPx + " " + lastPy + " " + lastPz;
            textChanged = true;
        }
        String user = (mc.getUser() != null && mc.getUser().getName() != null) ? mc.getUser().getName() : "Player";
        if (!user.equals(cachedUser)) {
            cachedUser = user;
            textChanged = true;
        }

        long minuteEpoch = System.currentTimeMillis() / 60_000L;
        if (minuteEpoch != lastMinuteEpoch) {
            lastMinuteEpoch = minuteEpoch;
            LocalTime now = LocalTime.now();
            int hr = now.getHour();
            int mn = now.getMinute();
            cachedHourStr = (hr < 10 ? "0" : "") + hr;
            cachedMinStr = (mn < 10 ? "0" : "") + mn;
            cachedTimeStr = cachedHourStr + ":" + cachedMinStr;
        }

        String host = (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null && !mc.getCurrentServer().ip.isBlank())
                ? mc.getCurrentServer().ip : "singleplayer";
        updateDomainParts(host);

        String fontStyle = FontPreferences.getStyleName();
        float fontScale = FontPreferences.getScale();
        boolean sUser = showUser.isEnabled();
        boolean sFps = showFps.isEnabled();
        boolean sPing = showPing.isEnabled();
        if (textChanged || !Objects.equals(fontStyle, lastModernFontStyle) || fontScale != lastModernFontScale
                || sUser != lastModUser || sFps != lastModFps || sPing != lastModPing) {
            lastModernFontStyle = fontStyle;
            lastModernFontScale = fontScale;
            lastModUser = sUser;
            lastModFps = sFps;
            lastModPing = sPing;
            float wmScale = 0.78f;
            cachedTitleW = Render2DHelper.getTextWidth("OpticumeClient", 0.82f);
            cachedUserW = Render2DHelper.getTextWidth(cachedUser, wmScale);
            cachedFpsW = Render2DHelper.getTextWidth(cachedFpsStr, wmScale);
            cachedPingW = Render2DHelper.getTextWidth(cachedPingStr, wmScale);
            cachedBpsW = Render2DHelper.getTextWidth(cachedBpsStr, wmScale);
            cachedXyzW = Render2DHelper.getTextWidth(cachedXyzStr, wmScale);
            cachedTotalW = 24.0f + cachedTitleW + 14.0f
                    + (sUser ? cachedUserW + 13.0f : 0.0f)
                    + (sFps ? 13.0f + cachedFpsW + 13.0f : 0.0f)
                    + (sPing ? 13.0f + cachedPingW + 13.0f : 0.0f)
                    + 13.0f + cachedBpsW + 13.0f
                    + 13.0f + cachedXyzW + 8.0f;
        }
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;
        TextureAssets.ensureInitialized();

        dragWidget.syncExternalPosition(posX.getFloatValue(), posY.getFloatValue());

        HudPanelRenderer.beginWidget("Watermark");
        try {
            InterfaceModule iface = InterfaceModule.getInstance();
            if (iface == null || iface.isRelicWatermark()) {
                renderRelic(context);
            } else {
                renderModern(context);
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }

    private void renderModern(GuiGraphicsExtractor context) {
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int c1 = pair[0];
        int c2 = pair[1];
        int brandCol = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.HUD_TEXT, 0);
        int textCol = HudPanelRenderer.hudTextColor(1.0f);
        int mutedCol = HudPanelRenderer.hudMutedColor(1.0f);

        float scale = 0.78f;
        float h = 22.0f;
        dragWidget.setBounds(cachedTotalW, h);
        applyHorizontalAlignment();
        float x = dragWidget.getX();
        float rawY = dragWidget.getY();
        float targetShift = dragWidget.isDragging() ? 0.0f
                : Math.max(computeBossBarShift(x, cachedTotalW, rawY), computeDynamicIslandShift(x, cachedTotalW, rawY));
        wmBossShift += (targetShift - wmBossShift) * 0.16f;
        if (wmBossShift < 0.05f) wmBossShift = 0.0f;
        float y = rawY + wmBossShift;

        HudPanelRenderer.drawSurface(context, "Watermark", x, y, cachedTotalW, h, 6.0f, 225, 44);

        float curX = x + 6.0f;
        Render2DHelper.drawTextureFloat(context, TextureAssets.MINI_LOGO, curX, y + 4.5f, 13.0f, 13.0f, c1);
        curX += 16.0f;

        int titleCol = ColorUtils.interpolateColor(brandCol, c2, 0.25f);
        if (!SystemTheme.isDark()) {
            titleCol = SystemTheme.ensureContrastOn(titleCol, SystemTheme.surface());
        }
        Render2DHelper.drawScaledText(context, "OpticumeClient", curX, y + 6.5f,
                titleCol, 0.82f, SystemTheme.isDark());
        curX += cachedTitleW + 6.0f;
        drawDivider(context, curX, y + 5.0f, h - 10.0f, c1);
        curX += 6.0f;

        if (showUser.isEnabled()) {
            Render2DHelper.drawScaledText(context, cachedUser, curX, y + 7.0f, textCol, scale, false);
            curX += cachedUserW + 6.0f;
            drawDivider(context, curX, y + 5.0f, h - 10.0f, c1);
            curX += 6.0f;
        }
        if (showFps.isEnabled()) {
            Render2DHelper.drawTextureFloat(context, TextureAssets.FPS_ICON, curX, y + 5.5f, 10.0f, 10.0f, c2);
            curX += 13.0f;
            Render2DHelper.drawScaledText(context, cachedFpsStr, curX, y + 7.0f, textCol, scale, false);
            curX += cachedFpsW + 6.0f;
            drawDivider(context, curX, y + 5.0f, h - 10.0f, c1);
            curX += 6.0f;
        }
        if (showPing.isEnabled()) {
            Render2DHelper.drawTextureFloat(context, TextureAssets.PING_ICON, curX, y + 5.5f, 10.0f, 10.0f, c1);
            curX += 13.0f;
            Render2DHelper.drawScaledText(context, cachedPingStr, curX, y + 7.0f, textCol, scale, false);
            curX += cachedPingW + 6.0f;
            drawDivider(context, curX, y + 5.0f, h - 10.0f, c1);
            curX += 6.0f;
        }

        Render2DHelper.drawTextureFloat(context, TextureAssets.SPEED_ICON, curX, y + 5.5f, 10.0f, 10.0f, c2);
        curX += 13.0f;
        Render2DHelper.drawScaledText(context, cachedBpsStr, curX, y + 7.0f, textCol, scale, false);
        curX += cachedBpsW + 6.0f;
        drawDivider(context, curX, y + 5.0f, h - 10.0f, c1);
        curX += 6.0f;

        Render2DHelper.drawTextureFloat(context, TextureAssets.COORDS_ICON, curX, y + 5.5f, 10.0f, 10.0f, c1);
        curX += 13.0f;
        Render2DHelper.drawScaledText(context, cachedXyzStr, curX, y + 7.0f, mutedCol, scale, false);
    }

    private void ensureRelicDataInitialized() {
        if (lastMinuteEpoch < 0L) {
            long minuteEpoch = System.currentTimeMillis() / 60_000L;
            lastMinuteEpoch = minuteEpoch;
            LocalTime now = LocalTime.now();
            int hr = now.getHour();
            int mn = now.getMinute();
            cachedHourStr = (hr < 10 ? "0" : "") + hr;
            cachedMinStr = (mn < 10 ? "0" : "") + mn;
            cachedTimeStr = cachedHourStr + ":" + cachedMinStr;
        }
        String host = (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null && !mc.getCurrentServer().ip.isBlank())
                ? mc.getCurrentServer().ip : "singleplayer";
        updateDomainParts(host);
    }

    private void renderRelic(GuiGraphicsExtractor context) {
        int[] pair = new int[2];
        ThemeManager.getInstance().getGradientPair(ThemeShimmerScope.HUD_WIDGETS, 0, 30, pair);
        int c1 = pair[0];
        int c2 = pair[1];
        int textCol = HudPanelRenderer.hudTextColor(1.0f);
        int mutedCol = HudPanelRenderer.hudMutedColor(1.0f);
        int sepCol = SystemTheme.isDark() ? SystemTheme.fade(SystemTheme.border(), 0.90f)
                : SystemTheme.fade(SystemTheme.border(), 0.90f);

        String fontKey = OpticumeFonts.KEY_HUD_MEDIUM;
        float textSize = 7.6f;
        float subSize = 5.4f;
        float h = 19.5f;
        float logoGap = 4.0f;
        float rowGap = 3.5f;

        ensureRelicDataInitialized();
        String username = (cachedUser != null && !cachedUser.isBlank()) ? cachedUser : "Player";
        String fpsVal = cachedFpsVal;
        String pingVal = cachedPingVal;
        String hourStr = cachedHourStr;
        String minStr = cachedMinStr;

        String fontStyle = FontPreferences.getStyleName();
        float fontScale = FontPreferences.getScale();

        if (!Objects.equals(fontStyle, relicLastFontStyle)
                || fontScale != relicLastFontScale
                || !Objects.equals(username, relicLastUser)
                || !Objects.equals(fpsVal, relicLastFpsVal)
                || !Objects.equals(hourStr, relicLastHour)
                || !Objects.equals(minStr, relicLastMin)
                || !Objects.equals(lastRawHost, relicLastHost)
                || !Objects.equals(pingVal, relicLastPingVal)) {
            boolean fontChanged = !Objects.equals(fontStyle, relicLastFontStyle) || fontScale != relicLastFontScale;
            if (fontChanged) {
                relicFpsSubW = HudPanelRenderer.measureHud(fontKey, "FPS", subSize);
                relicColonW = HudPanelRenderer.measureHud(fontKey, ":", textSize);
                relicPingSubW = HudPanelRenderer.measureHud(fontKey, "MS", subSize);
            }
            if (fontChanged || !Objects.equals(username, relicLastUser)) {
                relicNameW = HudPanelRenderer.measureHud(fontKey, username, textSize);
            }
            if (fontChanged || !Objects.equals(fpsVal, relicLastFpsVal)) {
                relicFpsValW = HudPanelRenderer.measureHud(fontKey, fpsVal, textSize);
            }
            if (fontChanged || !Objects.equals(hourStr, relicLastHour) || !Objects.equals(minStr, relicLastMin)) {
                relicTimeW = HudPanelRenderer.measureHud(fontKey, cachedTimeStr, textSize);
                relicHourW = HudPanelRenderer.measureHud(fontKey, hourStr, textSize);
            }
            if (fontChanged || !Objects.equals(lastRawHost, relicLastHost)) {
                relicDomW0 = domPart0.isEmpty() ? 0.0f : HudPanelRenderer.measureHud(fontKey, domPart0, textSize);
                relicDomW1 = HudPanelRenderer.measureHud(fontKey, domPart1, textSize);
                float domW2 = domPart2.isEmpty() ? 0.0f : HudPanelRenderer.measureHud(fontKey, domPart2, textSize);
                relicDomW = relicDomW0 + relicDomW1 + domW2;
            }
            if (fontChanged || !Objects.equals(pingVal, relicLastPingVal)) {
                relicPingValW = HudPanelRenderer.measureHud(fontKey, pingVal, textSize);
            }
            relicLastFontStyle = fontStyle;
            relicLastFontScale = fontScale;
            relicLastUser = username;
            relicLastFpsVal = fpsVal;
            relicLastHour = hourStr;
            relicLastMin = minStr;
            relicLastHost = lastRawHost;
            relicLastPingVal = pingVal;
        }

        float nameW = relicNameW;
        float fpsValW = relicFpsValW;
        float fpsSubW = relicFpsSubW;
        float timeW = relicTimeW;
        float hourW = relicHourW;
        float colonW = relicColonW;

        boolean rUser = showUser.isEnabled();
        boolean rFps = showFps.isEnabled();
        boolean rTime = showTime.isEnabled();
        boolean rServer = showServer.isEnabled();
        boolean rPing = showPing.isEnabled();

        float iconS = 7.2f;
        float sepGap = 6.5f;
        int row1Count = 0;
        float w1Inner = 0.0f;
        if (rUser) {
            w1Inner += iconS + 4.5f + nameW;
            row1Count++;
        }
        if (rFps) {
            if (row1Count > 0) w1Inner += sepGap + 1.5f + sepGap;
            w1Inner += iconS + 4.0f + fpsValW + 2.0f + fpsSubW;
            row1Count++;
        }
        if (rTime) {
            if (row1Count > 0) w1Inner += sepGap + 1.5f + sepGap;
            w1Inner += iconS + 4.0f + timeW;
            row1Count++;
        }
        float w1 = row1Count > 0 ? (8.0f + w1Inner + 8.0f) : 0.0f;

        float domW = relicDomW;
        float pingValW = relicPingValW;
        float pingSubW = relicPingSubW;
        int row2Count = 0;
        float w2Inner = 0.0f;
        if (rServer) {
            w2Inner += iconS + 4.0f + domW;
            row2Count++;
        }
        if (rPing) {
            if (row2Count > 0) w2Inner += sepGap + 1.5f + sepGap;
            w2Inner += iconS + 4.0f + pingValW + 2.0f + pingSubW;
            row2Count++;
        }
        float w2 = row2Count > 0 ? (7.5f + w2Inner + 7.5f) : 0.0f;

        float rowW = row1Count > 0 ? (h + logoGap + w1) : h;
        float totalH = row2Count > 0 ? (h + rowGap + h) : h;
        dragWidget.setBounds(rowW, totalH);
        applyHorizontalAlignment();

        float x = dragWidget.getX();
        float rawY = dragWidget.getY();
        float targetShift = dragWidget.isDragging() ? 0.0f
                : Math.max(computeBossBarShift(x, rowW, rawY), computeDynamicIslandShift(x, rowW, rawY));
        wmBossShift += (targetShift - wmBossShift) * 0.16f;
        if (wmBossShift < 0.05f) wmBossShift = 0.0f;
        float y = rawY + wmBossShift;

        HudPanelRenderer.drawSurface(context, "Watermark", x, y, h, h, 5.5f, 232, 42);
        float cy1 = y + h * 0.5f;
        HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_BOLT, x + (h - 10.5f) * 0.5f, cy1, 10.5f, c1, 1.0f);

        if (row1Count > 0) {
            HudPanelRenderer.drawSurface(context, "Watermark", x + h + logoGap, y, w1, h, 5.5f, 232, 34);
            float cx = x + h + logoGap + 8.0f;
            int drawn = 0;
            if (rUser) {
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_USER, cx, cy1, iconS, c1, 1.0f);
                cx += iconS + 4.5f;
                HudPanelRenderer.drawHudText(context, fontKey, username, cx, cy1 - textSize * 0.5f, textSize, textCol);
                cx += nameW;
                drawn++;
            }
            if (rFps) {
                if (drawn > 0) {
                    cx += sepGap;
                    Render2DHelper.drawRoundedRectFloat(context, cx, cy1 - 2.5f, 1.5f, 5.0f, 0.75f, sepCol);
                    cx += 1.5f + sepGap;
                }
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_GAUGE, cx, cy1, iconS, c1, 1.0f);
                cx += iconS + 4.0f;
                HudPanelRenderer.drawHudText(context, fontKey, fpsVal, cx, cy1 - textSize * 0.5f, textSize, textCol);
                cx += fpsValW + 2.0f;
                HudPanelRenderer.drawHudText(context, fontKey, "FPS", cx, cy1 - subSize * 0.35f, subSize, mutedCol);
                cx += fpsSubW;
                drawn++;
            }
            if (rTime) {
                if (drawn > 0) {
                    cx += sepGap;
                    Render2DHelper.drawRoundedRectFloat(context, cx, cy1 - 2.5f, 1.5f, 5.0f, 0.75f, sepCol);
                    cx += 1.5f + sepGap;
                }
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_CLOCK, cx, cy1, iconS, c1, 1.0f);
                cx += iconS + 4.0f;
                HudPanelRenderer.drawHudText(context, fontKey, hourStr, cx, cy1 - textSize * 0.5f, textSize, textCol);
                cx += hourW;
                HudPanelRenderer.drawHudText(context, fontKey, ":", cx, cy1 - textSize * 0.5f, textSize, c1);
                cx += colonW;
                HudPanelRenderer.drawHudText(context, fontKey, minStr, cx, cy1 - textSize * 0.5f, textSize, textCol);
            }
        }

        if (row2Count > 0) {
            float x2 = x + (rowW - w2) * 0.5f;
            float y2 = y + h + rowGap;
            HudPanelRenderer.drawSurface(context, "Watermark", x2, y2, w2, h, 5.5f, 232, 34);
            float cy2 = y2 + h * 0.5f;
            float cx = x2 + 7.5f;
            int drawn2 = 0;
            if (rServer) {
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_HOME, cx, cy2, iconS, c1, 1.0f);
                cx += iconS + 4.0f;
                if (!domPart0.isEmpty()) {
                    HudPanelRenderer.drawHudText(context, fontKey, domPart0, cx, cy2 - textSize * 0.5f, textSize, c1);
                    cx += relicDomW0;
                }
                HudPanelRenderer.drawHudText(context, fontKey, domPart1, cx, cy2 - textSize * 0.5f, textSize, textCol);
                cx += relicDomW1;
                if (!domPart2.isEmpty()) {
                    HudPanelRenderer.drawHudText(context, fontKey, domPart2, cx, cy2 - textSize * 0.5f, textSize, c2);
                }
                cx = x2 + 7.5f + iconS + 4.0f + domW;
                drawn2++;
            }
            if (rPing) {
                if (drawn2 > 0) {
                    cx += sepGap;
                    Render2DHelper.drawRoundedRectFloat(context, cx, cy2 - 2.5f, 1.5f, 5.0f, 0.75f, sepCol);
                    cx += 1.5f + sepGap;
                }
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_GLOBE, cx, cy2, iconS, c1, 1.0f);
                cx += iconS + 4.0f;
                HudPanelRenderer.drawHudText(context, fontKey, pingVal, cx, cy2 - textSize * 0.5f, textSize, textCol);
                cx += pingValW + 2.0f;
                HudPanelRenderer.drawHudText(context, fontKey, "MS", cx, cy2 - subSize * 0.35f, subSize, mutedCol);
            }
        }
    }

    static float computeOverlapShift(float x, float w, float rawY, float islX, float islY, float islW, float islH) {
        if (x >= islX + islW + 6.0f || x + w <= islX - 6.0f) return 0.0f;
        if (rawY < islY - 4.0f || rawY >= islY + islH + 5.0f) return 0.0f;
        return Math.max(0.0f, (islY + islH + 5.0f) - rawY);
    }

    private float computeDynamicIslandShift(float x, float width, float rawY) {
        if (!avoidIsland.isEnabled()) return 0.0f;
        if (!DynamicIslandHud.getCurrentBounds(islandBoundsBuf)) return 0.0f;
        return computeOverlapShift(x, width, rawY,
                islandBoundsBuf[0], islandBoundsBuf[1], islandBoundsBuf[2], islandBoundsBuf[3]);
    }

    private float computeBossBarShift(float x, float width, float y) {
        NoRenderModule noRender = NoRenderModule.getInstance();
        if ((noRender != null && noRender.isBossBar()) || mc.gui == null || mc.gui.hud == null) return 0.0f;
        Object overlay = mc.gui.hud.getBossOverlay();
        if (!(overlay instanceof BossHealthOverlayAccessor acc)) return 0.0f;
        var events = acc.opticume$getEvents();
        if (events == null || events.isEmpty()) return 0.0f;

        float screenWidth = mc.getWindow().getGuiScaledWidth();
        float screenHeight = mc.getWindow().getGuiScaledHeight();
        if (x + width < screenWidth * 0.5f - 91.0f || x > screenWidth * 0.5f + 91.0f) return 0.0f;

        int barY = 12;
        float bottom = 0.0f;
        for (int i = 0; i < events.size(); i++) {
            bottom = barY + 5.0f;
            barY += 19;
            if (barY >= screenHeight / 3.0f) break;
        }
        return Math.max(0.0f, bottom + 4.0f - y);
    }

    private void updateDomainParts(String host) {
        if (host.equals(lastRawHost)) return;
        lastRawHost = host;
        int colon = host.lastIndexOf(':');
        String clean = (colon > 0 && host.indexOf(':') == colon) ? host.substring(0, colon) : host;
        int firstDot = clean.indexOf('.');
        if (firstDot < 0) {
            domPart0 = "";
            domPart1 = clean;
            domPart2 = "";
        } else {
            int lastDot = clean.lastIndexOf('.');
            if (firstDot == lastDot) {
                domPart0 = "";
                domPart1 = clean.substring(0, firstDot);
                domPart2 = clean.substring(firstDot);
            } else {
                domPart0 = clean.substring(0, firstDot + 1);
                domPart1 = clean.substring(firstDot + 1, lastDot);
                domPart2 = clean.substring(lastDot);
            }
        }
    }

    private static void drawDivider(GuiGraphicsExtractor context, float x, float y, float h, int color) {
        Render2DHelper.drawRect(context, x, y, 1.0f, h, ColorUtils.withAlpha(color, 90));
    }
}
