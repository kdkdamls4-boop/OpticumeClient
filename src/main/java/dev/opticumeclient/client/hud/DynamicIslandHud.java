package dev.opticumeclient.client.hud;

import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.FireRingRenderer;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.font.OpticumeFonts;
import dev.opticumeclient.client.services.media.AudioSpectrumBridge;
import dev.opticumeclient.client.services.media.CoverArtManager;
import dev.opticumeclient.client.services.media.LyricsService;
import dev.opticumeclient.client.services.media.SmtcBridge;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Symmetrically expanding Dynamic Island HUD pill with optional unified Watermark fields
 * (client logo, user, server, time, FPS, ping), selectable separators (Pipe, Blocks, Slash, Dot, None),
 * and audio-reactive visualizer (Bars, Dots, Ring, Wave) powered by {@link AudioSpectrumBridge}.
 */
public class DynamicIslandHud extends Module {
    private static final float COMPACT_MIN_W = 26.0f;
    private static final float COMPACT_INIT_W = 68.0f;
    private static final float COMPACT_H = 22.0f;
    private static final float MUSIC_H = 27.0f;
    private static final float EXPANDED_H = 30.0f;
    private static final float BLOCK_GAP = 3.5f;
    private static final float BLOCK_RADIUS = 5.5f;
    private static final SimpleDateFormat TIME_FORMAT = new SimpleDateFormat("HH:mm:ss");

    private static DynamicIslandHud instance;
    private static volatile boolean lastRendered = false;
    private static volatile float lastDrawX = 0.0f;
    private static volatile float lastDrawY = 0.0f;
    private static volatile float lastScaledW = 0.0f;
    private static volatile float lastScaledH = 0.0f;

    private final BooleanSetting autoCenter = new BooleanSetting(
            "Auto Center", "Всегда центрировать островок по горизонтали экрана", true);
    private final BooleanSetting suppressToasts = new BooleanSetting(
            "Suppress Toasts", "Скрывать отдельные Toast-уведомления о модулях при активном островке", true);
    private final BooleanSetting showLogo = new BooleanSetting(
            "Show Logo", "Показывать иконку клиента слева (как в Watermark)", true);
    private final BooleanSetting showVisualizer = new BooleanSetting(
            "Show Visualizer", "Показывать визуализатор звука/эквалайзер", true);
    private final ModeSetting visualizerStyle = new ModeSetting(
            "Visualizer Style", "Вид визуализатора", "Bars", "Bars", "Dots", "Ring", "Fire Ring", "Wave")
            .visibleWhen(showVisualizer::isEnabled);
    private final BooleanSetting audioReactive = new BooleanSetting(
            "Audio Reactive", "Реагировать на реальный системный звук Windows (WASAPI Loopback)", true)
            .visibleWhen(showVisualizer::isEnabled);
    private final ModeSetting separatorStyle = new ModeSetting(
            "Separator", "Разделитель элементов (Blocks = отдельные стеклянные блоки)", "Pipe",
            "Pipe", "Blocks", "Slash", "Dot", "None");
    private final BooleanSetting showUser = new BooleanSetting(
            "Show User", "Показывать ник игрока (объединённый режим с Watermark)", false);
    private final BooleanSetting showServer = new BooleanSetting(
            "Show Server", "Показывать адрес сервера (объединённый режим с Watermark)", false);
    private final BooleanSetting showTime = new BooleanSetting(
            "Show Time", "Показывать текущее время", true);
    private final BooleanSetting showFps = new BooleanSetting(
            "Show FPS", "Показывать FPS", true);
    private final BooleanSetting showPing = new BooleanSetting(
            "Show Ping", "Показывать пинг", true);
    private final BooleanSetting showMusic = new BooleanSetting(
            "Show Music", "Показывать текущий трек из Windows SMTC, обложку и прогресс", true);
    private final BooleanSetting showLyrics = new BooleanSetting(
            "Show Lyrics", "Караоке-текст песни с lrclib.net в музыкальном режиме", true)
            .visibleWhen(showMusic::isEnabled);
    private final NumberSetting posX = new NumberSetting("PosX", "X позиция", 397.0, 0.0, 1920.0, 1.0);
    private final NumberSetting posY = new NumberSetting("PosY", "Y позиция", 8.0, 0.0, 1080.0, 1.0);

    private final HudManager.DraggableWidget dragWidget;

    private float curW = COMPACT_INIT_W;
    private float curH = COMPACT_H;
    private float expandBlend = 0.0f;
    private long lastFrameNanos = System.nanoTime();

    private final float[] rawBands = new float[4];
    private final float[] smoothBands = new float[4];
    private final float[] waveLevels = new float[5];

    private String cachedTimeStr = "12:00:00";
    private String cachedUser = "Player";
    private String cachedServer = "singleplayer";
    private long lastTimeUpdateMs = 0L;
    private HudAlertBus.ToggleAlert lastAlert = null;

    // Reusable per-frame segment arrays (zero allocations per frame)
    private static final int MAX_SEGMENTS = 5;
    private final int[] segKind = new int[MAX_SEGMENTS]; // 0=user, 1=server, 2=time, 3=fps, 4=ping
    private final float[] segContentW = new float[MAX_SEGMENTS];
    private final float[] segNumW = new float[MAX_SEGMENTS];
    private final float[] segUnitW = new float[MAX_SEGMENTS];

    public DynamicIslandHud() {
        super("DynamicIsland", "Динамический островок (логотип, ник, сервер, время, FPS, пинг, музыка, уведомления)", Category.HUD);
        instance = this;
        addSetting(autoCenter);
        addSetting(suppressToasts);
        addSetting(showLogo);
        addSetting(showVisualizer);
        addSetting(visualizerStyle);
        addSetting(audioReactive);
        addSetting(separatorStyle);
        addSetting(showUser);
        addSetting(showServer);
        addSetting(showTime);
        addSetting(showFps);
        addSetting(showPing);
        addSetting(showMusic);
        addSetting(showLyrics);
        addSetting(posX);
        addSetting(posY);
        setEnabled(true);

        this.dragWidget = HudManager.getInstance().registerWidget(new HudManager.DraggableWidget(
                "DynamicIsland",
                posX.getFloatValue(),
                posY.getFloatValue(),
                COMPACT_INIT_W,
                COMPACT_H,
                this::isEnabled,
                this::onWidgetMoved
        ));
    }

    public static boolean shouldSuppressToasts() {
        if (instance == null) {
            instance = ModuleManager.getInstance().getModule(DynamicIslandHud.class);
        }
        return instance != null && instance.isEnabled() && instance.suppressToasts.isEnabled();
    }

    /**
     * Copies the latest rendered screen-space bounds {@code [x, y, scaledW, scaledH]} into {@code out4}.
     * Returns {@code false} if DynamicIsland is disabled or not currently rendered.
     */
    public static boolean getCurrentBounds(float[] out4) {
        if (!lastRendered || instance == null || !instance.isEnabled() || out4 == null || out4.length < 4) {
            return false;
        }
        out4[0] = lastDrawX;
        out4[1] = lastDrawY;
        out4[2] = lastScaledW;
        out4[3] = lastScaledH;
        return true;
    }

    @Override
    public void onDisable() {
        lastRendered = false;
        super.onDisable();
    }

    private void onWidgetMoved(float newX, float newY) {
        posY.setValue((double) Math.round(newY));
        float sc = dragWidget.getScale();
        float newCenterX = newX + dragWidget.getScaledWidth() * 0.5f;
        if (dragWidget.isDragging() && autoCenter.isEnabled()) {
            Minecraft mc = Minecraft.getInstance();
            float screenW = (mc != null && mc.getWindow() != null) ? mc.getWindow().getGuiScaledWidth() : 960.0f;
            if (Math.abs(newCenterX - screenW * 0.5f) > 14.0f) {
                autoCenter.setValue(false);
                posX.setValue((double) Math.round(newCenterX - COMPACT_INIT_W * sc * 0.5f));
            }
        } else if (!autoCenter.isEnabled()) {
            posX.setValue((double) Math.round(newCenterX - COMPACT_INIT_W * sc * 0.5f));
        }
    }

    @Override
    public void onTick() {
        long now = System.currentTimeMillis();
        if (now - lastTimeUpdateMs >= 500L) {
            cachedTimeStr = TIME_FORMAT.format(new Date(now));
            lastTimeUpdateMs = now;
        }
        String user = (mc.getUser() != null && mc.getUser().getName() != null && !mc.getUser().getName().isBlank())
                ? mc.getUser().getName() : "Player";
        cachedUser = user;
        String host = (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null && !mc.getCurrentServer().ip.isBlank())
                ? mc.getCurrentServer().ip : "singleplayer";
        int colon = host.lastIndexOf(':');
        cachedServer = (colon > 0 && host.indexOf(':') == colon) ? host.substring(0, colon) : host;

        if (isEnabled() && showMusic.isEnabled()) {
            SmtcBridge.getInstance().notifyConsumerActive();
        }
        if (isEnabled() && showVisualizer.isEnabled() && audioReactive.isEnabled()) {
            AudioSpectrumBridge.getInstance().notifyConsumerActive();
        }
    }

    private void updateVisualizerBands(float dt, boolean musicPlaying) {
        if (audioReactive.isEnabled()) {
            AudioSpectrumBridge bridge = AudioSpectrumBridge.getInstance();
            bridge.getBands(rawBands);
            boolean alive = bridge.isWorkerAlive();
            float attack = Math.min(1.0f, dt * 36.0f);
            float decay = Math.min(1.0f, dt * 11.0f);
            for (int i = 0; i < 4; i++) {
                float target;
                if (alive) {
                    target = Mth.clamp(rawBands[i], 0.0f, 1.0f);
                } else {
                    target = musicPlaying ? 0.14f : 0.06f;
                }
                float k = target > smoothBands[i] ? attack : decay;
                smoothBands[i] += (target - smoothBands[i]) * k;
                if (smoothBands[i] < 0.002f) smoothBands[i] = 0.0f;
            }
        } else {
            double waveTime = System.currentTimeMillis() / 135.0;
            float rate = Math.min(1.0f, dt * 18.0f);
            for (int i = 0; i < 4; i++) {
                float target = (float) ((Math.sin(waveTime + i * 1.15) + 1.0) * 0.5);
                smoothBands[i] += (target - smoothBands[i]) * rate;
            }
        }
    }

    private float getVisualizerWidth() {
        if (!showVisualizer.isEnabled()) return 0.0f;
        if (visualizerStyle.is("Fire Ring")) return 16.0f;
        return visualizerStyle.is("Ring") ? 13.0f : 14.0f;
    }

    /**
     * Pure-Java compact width calculation allowing the island to shrink dynamically
     * when optional stats (user, server, time, FPS, ping) are disabled.
     */
    public static float computeCompactWidth(boolean blocksMode, boolean showLogo, boolean showViz, float vizW,
                                            int segCount, float segsTotalW, float sepTotalW) {
        if (blocksMode) {
            float sum = 0.0f;
            int blockCount = 0;
            if (showLogo) {
                sum += COMPACT_H;
                blockCount++;
            }
            if (showViz) {
                if (blockCount > 0) sum += BLOCK_GAP;
                sum += vizW + 12.0f;
                blockCount++;
            }
            if (segCount > 0) {
                if (blockCount > 0) sum += BLOCK_GAP;
                sum += segsTotalW + (segCount - 1) * BLOCK_GAP + segCount * 13.0f;
                blockCount++;
            }
            return Math.max(COMPACT_MIN_W, blockCount > 0 ? sum : COMPACT_H);
        }

        float leftW = 9.0f;
        if (showLogo) leftW += 9.5f + 5.5f;
        if (showViz) leftW += vizW + 6.5f;
        if (segCount == 0) {
            return Math.max(COMPACT_MIN_W, (showLogo || showViz) ? (leftW + 12.0f) : 28.0f);
        }
        return Math.max(COMPACT_MIN_W, leftW + segsTotalW + sepTotalW + 17.0f);
    }

    private void drawVisualizer(GuiGraphicsExtractor context, float vx, float centerY, float vizW,
                                int c1, int c2, float expandAlpha, float alpha) {
        if (!showVisualizer.isEnabled()) return;
        float maxH = Mth.lerp(expandAlpha, 6.8f, 10.0f);
        if (visualizerStyle.is("Fire Ring")) {
            float timeSec = (float) ((System.currentTimeMillis() % 3_600_000L) / 1000.0);
            FireRingRenderer.renderFireRing(context, vx + vizW * 0.5f, centerY, 4.4f, timeSec, smoothBands, c1, c2, alpha, true);
        } else if (visualizerStyle.is("Dots")) {
            float spacing = 3.6f;
            float startX = vx + (vizW - spacing * 3.0f) * 0.5f;
            for (int i = 0; i < 4; i++) {
                float level = smoothBands[i];
                float r = 1.05f + level * 1.45f;
                float bounce = -level * 1.8f;
                int col = ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(c1, c2, i / 3.0f), alpha);
                Render2DHelper.drawCircle(context, startX + i * spacing, centerY + bounce, r, col);
            }
        } else if (visualizerStyle.is("Ring")) {
            float bass = smoothBands[0];
            float mid = smoothBands[1];
            float treble = smoothBands[3];
            float cx = vx + vizW * 0.5f;
            float outerR = 3.0f + bass * 2.5f;
            float waveR = outerR + 1.6f + mid * 2.4f;
            int ringCol = ColorUtils.interpolateColor(c1, c2, mid);
            // Soft blurred outer wave aura
            Render2DHelper.drawGlow(context, cx - waveR, centerY - waveR, waveR * 2.0f, waveR * 2.0f, 3.6f,
                    ColorUtils.withAlpha(ringCol, Math.round((34.0f + 78.0f * bass) * alpha)));
            Render2DHelper.drawCircle(context, cx, centerY, waveR,
                    ColorUtils.withAlpha(c2, Math.round((20.0f + 42.0f * mid) * alpha)));
            Render2DHelper.drawCircle(context, cx, centerY, outerR,
                    ColorUtils.withAlpha(ringCol, Math.round(235.0f * alpha)));
            Render2DHelper.drawCircle(context, cx, centerY, Math.max(1.2f, outerR - 1.3f),
                    ColorUtils.withAlpha(SystemTheme.bg(), Math.round(218.0f * alpha)));
            Render2DHelper.drawCircle(context, cx, centerY, 0.9f + treble * 1.3f,
                    ColorUtils.withAlpha(c2, Math.round(245.0f * alpha)));
        } else if (visualizerStyle.is("Wave")) {
            float b0 = smoothBands[0];
            float b1 = smoothBands[1];
            float b2 = smoothBands[2];
            float b3 = smoothBands[3];
            waveLevels[0] = b0;
            waveLevels[1] = b1;
            waveLevels[2] = (b1 + b2) * 0.5f;
            waveLevels[3] = b2;
            waveLevels[4] = b3;
            float barW = 1.6f;
            float step = 2.8f;
            float startX = vx + (vizW - (step * 4.0f + barW)) * 0.5f;
            for (int i = 0; i < 5; i++) {
                float lvl = waveLevels[i];
                float env = i == 2 ? 1.0f : (i == 1 || i == 3 ? 0.86f : 0.68f);
                float barH = 2.6f + lvl * env * maxH;
                int col = ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(c1, c2, i / 4.0f), alpha);
                Render2DHelper.drawRoundedRectFloat(context, startX + i * step, centerY - barH * 0.5f, barW, barH, 0.8f, col);
            }
        } else {
            // Bars (default)
            float startX = vx + (vizW - 11.2f) * 0.5f;
            for (int i = 0; i < 4; i++) {
                float level = smoothBands[i];
                float barH = 3.2f + level * maxH;
                int barCol = ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(c1, c2, i / 3.0f), alpha);
                Render2DHelper.drawRoundedRectFloat(context, startX + i * 3.1f, centerY - barH * 0.5f, 1.9f, barH, 0.95f, barCol);
            }
        }
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null) {
            lastRendered = false;
            return;
        }
        TextureAssets.ensureInitialized();
        if (showMusic.isEnabled()) {
            SmtcBridge.getInstance().notifyConsumerActive();
        }
        if (showVisualizer.isEnabled() && audioReactive.isEnabled()) {
            AudioSpectrumBridge.getInstance().notifyConsumerActive();
        }

        long nowNanos = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.0001f, (nowNanos - lastFrameNanos) / 1.0e9f));
        lastFrameNanos = nowNanos;
        float rate = 1.0f - (float) Math.exp(-15.0f * dt);

        Theme theme = ThemeManager.getInstance().getCurrentTheme();
        int c1 = theme.getPrimaryColor();
        int c2 = theme.getSecondaryColor();

        HudAlertBus.ToggleAlert activeAlert = HudAlertBus.getInstance().getLatestActiveAlert();
        boolean expanded = activeAlert != null;
        if (activeAlert != null) {
            lastAlert = activeAlert;
        }

        SmtcBridge.TrackSnapshot track = showMusic.isEnabled() ? SmtcBridge.getInstance().getSnapshot() : null;
        boolean musicMode = !expanded && track != null && track.active() && !track.title().isBlank();
        boolean musicPlaying = musicMode && track.playing();
        double musicPosSec = musicMode ? track.interpolatedPositionSec() : 0.0;
        LyricsService.ActiveLyric lyric = (musicMode && showLyrics.isEnabled())
                ? LyricsService.getInstance().getActiveLine(track.artist(), track.title(), Math.round(musicPosSec * 1000.0))
                : null;

        updateVisualizerBands(dt, musicPlaying);

        String mediumFont = OpticumeFonts.KEY_HUD_MEDIUM;
        String semiboldFont = OpticumeFonts.KEY_HUD_SEMIBOLD;

        String timeStr = cachedTimeStr;
        String userStr = cachedUser;
        String serverStr = cachedServer;
        String fpsVal = String.valueOf(mc.getFps());
        String pingVal = String.valueOf(HudAlertBus.getPlayerPing(mc));

        float compactTextSize = 7.2f;
        float compactSubSize = 5.4f;
        float iconS = 7.2f;
        float logoS = 9.5f;
        float vizW = getVisualizerWidth();
        boolean blocksMode = separatorStyle.is("Blocks");
        boolean drawBlocks = blocksMode && !musicMode && expandBlend <= 0.02f;

        // Collect enabled idle segments
        int segCount = 0;
        if (showUser.isEnabled()) {
            segKind[segCount] = 0;
            segContentW[segCount] = iconS + 3.5f + HudPanelRenderer.measureHud(mediumFont, userStr, compactTextSize);
            segNumW[segCount] = 0.0f;
            segUnitW[segCount] = 0.0f;
            segCount++;
        }
        if (showServer.isEnabled()) {
            segKind[segCount] = 1;
            segContentW[segCount] = iconS + 3.5f + HudPanelRenderer.measureHud(mediumFont, serverStr, compactTextSize);
            segNumW[segCount] = 0.0f;
            segUnitW[segCount] = 0.0f;
            segCount++;
        }
        if (showTime.isEnabled()) {
            segKind[segCount] = 2;
            segContentW[segCount] = HudPanelRenderer.measureHud(mediumFont, timeStr, compactTextSize);
            segNumW[segCount] = 0.0f;
            segUnitW[segCount] = 0.0f;
            segCount++;
        }
        if (showFps.isEnabled()) {
            float nw = HudPanelRenderer.measureHud(mediumFont, fpsVal, compactTextSize);
            float uw = HudPanelRenderer.measureHud(mediumFont, "FPS", compactSubSize);
            segKind[segCount] = 3;
            segNumW[segCount] = nw;
            segUnitW[segCount] = uw;
            segContentW[segCount] = nw + 1.8f + uw;
            segCount++;
        }
        if (showPing.isEnabled()) {
            float nw = HudPanelRenderer.measureHud(mediumFont, pingVal, compactTextSize);
            float uw = HudPanelRenderer.measureHud(mediumFont, "MS", compactSubSize);
            segKind[segCount] = 4;
            segNumW[segCount] = nw;
            segUnitW[segCount] = uw;
            segContentW[segCount] = nw + 1.8f + uw;
            segCount++;
        }

        float sepWidth = getSeparatorWidth(mediumFont, compactTextSize);
        float sepGap = separatorStyle.is("None") ? 0.0f : 5.5f;
        float blockPadX = 6.5f;

        float segsTotalW = 0.0f;
        for (int i = 0; i < segCount; i++) {
            segsTotalW += segContentW[i];
        }
        float sepTotalW = segCount > 1 ? (segCount - 1) * (sepGap + sepWidth + sepGap) : 0.0f;
        float compactTargetW = computeCompactWidth(
                blocksMode, showLogo.isEnabled(), showVisualizer.isEnabled(), vizW,
                segCount, segsTotalW, sepTotalW
        );

        float leadOffset = 9.0f + (showLogo.isEnabled() ? logoS + 5.5f : 0.0f) + (showVisualizer.isEnabled() ? vizW + 6.5f : 0.0f);

        String musicTitle = musicMode
                ? (track.artist().isBlank() ? track.title() : track.title() + " — " + track.artist())
                : "";
        if (musicTitle.length() > 32) {
            musicTitle = musicTitle.substring(0, 30) + "..";
        }
        String musicSub = lyric != null ? lyric.current() : (musicMode ? (track.playing() ? "Playing" : "Paused") : "");
        if (musicSub.length() > 36) {
            musicSub = musicSub.substring(0, 34) + "..";
        }
        float musicTargetW = compactTargetW;
        if (musicMode) {
            float mTitleW = HudPanelRenderer.measureHud(semiboldFont, musicTitle, 7.0f);
            float mSubW = HudPanelRenderer.measureHud(mediumFont, musicSub, 6.2f);
            musicTargetW = Mth.clamp(leadOffset + 22.0f + Math.max(mTitleW, mSubW) + 18.0f, 178.0f, 260.0f);
        }

        float expandedTargetW = Math.max(COMPACT_INIT_W + 40.0f, compactTargetW + 32.0f);
        if (lastAlert != null) {
            String alertTitle = lastAlert.getTitle();
            String alertDesc = lastAlert.getBody() + lastAlert.getTag();
            if (alertDesc.length() > 42) {
                alertDesc = alertDesc.substring(0, 40) + "..";
            }
            float titleW = HudPanelRenderer.measureHud(mediumFont, alertTitle, 6.2f);
            float descW = HudPanelRenderer.measureHud(semiboldFont, alertDesc, 7.6f);
            expandedTargetW = Math.min(340.0f, Math.max(expandedTargetW, leadOffset + 18.0f + Math.max(titleW, descW) + 18.0f));
        }

        float targetW = expanded ? expandedTargetW : (musicMode ? musicTargetW : compactTargetW);
        float targetH = expanded ? EXPANDED_H : (musicMode ? MUSIC_H : COMPACT_H);

        curW += (targetW - curW) * rate;
        curH += (targetH - curH) * rate;
        if (Math.abs(targetW - curW) < 0.1f) curW = targetW;
        if (Math.abs(targetH - curH) < 0.1f) curH = targetH;

        expandBlend += ((expanded ? 1.0f : 0.0f) - expandBlend) * rate;
        if (Math.abs((expanded ? 1.0f : 0.0f) - expandBlend) < 0.005f) {
            expandBlend = expanded ? 1.0f : 0.0f;
        }
        if (expandBlend <= 0.005f && !expanded) {
            lastAlert = null;
        }

        float screenW = mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 960.0f;
        float screenH = mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 540.0f;
        float sc = dragWidget.getScale();
        float scaledW = curW * sc;
        float scaledH = curH * sc;

        // Invariant horizontal center anchor guarantees strictly symmetrical expansion/contraction on both left and right sides
        float anchorCenterX = autoCenter.isEnabled()
                ? (screenW * 0.5f)
                : (posX.getFloatValue() + COMPACT_INIT_W * sc * 0.5f);

        float drawX = Mth.clamp(anchorCenterX - scaledW * 0.5f, 4.0f, Math.max(4.0f, screenW - scaledW - 4.0f));
        float drawY = Mth.clamp(posY.getFloatValue(), 2.0f, Math.max(2.0f, screenH - scaledH - 2.0f));

        if (!dragWidget.isDragging()) {
            dragWidget.setBounds(curW, curH);
            dragWidget.syncExternalPosition(drawX, drawY);
        } else {
            drawX = dragWidget.getX();
            drawY = dragWidget.getY();
        }

        lastDrawX = drawX;
        lastDrawY = drawY;
        lastScaledW = scaledW;
        lastScaledH = scaledH;
        lastRendered = true;

        float centerY = drawY + curH * 0.5f;
        HudPanelRenderer.beginWidget("DynamicIsland");
        try {
            if (drawBlocks) {
                renderBlocksIdle(context, drawX, drawY, curH, centerY, c1, c2,
                        mediumFont, compactTextSize, compactSubSize, iconS, logoS, vizW,
                        userStr, serverStr, timeStr, fpsVal, pingVal, segCount, blockPadX);
                return;
            }

            float radius = curH * 0.5f;
            HudPanelRenderer.drawSurface(context, "DynamicIsland", drawX, drawY, curW, curH, radius,
                    236, expanded ? 62 : 40);

            context.enableScissor(Math.round(drawX + 3.0f), Math.round(drawY + 1.0f),
                    Math.round(drawX + curW - 3.0f), Math.round(drawY + curH - 1.0f));
            try {
                float leadX = drawX + 9.0f;
                if (showLogo.isEnabled()) {
                    HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_BOLT, leadX, centerY, logoS, c1, 1.0f);
                    leadX += logoS + 5.5f;
                }
                if (showVisualizer.isEnabled()) {
                    drawVisualizer(context, leadX, centerY, vizW, c1, c2, expandBlend, 1.0f);
                    leadX += vizW + 6.5f;
                }

                float idleAlpha = Mth.clamp(1.0f - expandBlend * 2.2f, 0.0f, 1.0f);
                float alertAlpha = Mth.clamp((expandBlend - 0.22f) * 1.55f, 0.0f, 1.0f);

                if (idleAlpha > 0.02f && musicMode) {
                    Identifier coverTex = CoverArtManager.getInstance().getTextureId();
                    float coverFade = CoverArtManager.getInstance().updateFade();
                    float tx = leadX;
                    if (coverTex != null && coverFade > 0.05f) {
                        float artS = 16.0f;
                        Render2DHelper.drawTextureFloat(context, coverTex, tx, centerY - artS * 0.5f, artS, artS,
                                ColorUtils.rgba(255, 255, 255, Math.round(255 * idleAlpha * coverFade)));
                        tx += artS + 5.0f;
                    }

                    HudPanelRenderer.drawHudText(context, semiboldFont, musicTitle, tx, drawY + 4.8f, 6.9f,
                            HudPanelRenderer.hudTextColor(idleAlpha));

                    float subY = drawY + 13.8f;
                    int islandBg = SystemTheme.isDark() ? 0xFF141517 : SystemTheme.surface();
                    if (lyric != null) {
                        float subW = HudPanelRenderer.measureHud(mediumFont, musicSub, 6.1f);
                        HudPanelRenderer.drawHudText(context, mediumFont, musicSub, tx, subY, 6.1f,
                                HudPanelRenderer.hudMutedColor(idleAlpha));
                        int scL = Math.max(Math.round(drawX + 3.0f), Math.round(tx));
                        int scR = Math.min(Math.round(drawX + curW - 3.0f), Math.round(tx + subW * lyric.progress()));
                        if (scR > scL) {
                            int lyricCol = SystemTheme.ensureContrastOn(c2, islandBg);
                            context.enableScissor(scL, Math.round(subY - 1.0f), scR, Math.round(subY + 9.0f));
                            try {
                                HudPanelRenderer.drawHudText(context, mediumFont, musicSub, tx, subY, 6.1f,
                                        ColorUtils.withAlpha(lyricCol, Math.round(250 * idleAlpha)));
                            } finally {
                                context.disableScissor();
                            }
                        }
                    } else {
                        int statusCol = SystemTheme.ensureContrastOn(c1, islandBg);
                        HudPanelRenderer.drawHudText(context, mediumFont, musicSub, tx, subY, 6.1f,
                                ColorUtils.withAlpha(statusCol, Math.round(220 * idleAlpha)));
                    }

                    float pct = track.durationSec() > 0.1
                            ? Mth.clamp((float) (musicPosSec / track.durationSec()), 0.0f, 1.0f)
                            : 0.0f;
                    float barInset = Math.max(15.0f, radius + 2.0f);
                    float trackW = Math.max(12.0f, curW - barInset * 2.0f);
                    float trackY = drawY + curH - 2.9f;
                    Render2DHelper.drawRoundedRectFloat(context, drawX + barInset, trackY, trackW, 1.4f, 0.7f,
                            SystemTheme.subtleTrack(idleAlpha));
                    if (pct > 0.01f) {
                        Render2DHelper.drawGradientRoundedRectFloat(context, drawX + barInset, trackY, trackW * pct, 1.4f, 0.7f,
                                ColorUtils.withAlpha(c1, Math.round(230 * idleAlpha)),
                                ColorUtils.withAlpha(c1, Math.round(230 * idleAlpha)),
                                ColorUtils.withAlpha(c2, Math.round(230 * idleAlpha)),
                                ColorUtils.withAlpha(c2, Math.round(230 * idleAlpha)));
                    }
                } else if (idleAlpha > 0.02f) {
                    float cx = leadX;
                    int mainCol = HudPanelRenderer.hudTextColor(0.96f * idleAlpha);
                    int mutedCol = HudPanelRenderer.hudMutedColor(0.90f * idleAlpha);
                    int divCol = ColorUtils.withAlpha(c1, Math.round(105 * idleAlpha));

                    for (int i = 0; i < segCount; i++) {
                        if (i > 0) {
                            cx = drawSeparator(context, mediumFont, cx, centerY, sepGap, sepWidth, compactTextSize, divCol, mutedCol);
                        }
                        cx = drawSegment(context, mediumFont, i, cx, centerY, compactTextSize, compactSubSize,
                                iconS, c1, mainCol, mutedCol, idleAlpha, userStr, serverStr, timeStr, fpsVal, pingVal);
                    }

                    // Live indicator dot on right edge
                    float pulse = 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 360.0);
                    float dotX = drawX + curW - 10.5f;
                    Render2DHelper.drawGlowingDot(context, dotX, centerY, 2.1f, 6.0f,
                            ColorUtils.withAlpha(0xFF22C55E, Math.round(245 * idleAlpha * (0.6f + 0.4f * pulse))));
                }

                if (alertAlpha > 0.02f && lastAlert != null) {
                    boolean state = lastAlert.enabled;
                    int badgeCol = state ? 0xFF22C55E : 0xFFEF4444;

                    float dotX = leadX + 3.0f;
                    Render2DHelper.drawGlowingDot(context, dotX, centerY - 1.0f, 2.7f, 7.0f,
                            ColorUtils.withAlpha(badgeCol, Math.round(248 * alertAlpha)));

                    float tx = dotX + 10.0f;
                    String title = lastAlert.getTitle();
                    String descName = lastAlert.getBody();
                    if (descName.length() > 42) {
                        descName = descName.substring(0, 40) + "..";
                    }
                    String statusTag = lastAlert.getTag();

                    int alertIslandBg = SystemTheme.isDark() ? 0xFF141517 : SystemTheme.surface();
                    int alertTextCol = SystemTheme.ensureContrastOn(badgeCol, alertIslandBg);
                    HudPanelRenderer.drawHudText(context, mediumFont, title, tx, drawY + 5.2f, 6.2f,
                            ColorUtils.withAlpha(alertTextCol, Math.round(235 * alertAlpha)));
                    HudPanelRenderer.drawHudText(context, semiboldFont, descName, tx, drawY + 13.8f, 7.6f,
                            HudPanelRenderer.hudTextColor(alertAlpha));

                    if (!statusTag.isEmpty()) {
                        float nameW = HudPanelRenderer.measureHud(semiboldFont, descName, 7.6f);
                        HudPanelRenderer.drawHudText(context, mediumFont, statusTag, tx + nameW + 1.5f, drawY + 14.3f, 6.6f,
                                ColorUtils.withAlpha(alertTextCol, Math.round(230 * alertAlpha)));
                    }

                    float agePct = Mth.clamp(1.0f - (lastAlert.getAgeSeconds() / 2.1f), 0.0f, 1.0f);
                    float barInset = Math.max(16.0f, radius + 3.0f);
                    float trackW = Math.max(12.0f, curW - barInset * 2.0f);
                    float trackY = drawY + curH - 3.2f;
                    Render2DHelper.drawRoundedRectFloat(context, drawX + barInset, trackY, trackW, 1.6f, 0.8f,
                            SystemTheme.subtleTrack(alertAlpha));
                    if (agePct > 0.01f) {
                        Render2DHelper.drawGradientRoundedRectFloat(context, drawX + barInset, trackY, trackW * agePct, 1.6f, 0.8f,
                                ColorUtils.withAlpha(badgeCol, Math.round(235 * alertAlpha)),
                                ColorUtils.withAlpha(badgeCol, Math.round(235 * alertAlpha)),
                                ColorUtils.withAlpha(c2, Math.round(235 * alertAlpha)),
                                ColorUtils.withAlpha(c2, Math.round(235 * alertAlpha)));
                    }
                }
            } finally {
                context.disableScissor();
            }
        } finally {
            HudPanelRenderer.endWidget();
        }
    }

    private void renderBlocksIdle(GuiGraphicsExtractor context, float drawX, float drawY, float h, float centerY,
                                  int c1, int c2, String font, float textSize, float subSize,
                                  float iconS, float logoS, float vizW,
                                  String userStr, String serverStr, String timeStr, String fpsVal, String pingVal,
                                  int segCount, float blockPadX) {
        int mainCol = HudPanelRenderer.hudTextColor(0.96f);
        int mutedCol = HudPanelRenderer.hudMutedColor(0.90f);
        float bx = drawX;
        int drawn = 0;

        if (showLogo.isEnabled()) {
            HudPanelRenderer.drawSurface(context, "DynamicIsland", bx, drawY, h, h, BLOCK_RADIUS, 234, 38);
            HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_BOLT, bx + (h - logoS) * 0.5f, centerY, logoS, c1, 1.0f);
            bx += h + BLOCK_GAP;
            drawn++;
        }
        if (showVisualizer.isEnabled()) {
            float bw = vizW + 12.0f;
            HudPanelRenderer.drawSurface(context, "DynamicIsland", bx, drawY, bw, h, BLOCK_RADIUS, 234, 34);
            drawVisualizer(context, bx + 6.0f, centerY, vizW, c1, c2, 0.0f, 1.0f);
            bx += bw + BLOCK_GAP;
            drawn++;
        }
        for (int i = 0; i < segCount; i++) {
            float bw = segContentW[i] + blockPadX * 2.0f;
            HudPanelRenderer.drawSurface(context, "DynamicIsland", bx, drawY, bw, h, BLOCK_RADIUS, 234, 34);
            drawSegment(context, font, i, bx + blockPadX, centerY, textSize, subSize,
                    iconS, c1, mainCol, mutedCol, 1.0f, userStr, serverStr, timeStr, fpsVal, pingVal);
            bx += bw + BLOCK_GAP;
            drawn++;
        }
        if (drawn == 0) {
            HudPanelRenderer.drawSurface(context, "DynamicIsland", bx, drawY, h, h, BLOCK_RADIUS, 234, 34);
            Render2DHelper.drawGlowingDot(context, bx + h * 0.5f, centerY, 2.2f, 6.0f, 0xFF22C55E);
        }
    }

    private float getSeparatorWidth(String font, float textSize) {
        if (separatorStyle.is("Pipe")) return 1.4f;
        if (separatorStyle.is("Slash")) return HudPanelRenderer.measureHud(font, "/", textSize);
        if (separatorStyle.is("Dot")) return 2.2f;
        return 8.0f; // None
    }

    private float drawSeparator(GuiGraphicsExtractor context, String font, float cx, float centerY,
                                float sepGap, float sepW, float textSize, int divCol, int mutedCol) {
        if (separatorStyle.is("None")) {
            return cx + sepW;
        }
        cx += sepGap;
        if (separatorStyle.is("Slash")) {
            HudPanelRenderer.drawHudText(context, font, "/", cx, centerY - textSize * 0.5f, textSize, mutedCol);
        } else if (separatorStyle.is("Dot")) {
            Render2DHelper.drawCircle(context, cx + sepW * 0.5f, centerY, 1.1f, divCol);
        } else {
            // Pipe
            Render2DHelper.drawRoundedRectFloat(context, cx, centerY - 3.0f, sepW, 6.0f, 0.7f, divCol);
        }
        return cx + sepW + sepGap;
    }

    private float drawSegment(GuiGraphicsExtractor context, String font, int idx, float cx, float centerY,
                              float textSize, float subSize, float iconS, int c1, int mainCol, int mutedCol,
                              float alpha, String userStr, String serverStr, String timeStr, String fpsVal, String pingVal) {
        int kind = segKind[idx];
        switch (kind) {
            case 0 -> { // User
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_USER, cx, centerY, iconS, c1, alpha);
                cx += iconS + 3.5f;
                HudPanelRenderer.drawHudText(context, font, userStr, cx, centerY - textSize * 0.5f, textSize, mainCol);
                return cx + (segContentW[idx] - iconS - 3.5f);
            }
            case 1 -> { // Server
                HudPanelRenderer.drawGlowIcon(context, TextureAssets.DESIRE_HUD_HOME, cx, centerY, iconS, c1, alpha);
                cx += iconS + 3.5f;
                HudPanelRenderer.drawHudText(context, font, serverStr, cx, centerY - textSize * 0.5f, textSize, mainCol);
                return cx + (segContentW[idx] - iconS - 3.5f);
            }
            case 2 -> { // Time
                HudPanelRenderer.drawHudText(context, font, timeStr, cx, centerY - textSize * 0.5f, textSize, mainCol);
                return cx + segContentW[idx];
            }
            case 3 -> { // FPS
                HudPanelRenderer.drawHudText(context, font, fpsVal, cx, centerY - textSize * 0.5f, textSize, mainCol);
                cx += segNumW[idx] + 1.8f;
                HudPanelRenderer.drawHudText(context, font, "FPS", cx, centerY - subSize * 0.35f, subSize, mutedCol);
                return cx + segUnitW[idx];
            }
            default -> { // Ping
                HudPanelRenderer.drawHudText(context, font, pingVal, cx, centerY - textSize * 0.5f, textSize, mainCol);
                cx += segNumW[idx] + 1.8f;
                HudPanelRenderer.drawHudText(context, font, "MS", cx, centerY - subSize * 0.35f, subSize, mutedCol);
                return cx + segUnitW[idx];
            }
        }
    }
}
