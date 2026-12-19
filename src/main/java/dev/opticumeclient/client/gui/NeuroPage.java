package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.combat.neuro.NeuroQuickEvaluator;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaConfig;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaGuard;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaLauncher;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * ClickGUI page for managing Neuro GRU combat rotation datasets, merge/delete workflows,
 * quick quality evaluation, non-blocking training, and the Singleplayer sparring arena.
 */
public final class NeuroPage {
    private static final int MIN_EPOCHS = 1;
    private static final int MAX_EPOCHS = 30;
    private static final float MIN_LR = 0.002f;
    private static final float MAX_LR = 0.050f;
    private static final long CONFIRM_WINDOW_MS = 3000L;

    private int subTab = 0; // 0 = Train & Test, 1 = Arena [SP]
    private int epochs = 8;
    private float learningRate = 0.015f;
    private boolean evalHoldoutOnly = false;

    private final StringBuilder newDatasetName = new StringBuilder();
    private boolean typingDataset = false;

    private final Set<String> selectedDatasets = new LinkedHashSet<>();
    private String confirmDeleteName = null;
    private long confirmDeleteExpireMs = 0L;
    private long confirmBulkDeleteExpireMs = 0L;

    private int draggingSlider = 0; // 1 = epochs, 2 = lr
    private float sliderX, sliderW;

    private float listScroll = 0.0f;
    private float listTargetScroll = 0.0f;
    private float listMaxScroll = 0.0f;

    private float lastLrValue = Float.NaN;
    private String lastFormattedLr = "0.015";
    private float lastLossVal = Float.NaN;
    private int lastTrainedSamples = -1;
    private String lastFormattedLoss = "Loss: 0.00000  ·  Trained: 0";

    public void unfocus() {
        typingDataset = false;
        draggingSlider = 0;
        confirmDeleteName = null;
        confirmBulkDeleteExpireMs = 0L;
    }

    public boolean isTyping() {
        return typingDataset;
    }

    public void resetScroll() {
        listScroll = 0.0f;
        listTargetScroll = 0.0f;
    }

    public void render(GuiGraphicsExtractor context, float dt, float x, float y, float w, float h,
                       int mouseX, int mouseY, float alpha) {
        TextureAssets.ensureInitialized();
        NeuroDatasetRecorder recorder = NeuroDatasetRecorder.getInstance();
        GruRotationModel model = GruRotationModel.getInstance();

        float pad = 10.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = Math.max(120.0f, w - pad * 2.0f);
        float ih = Math.max(120.0f, h - pad * 2.0f);

        float gap = 10.0f;
        float leftW = Math.round(iw * 0.56f);
        float rightW = Math.max(100.0f, iw - leftW - gap);
        float rightX = ix + leftW + gap;

        renderLeftColumn(context, recorder, model, ix, iy, leftW, ih, mouseX, mouseY, alpha);
        renderDatasetsColumn(context, dt, recorder, rightX, iy, rightW, ih, mouseX, mouseY, alpha);
    }

    private void renderLeftColumn(GuiGraphicsExtractor context, NeuroDatasetRecorder recorder, GruRotationModel model,
                                  float x, float y, float w, float h, int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);

        // Compact sub-tabs in left column so Mini (545x335) stays unclipped
        float tabH = 18.0f;
        float tabGap = 5.0f;
        float tabW = (w - tabGap) * 0.5f;
        drawSubTab(context, x, y, tabW, tabH, "Train & Test", subTab == 0,
                isInside(mouseX, mouseY, x, y, tabW, tabH), accent, alpha);
        drawSubTab(context, x + tabW + tabGap, y, tabW, tabH, "Arena [SP]", subTab == 1,
                isInside(mouseX, mouseY, x + tabW + tabGap, y, tabW, tabH), accent, alpha);

        float bodyY = y + tabH + 5.0f;
        float bodyH = Math.max(80.0f, h - tabH - 5.0f);
        if (subTab == 1) {
            renderArenaPanel(context, recorder, x, bodyY, w, bodyH, mouseX, mouseY, alpha, accent);
        } else {
            renderTrainAndCheckPanels(context, recorder, model, x, bodyY, w, bodyH, mouseX, mouseY, alpha, accent);
        }
    }

    private static void drawSubTab(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                   String label, boolean active, boolean hov, int accent, float alpha) {
        int bg = active
                ? ColorUtils.interpolateColor(accent, 0xFFFFFFFF, hov ? 0.14f : 0.0f)
                : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 5.0f, SystemTheme.fade(bg, alpha));
        if (!active) {
            Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 5.0f, 0.85f, SystemTheme.fade(SystemTheme.border(), alpha));
        }
        int txtCol = active ? SystemTheme.contrastOn(bg) : SystemTheme.foreground();
        Render2DHelper.drawCenteredText(context, label, x + w * 0.5f, y + 5.5f,
                ColorUtils.withAlphaFactor(txtCol, alpha), false);
    }

    private void renderTrainAndCheckPanels(GuiGraphicsExtractor context, NeuroDatasetRecorder recorder, GruRotationModel model,
                                           float x, float y, float w, float h, int mouseX, int mouseY, float alpha, int accent) {
        boolean rec = recorder.isRecording();
        int samples = recorder.getSampleCount();
        String activeName = recorder.getActiveDatasetName();

        // 1. Recorder Card
        float recH = 60.0f;
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, recH, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, recH, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        Render2DHelper.drawScaledText(context, "Trajectory Recorder", x + 9.0f, y + 7.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.82f, false);

        String statusTag = rec ? "REC" : "IDLE";
        int statusCol = rec ? 0xFFEF4444 : SystemTheme.mutedFg();
        float tagW = Render2DHelper.getTextWidth(statusTag, 0.62f) + 12.0f;
        float tagX = x + w - 9.0f - tagW;
        Render2DHelper.drawRoundedRectFloat(context, tagX, y + 5.5f, tagW, 12.0f, 4.0f,
                ColorUtils.withAlpha(statusCol, Math.round((rec ? 42 : 24) * alpha)));
        Render2DHelper.drawCircle(context, tagX + 5.5f, y + 11.5f, 2.0f, ColorUtils.withAlphaFactor(statusCol, alpha));
        Render2DHelper.drawScaledText(context, statusTag, tagX + 10.0f, y + 8.0f,
                ColorUtils.withAlphaFactor(statusCol, alpha), 0.62f, false);

        String dsInfo = Render2DHelper.trimToWidth("Dataset: " + activeName + " (" + samples + " samples)", 0.68f, w - 18.0f);
        Render2DHelper.drawScaledText(context, dsInfo, x + 9.0f, y + 20.5f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.68f, false);

        float btnY = y + 34.0f;
        float btnH = 19.0f;
        float clearW = 54.0f;
        float toggleW = Math.max(60.0f, w - 18.0f - clearW - 6.0f);

        boolean tHov = isInside(mouseX, mouseY, x + 9.0f, btnY, toggleW, btnH);
        int toggleBg = rec
                ? ColorUtils.interpolateColor(0xFFDC2626, 0xFFFFFFFF, tHov ? 0.16f : 0.0f)
                : ColorUtils.interpolateColor(accent, 0xFFFFFFFF, tHov ? 0.18f : 0.0f);
        Render2DHelper.drawRoundedRectFloat(context, x + 9.0f, btnY, toggleW, btnH, 5.5f,
                ColorUtils.withAlphaFactor(toggleBg, alpha));
        int recTextCol = SystemTheme.contrastOn(toggleBg);
        Render2DHelper.drawCenteredText(context, rec ? "Stop Recording" : "Start Recording",
                x + 9.0f + toggleW * 0.5f, btnY + 6.0f,
                SystemTheme.fade(recTextCol, alpha), false);

        float clearX = x + 9.0f + toggleW + 6.0f;
        boolean cHov = isInside(mouseX, mouseY, clearX, btnY, clearW, btnH);
        Render2DHelper.drawRoundedRectFloat(context, clearX, btnY, clearW, btnH, 5.5f,
                SystemTheme.fade(cHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, clearX, btnY, clearW, btnH, 5.5f, 0.9f,
                SystemTheme.fade(cHov ? SystemTheme.DANGER : SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, "Clear", clearX + clearW * 0.5f, btnY + 6.0f,
                SystemTheme.fade(cHov ? SystemTheme.DANGER : SystemTheme.foreground(), alpha), false);

        // 2. Training & Quick Check Card
        float trainY = y + recH + 6.0f;
        float trainH = Math.max(100.0f, h - recH - 6.0f);
        Render2DHelper.drawRoundedRectFloat(context, x, trainY, w, trainH, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, trainY, w, trainH, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        Render2DHelper.drawScaledText(context, "GRU Model", x + 9.0f, trainY + 7.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.82f, false);

        String modePill = evalHoldoutOnly ? "Eval: 20%" : "Eval: All";
        float modePillW = Render2DHelper.getTextWidth(modePill, 0.62f) + 10.0f;
        float modePillX = x + w - 9.0f - modePillW;
        boolean mpHov = isInside(mouseX, mouseY, modePillX, trainY + 5.5f, modePillW, 13.0f);
        Render2DHelper.drawRoundedRectFloat(context, modePillX, trainY + 5.5f, modePillW, 13.0f, 3.5f,
                SystemTheme.fade(mpHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, modePillX, trainY + 5.5f, modePillW, 13.0f, 3.5f, 0.7f,
                SystemTheme.fade(SystemTheme.border(), alpha));
        Render2DHelper.drawScaledText(context, modePill, modePillX + 5.0f, trainY + 8.5f,
                SystemTheme.fade(mpHov ? accent : SystemTheme.mutedFg(), alpha), 0.62f, false);

        float sx = x + 9.0f;
        float sw = w - 18.0f;

        float epY = trainY + 22.0f;
        float epFrac = (epochs - MIN_EPOCHS) / (float) (MAX_EPOCHS - MIN_EPOCHS);
        drawSlider(context, sx, epY, sw, "Epochs", String.valueOf(epochs), epFrac,
                draggingSlider == 1 || isInside(mouseX, mouseY, sx, epY, sw, 20.0f), accent, alpha);

        float lrY = epY + 25.0f;
        float lrFrac = (learningRate - MIN_LR) / (MAX_LR - MIN_LR);
        if (learningRate != lastLrValue) {
            lastLrValue = learningRate;
            lastFormattedLr = String.format(Locale.US, "%.3f", learningRate);
        }
        drawSlider(context, sx, lrY, sw, "Learning Rate", lastFormattedLr, lrFrac,
                draggingSlider == 2 || isInside(mouseX, mouseY, sx, lrY, sw, 20.0f), accent, alpha);

        // Action row: [Train Async] [Check] [Reset]
        float actY = lrY + 26.0f;
        float actH = 19.0f;
        float btnGap = 5.0f;
        float checkW = Math.round(sw * 0.27f);
        float resetW = Math.round(sw * 0.25f);
        float trainW = Math.max(54.0f, sw - checkW - resetW - btnGap * 2.0f);

        boolean isTraining = model.isTraining();
        boolean isEvaluating = model.isEvaluating();
        boolean canTrain = !isTraining && samples >= 8;
        boolean trHov = canTrain && isInside(mouseX, mouseY, sx, actY, trainW, actH);

        int trainBg = isTraining
                ? SystemTheme.elevated()
                : (canTrain ? ColorUtils.interpolateColor(accent, 0xFFFFFFFF, trHov ? 0.18f : 0.0f) : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, sx, actY, trainW, actH, 5.0f, SystemTheme.fade(trainBg, alpha));
        if (!canTrain && !isTraining) {
            Render2DHelper.drawRoundedOutlineFloat(context, sx, actY, trainW, actH, 5.0f, 0.9f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
        String trainLabel = isTraining
                ? ("Train " + model.getCurrentEpoch() + "/" + model.getTotalEpochs())
                : (samples < 8 ? "Need 8+" : "Train Async");
        int trainTextCol = isTraining
                ? SystemTheme.foreground()
                : (canTrain ? SystemTheme.contrastOn(trainBg) : SystemTheme.mutedFg());
        Render2DHelper.drawCenteredText(context, Render2DHelper.trimToWidth(trainLabel, 0.68f, trainW - 6.0f),
                sx + trainW * 0.5f, actY + 6.0f, ColorUtils.withAlphaFactor(trainTextCol, alpha), false);

        float checkX = sx + trainW + btnGap;
        boolean chHov = !isTraining && !isEvaluating && isInside(mouseX, mouseY, checkX, actY, checkW, actH);
        Render2DHelper.drawRoundedRectFloat(context, checkX, actY, checkW, actH, 5.0f,
                SystemTheme.fade(chHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, checkX, actY, checkW, actH, 5.0f, 0.9f,
                SystemTheme.fade(chHov ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, isEvaluating ? "..." : "Check",
                checkX + checkW * 0.5f, actY + 6.0f,
                SystemTheme.fade(isTraining ? SystemTheme.mutedFg() : SystemTheme.foreground(), alpha), false);

        float resetX = checkX + checkW + btnGap;
        boolean rHov = !isTraining && isInside(mouseX, mouseY, resetX, actY, resetW, actH);
        Render2DHelper.drawRoundedRectFloat(context, resetX, actY, resetW, actH, 5.0f,
                SystemTheme.fade(rHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, resetX, actY, resetW, actH, 5.0f, 0.9f,
                SystemTheme.fade(rHov ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, "Reset", resetX + resetW * 0.5f, actY + 6.0f,
                SystemTheme.fade(isTraining ? SystemTheme.mutedFg() : SystemTheme.foreground(), alpha), false);

        // Progress & Quick Check summary box
        float statY = actY + actH + 6.0f;
        float statH = Math.max(32.0f, trainY + trainH - statY - 7.0f);
        Render2DHelper.drawRoundedRectFloat(context, sx, statY, sw, statH, 5.5f, SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, sx, statY, sw, statH, 5.5f, 0.8f, SystemTheme.fade(SystemTheme.border(), alpha * 0.8f));

        float prog = model.getTrainProgress();
        float barX = sx + 7.0f;
        float barW = sw - 14.0f;
        float barY = statY + 6.0f;
        Render2DHelper.drawRoundedRectFloat(context, barX, barY, barW, 4.0f, 2.0f,
                SystemTheme.fade(SystemTheme.subtleTrack(0.11f), alpha));
        if (prog > 0.005f) {
            int c2 = ThemeManager.getInstance().getCurrentTheme().getSecondaryColor();
            Render2DHelper.drawGradientRoundedRectFloat(context, barX, barY, Math.max(4.0f, barW * prog), 4.0f, 2.0f,
                    ColorUtils.withAlphaFactor(accent, alpha), ColorUtils.withAlphaFactor(accent, alpha),
                    ColorUtils.withAlphaFactor(c2, alpha), ColorUtils.withAlphaFactor(c2, alpha));
        }

        NeuroQuickEvaluator.QuickCheckReport report = NeuroQuickEvaluator.getLastReport();
        if (report != null && !isTraining) {
            int vCol = switch (report.verdict()) {
                case PASS -> SystemTheme.SUCCESS;
                case WARN -> 0xFFF59E0B;
                case FAIL -> SystemTheme.DANGER;
            };
            String badge = report.verdict().name();
            float bW = Render2DHelper.getTextWidth(badge, 0.60f) + 8.0f;
            Render2DHelper.drawRoundedRectFloat(context, barX, statY + 13.0f, bW, 11.0f, 3.0f,
                    ColorUtils.withAlpha(vCol, Math.round(45 * alpha)));
            Render2DHelper.drawScaledText(context, badge, barX + 4.0f, statY + 15.0f,
                    ColorUtils.withAlphaFactor(vCol, alpha), 0.60f, false);

            String metrics = String.format(Locale.US, "MAE %.1f/%.1f° · Dir %.0f%% · %+.1f%% · %.1fus",
                    report.maeYawDeg(), report.maePitchDeg(), report.directionAgreementPct(),
                    report.deltaRmsePct(), report.avgInferenceMicros());
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(metrics, 0.62f, barW - bW - 5.0f),
                    barX + bW + 5.0f, statY + 15.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.62f, false);

            String hint = report.hints().isEmpty() ? report.datasetName() : report.hints().get(0);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(hint, 0.60f, barW),
                    barX, statY + 27.0f, ColorUtils.withAlphaFactor(vCol, alpha), 0.60f, false);
        } else {
            float curLoss = model.getLastLoss();
            int curTrained = model.getLastTrainedSamples();
            if (curLoss != lastLossVal || curTrained != lastTrainedSamples) {
                lastLossVal = curLoss;
                lastTrainedSamples = curTrained;
                lastFormattedLoss = String.format(Locale.US, "Loss: %.5f  ·  Trained: %d", curLoss, curTrained);
            }
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(lastFormattedLoss, 0.66f, barW),
                    barX, statY + 14.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.66f, false);

            String subLine;
            int subCol = SystemTheme.mutedFg();
            if (!model.getLastTrainError().isEmpty()) {
                subLine = model.getLastTrainError();
                subCol = SystemTheme.DANGER;
            } else if (model.hasSaveFailed()) {
                subLine = "Warning: failed to save gru_weights.json";
                subCol = SystemTheme.DANGER;
            } else if (isTraining) {
                subLine = "Epoch " + model.getCurrentEpoch() + " / " + model.getTotalEpochs() + "...";
                subCol = accent;
            } else if (model.getLastTrainDurationMs() > 0L) {
                subLine = "Last run: " + model.getLastTrainDurationMs() + " ms · Click Check to validate";
                subCol = SystemTheme.SUCCESS;
            } else {
                subLine = "Ready · Click Check or select Neuro (GRU)";
            }
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(subLine, 0.62f, barW),
                    barX, statY + 26.0f, ColorUtils.withAlphaFactor(subCol, alpha), 0.62f, false);
        }
    }

    private void renderArenaPanel(GuiGraphicsExtractor context, NeuroDatasetRecorder recorder,
                                  float x, float y, float w, float h, int mouseX, int mouseY, float alpha, int accent) {
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        Minecraft mc = Minecraft.getInstance();
        boolean spAllowed = NeuroArenaGuard.canLaunchFromClient(mc);
        boolean inArena = NeuroArenaGuard.isInDedicatedArena(mc);

        Render2DHelper.drawScaledText(context, "Training Arena", x + 9.0f, y + 8.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.84f, false);

        String guardBadge = spAllowed ? "SP ONLY" : "MP LOCKED";
        int badgeCol = spAllowed ? SystemTheme.SUCCESS : SystemTheme.DANGER;
        float bW = Render2DHelper.getTextWidth(guardBadge, 0.60f) + 10.0f;
        Render2DHelper.drawRoundedRectFloat(context, x + w - 9.0f - bW, y + 6.5f, bW, 12.0f, 4.0f,
                ColorUtils.withAlpha(badgeCol, Math.round(38 * alpha)));
        Render2DHelper.drawScaledText(context, guardBadge, x + w - 9.0f - bW + 5.0f, y + 9.0f,
                ColorUtils.withAlphaFactor(badgeCol, alpha), 0.60f, false);

        float ix = x + 9.0f;
        float iw = w - 18.0f;

        if (!spAllowed) {
            Render2DHelper.drawRoundedRectFloat(context, ix, y + 28.0f, iw, 56.0f, 6.0f,
                    ColorUtils.withAlpha(SystemTheme.DANGER, Math.round(28 * alpha)));
            Render2DHelper.drawRoundedOutlineFloat(context, ix, y + 28.0f, iw, 56.0f, 6.0f, 0.9f,
                    ColorUtils.withAlphaFactor(SystemTheme.DANGER, alpha * 0.8f));
            Render2DHelper.drawScaledText(context, "Singleplayer Only Guard Active", ix + 8.0f, y + 36.0f,
                    ColorUtils.withAlphaFactor(SystemTheme.DANGER, alpha), 0.72f, false);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth("Blocked on multiplayer / LAN worlds.", 0.65f, iw - 16.0f),
                    ix + 8.0f, y + 51.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.65f, false);
            Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth("Disconnect to Singleplayer to launch.", 0.62f, iw - 16.0f),
                    ix + 8.0f, y + 64.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.62f, false);
            return;
        }

        Render2DHelper.drawScaledText(context, "Mannequin Bot Mode:", ix, y + 25.0f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.66f, false);

        // 2x2 grid for 4 BotModes
        NeuroArenaConfig.BotMode[] modes = NeuroArenaConfig.BotMode.values();
        NeuroArenaConfig.BotMode curMode = NeuroArenaConfig.getBotMode();
        float mGap = 5.0f;
        float mW = (iw - mGap) * 0.5f;
        float mH = 19.0f;
        float mY0 = y + 36.0f;
        for (int i = 0; i < modes.length; i++) {
            int col = i % 2;
            int row = i / 2;
            float bx = ix + col * (mW + mGap);
            float by = mY0 + row * (mH + 4.0f);
            boolean active = modes[i] == curMode;
            boolean hov = isInside(mouseX, mouseY, bx, by, mW, mH);
            int bg = active
                    ? ColorUtils.interpolateColor(accent, 0xFFFFFFFF, hov ? 0.14f : 0.0f)
                    : (hov ? SystemTheme.elevated() : SystemTheme.surface());
            Render2DHelper.drawRoundedRectFloat(context, bx, by, mW, mH, 5.0f, SystemTheme.fade(bg, alpha));
            if (!active) {
                Render2DHelper.drawRoundedOutlineFloat(context, bx, by, mW, mH, 5.0f, 0.85f,
                        SystemTheme.fade(SystemTheme.border(), alpha));
            }
            int tc = active ? SystemTheme.contrastOn(bg) : SystemTheme.foreground();
            Render2DHelper.drawCenteredText(context, modes[i].label(), bx + mW * 0.5f, by + 6.0f,
                    ColorUtils.withAlphaFactor(tc, alpha), false);
        }

        // Practice & Auto-Record toggles
        float togY = mY0 + 2 * (mH + 4.0f) + 6.0f;
        float togW = (iw - mGap) * 0.5f;
        float togH = 20.0f;
        drawArenaToggle(context, ix, togY, togW, togH,
                "Practice: " + (NeuroArenaConfig.isPracticeNoDeath() ? "ON" : "OFF"),
                NeuroArenaConfig.isPracticeNoDeath(),
                isInside(mouseX, mouseY, ix, togY, togW, togH), accent, alpha);
        drawArenaToggle(context, ix + togW + mGap, togY, togW, togH,
                "Auto-Rec: " + (NeuroArenaConfig.isAutoRecord() ? "ON" : "OFF"),
                NeuroArenaConfig.isAutoRecord(),
                isInside(mouseX, mouseY, ix + togW + mGap, togY, togW, togH), accent, alpha);

        // Action row
        float actY = togY + togH + 8.0f;
        float actH = 22.0f;
        if (!inArena) {
            boolean lHov = isInside(mouseX, mouseY, ix, actY, iw, actH);
            int lBg = ColorUtils.interpolateColor(accent, 0xFFFFFFFF, lHov ? 0.16f : 0.0f);
            Render2DHelper.drawRoundedRectFloat(context, ix, actY, iw, actH, 5.5f, ColorUtils.withAlphaFactor(lBg, alpha));
            Render2DHelper.drawCenteredText(context, "Launch Isolated Neuro Arena", ix + iw * 0.5f, actY + 7.5f,
                    ColorUtils.withAlphaFactor(SystemTheme.contrastOn(lBg), alpha), false);
        } else {
            boolean botOn = NeuroArenaConfig.isBotEnabled();
            float resetW = 64.0f;
            float botW = iw - resetW - 6.0f;
            boolean bHov = isInside(mouseX, mouseY, ix, actY, botW, actH);
            int bBg = botOn
                    ? ColorUtils.interpolateColor(0xFFDC2626, 0xFFFFFFFF, bHov ? 0.14f : 0.0f)
                    : ColorUtils.interpolateColor(accent, 0xFFFFFFFF, bHov ? 0.16f : 0.0f);
            Render2DHelper.drawRoundedRectFloat(context, ix, actY, botW, actH, 5.5f, ColorUtils.withAlphaFactor(bBg, alpha));
            Render2DHelper.drawCenteredText(context, botOn ? "Stop Bot" : "Spawn Bot",
                    ix + botW * 0.5f, actY + 7.5f,
                    ColorUtils.withAlphaFactor(SystemTheme.contrastOn(bBg), alpha), false);

            float rx = ix + botW + 6.0f;
            boolean rHov = isInside(mouseX, mouseY, rx, actY, resetW, actH);
            Render2DHelper.drawRoundedRectFloat(context, rx, actY, resetW, actH, 5.5f,
                    SystemTheme.fade(rHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
            Render2DHelper.drawRoundedOutlineFloat(context, rx, actY, resetW, actH, 5.5f, 0.9f,
                    SystemTheme.fade(rHov ? accent : SystemTheme.border(), alpha));
            Render2DHelper.drawCenteredText(context, "Reset", rx + resetW * 0.5f, actY + 7.5f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), false);
        }

        // Info box at bottom
        float infoY = actY + actH + 8.0f;
        float infoH = Math.max(30.0f, y + h - 8.0f - infoY);
        Render2DHelper.drawRoundedRectFloat(context, ix, infoY, iw, infoH, 5.5f, SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, infoY, iw, infoH, 5.5f, 0.8f,
                SystemTheme.fade(SystemTheme.border(), alpha * 0.8f));
        String line1 = inArena
                ? ("World: opticume_neuro_arena · Bot: " + (NeuroArenaConfig.getActiveBotUuid() != null ? "ACTIVE" : "IDLE"))
                : "Dedicated flat arena world (25x25, safe)";
        String line2 = "REC: " + (recorder.isRecording() ? ("ON (" + recorder.getSampleCount() + " samp)") : "IDLE")
                + " · Aura targets arena bot automatically";
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line1, 0.63f, iw - 14.0f),
                ix + 7.0f, infoY + 7.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.63f, false);
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(line2, 0.60f, iw - 14.0f),
                ix + 7.0f, infoY + 19.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.60f, false);
    }

    private static void drawArenaToggle(GuiGraphicsExtractor context, float x, float y, float w, float h,
                                        String label, boolean on, boolean hov, int accent, float alpha) {
        int bg = on ? ColorUtils.withAlpha(accent, 34) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 5.0f, ColorUtils.withAlphaFactor(bg, alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 5.0f, 0.85f,
                SystemTheme.fade(on ? accent : SystemTheme.border(), alpha));
        int labelCol = on
                ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                : SystemTheme.foreground();
        Render2DHelper.drawCenteredText(context, Render2DHelper.trimToWidth(label, 0.65f, w - 6.0f),
                x + w * 0.5f, y + 6.5f,
                ColorUtils.withAlphaFactor(labelCol, alpha), false);
    }

    private void renderDatasetsColumn(GuiGraphicsExtractor context, float dt, NeuroDatasetRecorder recorder,
                                      float x, float y, float w, float h, int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(ThemeShimmerScope.GUI_ACCENTS, 0);
        long now = System.currentTimeMillis();
        if (confirmDeleteName != null && now > confirmDeleteExpireMs) {
            confirmDeleteName = null;
        }
        if (confirmBulkDeleteExpireMs > 0L && now > confirmBulkDeleteExpireMs) {
            confirmBulkDeleteExpireMs = 0L;
        }

        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        float pad = 9.0f;
        float ix = x + pad;
        float iw = w - pad * 2.0f;

        Render2DHelper.drawScaledText(context, "Datasets (.csv)", ix, y + 7.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.84f, false);
        if (!selectedDatasets.isEmpty()) {
            String selTxt = selectedDatasets.size() + " sel";
            float sw = Render2DHelper.getTextWidth(selTxt, 0.62f);
            int selCol = SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.bg());
            Render2DHelper.drawScaledText(context, selTxt, ix + iw - sw, y + 8.5f,
                    ColorUtils.withAlphaFactor(selCol, alpha), 0.62f, false);
        }

        // Input + Create button
        float barY = y + 21.0f;
        float barH = 19.0f;
        float createW = 44.0f;
        float fieldW = Math.max(40.0f, iw - createW - 5.0f);

        Render2DHelper.drawRoundedRectFloat(context, ix, barY, fieldW, barH, 5.0f, SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, barY, fieldW, barH, 5.0f, 1.0f,
                SystemTheme.fade(typingDataset ? accent : SystemTheme.border(), alpha));

        String shown = newDatasetName.toString();
        float tx = ix + 6.0f;
        float maxTxtW = fieldW - 12.0f;
        while (!shown.isEmpty() && Render2DHelper.getTextWidth(shown, 0.68f) > maxTxtW) {
            shown = shown.substring(1);
        }
        if (shown.isEmpty() && !typingDataset) {
            Render2DHelper.drawScaledText(context, "New dataset..", tx, barY + 6.0f,
                    SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.75f), 0.68f, false);
        } else {
            Render2DHelper.drawScaledText(context, shown, tx, barY + 6.0f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.68f, false);
            if (typingDataset && (now / 500L) % 2L == 0L) {
                float cx = tx + Render2DHelper.getTextWidth(shown, 0.68f) + 1.0f;
                Render2DHelper.drawRect(context, cx, barY + 4.5f, 1.0f, 10.0f, SystemTheme.fade(SystemTheme.foreground(), alpha));
            }
        }

        float createX = ix + iw - createW;
        boolean crHov = isInside(mouseX, mouseY, createX, barY, createW, barH);
        int createFill = ColorUtils.interpolateColor(accent, 0xFFFFFFFF, crHov ? 0.2f : 0.0f);
        Render2DHelper.drawRoundedRectFloat(context, createX, barY, createW, barH, 5.0f,
                ColorUtils.withAlphaFactor(createFill, alpha));
        Render2DHelper.drawCenteredText(context, "Create", createX + createW * 0.5f, barY + 6.0f,
                ColorUtils.withAlphaFactor(SystemTheme.contrastOn(createFill), alpha), false);

        // Bulk actions bar at bottom
        float bulkH = 20.0f;
        float bulkY = y + h - pad - bulkH;
        float bulkGap = 5.0f;
        float mergeW = Math.round((iw - bulkGap) * 0.56f);
        float delBulkW = iw - mergeW - bulkGap;
        int selCount = selectedDatasets.size();
        boolean canMerge = selCount >= 2;
        boolean canDelBulk = selCount >= 1;

        boolean mHov = canMerge && isInside(mouseX, mouseY, ix, bulkY, mergeW, bulkH);
        int mergeBg = canMerge
                ? ColorUtils.interpolateColor(accent, 0xFFFFFFFF, mHov ? 0.16f : 0.0f)
                : SystemTheme.surface();
        Render2DHelper.drawRoundedRectFloat(context, ix, bulkY, mergeW, bulkH, 5.0f, SystemTheme.fade(mergeBg, alpha));
        if (!canMerge) {
            Render2DHelper.drawRoundedOutlineFloat(context, ix, bulkY, mergeW, bulkH, 5.0f, 0.85f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
        String mergeLabel = "Merge (" + selCount + ")";
        Render2DHelper.drawCenteredText(context, mergeLabel, ix + mergeW * 0.5f, bulkY + 6.5f,
                ColorUtils.withAlphaFactor(canMerge ? SystemTheme.contrastOn(mergeBg) : SystemTheme.mutedFg(), alpha), false);

        float delBulkX = ix + mergeW + bulkGap;
        boolean bulkConfirming = confirmBulkDeleteExpireMs > now;
        boolean dbHov = canDelBulk && isInside(mouseX, mouseY, delBulkX, bulkY, delBulkW, bulkH);
        int dbBg = bulkConfirming
                ? SystemTheme.DANGER
                : (dbHov ? SystemTheme.elevated() : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, delBulkX, bulkY, delBulkW, bulkH, 5.0f, SystemTheme.fade(dbBg, alpha));
        if (!bulkConfirming) {
            Render2DHelper.drawRoundedOutlineFloat(context, delBulkX, bulkY, delBulkW, bulkH, 5.0f, 0.85f,
                    SystemTheme.fade(dbHov ? SystemTheme.DANGER : SystemTheme.border(), alpha));
        }
        String dbLabel = bulkConfirming ? "Sure?" : ("Del (" + selCount + ")");
        int dbCol = bulkConfirming ? SystemTheme.contrastOn(dbBg)
                : (canDelBulk ? (dbHov ? SystemTheme.DANGER : SystemTheme.foreground()) : SystemTheme.mutedFg());
        Render2DHelper.drawCenteredText(context, dbLabel, delBulkX + delBulkW * 0.5f, bulkY + 6.5f,
                ColorUtils.withAlphaFactor(dbCol, alpha), false);

        // Dataset list
        float listY = barY + barH + 6.0f;
        float listH = Math.max(24.0f, bulkY - 5.0f - listY);
        List<NeuroDatasetRecorder.DatasetInfo> infos = recorder.listDatasetInfos();
        String activeName = recorder.getActiveDatasetName();

        // Keep selectedDatasets pruned to existing files
        selectedDatasets.removeIf(sel -> infos.stream().noneMatch(info -> info.name().equalsIgnoreCase(sel)));

        float rowH = 26.0f;
        float rowGap = 4.0f;
        float totalH = infos.isEmpty() ? 0.0f : (infos.size() * (rowH + rowGap) - rowGap);
        listMaxScroll = Math.max(0.0f, totalH - listH);
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, listMaxScroll);
        listScroll += (listTargetScroll - listScroll) * (1.0f - (float) Math.exp(-16.0f * dt));

        context.enableScissor(Math.round(ix - 1), Math.round(listY - 1), Math.round(ix + iw + 1), Math.round(listY + listH + 1));
        try {
            if (infos.isEmpty()) {
                Render2DHelper.drawCenteredText(context, "No saved .csv datasets", ix + iw * 0.5f, listY + listH * 0.44f,
                        SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);
            } else {
                boolean allowHover = isInside(mouseX, mouseY, ix, listY, iw, listH);
                for (int i = 0; i < infos.size(); i++) {
                    NeuroDatasetRecorder.DatasetInfo info = infos.get(i);
                    String name = info.name();
                    float ry = listY + i * (rowH + rowGap) - listScroll;
                    if (ry + rowH < listY || ry > listY + listH) continue;

                    boolean active = name.equalsIgnoreCase(activeName);
                    boolean checked = selectedDatasets.contains(name);
                    boolean hov = allowHover && isInside(mouseX, mouseY, ix, ry, iw, rowH);
                    int rowBg = active ? ColorUtils.withAlpha(accent, 28) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
                    Render2DHelper.drawRoundedRectFloat(context, ix, ry, iw, rowH, 5.0f, ColorUtils.withAlphaFactor(rowBg, alpha));
                    if (active) {
                        Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, iw, rowH, 5.0f, 0.9f,
                                ColorUtils.withAlphaFactor(accent, alpha * 0.85f));
                    }

                    // Multi-select checkbox
                    float cbSize = 11.0f;
                    float cbX = ix + 5.0f;
                    float cbY = ry + (rowH - cbSize) * 0.5f;
                    Render2DHelper.drawRoundedRectFloat(context, cbX, cbY, cbSize, cbSize, 3.0f,
                            SystemTheme.fade(checked ? accent : SystemTheme.bg(), alpha));
                    Render2DHelper.drawRoundedOutlineFloat(context, cbX, cbY, cbSize, cbSize, 3.0f, 0.9f,
                            SystemTheme.fade(checked ? accent : SystemTheme.border(), alpha));
                    if (checked) {
                        Render2DHelper.drawCenteredText(context, "✓", cbX + cbSize * 0.5f, cbY + 2.0f,
                                ColorUtils.withAlphaFactor(SystemTheme.contrastOn(accent), alpha), false);
                    }

                    // 2-step delete button on right
                    boolean confirming = name.equalsIgnoreCase(confirmDeleteName) && now <= confirmDeleteExpireMs;
                    float delW = confirming ? 24.0f : 16.0f;
                    float delH = 14.0f;
                    float delX = ix + iw - delW - 4.0f;
                    float delY = ry + (rowH - delH) * 0.5f;
                    boolean delHov = allowHover && isInside(mouseX, mouseY, delX, delY, delW, delH);
                    if (confirming) {
                        Render2DHelper.drawRoundedRectFloat(context, delX, delY, delW, delH, 3.5f,
                                ColorUtils.withAlphaFactor(SystemTheme.DANGER, alpha));
                        Render2DHelper.drawCenteredText(context, "Del?", delX + delW * 0.5f, delY + 3.5f,
                                ColorUtils.withAlphaFactor(SystemTheme.contrastOn(SystemTheme.DANGER), alpha), false);
                    } else {
                        Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_TRASH, delX + 3.0f, delY + 2.0f, 10.0f, 10.0f,
                                SystemTheme.fade(delHov ? SystemTheme.DANGER : SystemTheme.mutedFg(), alpha));
                    }

                    float textX = cbX + cbSize + 5.0f;
                    float textMaxW = Math.max(30.0f, delX - textX - 4.0f);
                    String label = Render2DHelper.trimToWidth(name, 0.69f, textMaxW);
                    int dsTextCol = active
                            ? (SystemTheme.isDark() ? accent : SystemTheme.ensureContrastOn(accent, SystemTheme.surface()))
                            : SystemTheme.foreground();
                    Render2DHelper.drawScaledText(context, label, textX, ry + 4.5f,
                            ColorUtils.withAlphaFactor(dsTextCol, alpha), 0.69f, false);

                    long kb = Math.max(1L, (info.fileSizeBytes() + 1023L) / 1024L);
                    String meta = info.sampleCount() + " samp · " + info.sessionCount() + "s · " + kb + "KB";
                    Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(meta, 0.56f, textMaxW),
                            textX, ry + 15.0f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.56f, false);
                }
            }
        } finally {
            context.disableScissor();
        }

        if (listMaxScroll > 1.0f) {
            float thumbH = Math.max(16.0f, listH * (listH / totalH));
            float thumbY = listY + (listH - thumbH) * (listScroll / listMaxScroll);
            Render2DHelper.drawRoundedRectFloat(context, x + w - 4.0f, thumbY, 2.0f, thumbH, 1.0f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
    }

    private static void drawSlider(GuiGraphicsExtractor context, float x, float y, float w,
                                   String label, String value, float frac, boolean highlight, int accent, float alpha) {
        Render2DHelper.drawScaledText(context, label, x, y, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);
        float vw = Render2DHelper.getTextWidth(value, 0.68f);
        Render2DHelper.drawScaledText(context, value, x + w - vw, y,
                ColorUtils.withAlphaFactor(highlight ? accent : SystemTheme.mutedFg(), alpha), 0.68f, false);

        float trackY = y + 12.0f;
        float trackH = 4.0f;
        Render2DHelper.drawRoundedRectFloat(context, x, trackY, w, trackH, 2.0f,
                SystemTheme.fade(SystemTheme.elevated(), alpha));
        float fillW = Math.max(4.0f, w * Mth.clamp(frac, 0.0f, 1.0f));
        Render2DHelper.drawRoundedRectFloat(context, x, trackY, fillW, trackH, 2.0f,
                ColorUtils.withAlphaFactor(accent, alpha));
        float knobX = Mth.clamp(x + w * frac, x + 3.5f, x + w - 3.5f);
        float knobR = highlight ? 4.2f : 3.5f;
        float knobCy = trackY + trackH * 0.5f;
        Render2DHelper.drawCircle(context, knobX, knobCy, knobR + 0.8f,
                SystemTheme.fade(SystemTheme.sliderKnobBorder(), alpha));
        Render2DHelper.drawCircle(context, knobX, knobCy, knobR,
                ColorUtils.rgba(248, 250, 252, Math.round(255 * alpha)));
    }

    public boolean mouseClicked(double mx, double my, int button, float x, float y, float w, float h, ClickGuiScreen host) {
        if (button != 0) return false;
        NeuroDatasetRecorder recorder = NeuroDatasetRecorder.getInstance();
        GruRotationModel model = GruRotationModel.getInstance();

        float pad = 10.0f;
        float ix = x + pad;
        float iy = y + pad;
        float iw = Math.max(120.0f, w - pad * 2.0f);
        float ih = Math.max(120.0f, h - pad * 2.0f);
        float gap = 10.0f;
        float leftW = Math.round(iw * 0.56f);
        float rightW = Math.max(100.0f, iw - leftW - gap);
        float rightX = ix + leftW + gap;

        // Sub-tabs
        float tabH = 18.0f;
        float tabGap = 5.0f;
        float tabW = (leftW - tabGap) * 0.5f;
        if (isInside(mx, my, ix, iy, tabW, tabH)) {
            typingDataset = false;
            subTab = 0;
            return true;
        }
        if (isInside(mx, my, ix + tabW + tabGap, iy, tabW, tabH)) {
            typingDataset = false;
            subTab = 1;
            return true;
        }

        float bodyY = iy + tabH + 5.0f;
        float bodyH = Math.max(80.0f, ih - tabH - 5.0f);

        if (subTab == 1) {
            if (handleArenaClick(mx, my, ix, bodyY, leftW, bodyH, host)) {
                typingDataset = false;
                return true;
            }
        } else {
            if (handleTrainAndCheckClick(mx, my, ix, bodyY, leftW, bodyH, recorder, model, host)) {
                return true;
            }
        }

        // Datasets column
        float dPad = 9.0f;
        float dix = rightX + dPad;
        float diw = rightW - dPad * 2.0f;
        float barY = iy + 21.0f;
        float barH = 19.0f;
        float createW = 44.0f;
        float fieldW = Math.max(40.0f, diw - createW - 5.0f);

        if (isInside(mx, my, dix, barY, fieldW, barH)) {
            typingDataset = true;
            return true;
        }
        typingDataset = false;

        float createX = dix + diw - createW;
        if (isInside(mx, my, createX, barY, createW, barH)) {
            createDataset(host);
            return true;
        }

        // Bulk actions bar
        float bulkH = 20.0f;
        float bulkY = iy + ih - dPad - bulkH;
        float bulkGap = 5.0f;
        float mergeW = Math.round((diw - bulkGap) * 0.56f);
        float delBulkX = dix + mergeW + bulkGap;
        float delBulkW = diw - mergeW - bulkGap;
        long now = System.currentTimeMillis();

        if (isInside(mx, my, dix, bulkY, mergeW, bulkH)) {
            if (selectedDatasets.size() < 2) {
                host.showToast("Select 2+ datasets to merge");
                return true;
            }
            NeuroDatasetRecorder.MergeResult res = recorder.mergeDatasets(new ArrayList<>(selectedDatasets), null, false);
            if (res.success()) {
                selectedDatasets.clear();
                host.showToast("Merged -> " + res.targetName() + " (" + res.totalSamples() + ")");
            } else {
                host.showToast(res.message());
            }
            return true;
        }

        if (isInside(mx, my, delBulkX, bulkY, delBulkW, bulkH)) {
            if (selectedDatasets.isEmpty()) {
                host.showToast("Select datasets via checkboxes first");
                return true;
            }
            if (confirmBulkDeleteExpireMs > now) {
                int removed = recorder.deleteDatasets(new ArrayList<>(selectedDatasets));
                selectedDatasets.clear();
                confirmBulkDeleteExpireMs = 0L;
                confirmDeleteName = null;
                host.showToast("Deleted " + removed + " dataset(s)");
            } else {
                confirmBulkDeleteExpireMs = now + CONFIRM_WINDOW_MS;
                confirmDeleteName = null;
                host.showToast("Click Sure? again to delete " + selectedDatasets.size() + " files");
            }
            return true;
        }

        // Dataset list clicks
        float listY = barY + barH + 6.0f;
        float listH = Math.max(24.0f, bulkY - 5.0f - listY);
        if (isInside(mx, my, dix, listY, diw, listH)) {
            List<NeuroDatasetRecorder.DatasetInfo> infos = recorder.listDatasetInfos();
            float rowH = 26.0f;
            float rowGap = 4.0f;
            for (int i = 0; i < infos.size(); i++) {
                float ry = listY + i * (rowH + rowGap) - listScroll;
                if (isInside(mx, my, dix, ry, diw, rowH)) {
                    String name = infos.get(i).name();
                    float cbSize = 11.0f;
                    float cbX = dix + 5.0f;
                    float cbY = ry + (rowH - cbSize) * 0.5f;
                    if (isInside(mx, my, cbX - 3.0f, cbY - 3.0f, cbSize + 6.0f, cbSize + 6.0f)) {
                        if (!selectedDatasets.remove(name)) {
                            selectedDatasets.add(name);
                        }
                        confirmBulkDeleteExpireMs = 0L;
                        return true;
                    }

                    boolean confirming = name.equalsIgnoreCase(confirmDeleteName) && now <= confirmDeleteExpireMs;
                    float delW = confirming ? 24.0f : 16.0f;
                    float delH = 14.0f;
                    float delX = dix + diw - delW - 4.0f;
                    float delY = ry + (rowH - delH) * 0.5f;
                    if (isInside(mx, my, delX, delY, delW, delH)) {
                        if (confirming) {
                            boolean stoppedRec = recorder.isRecording()
                                    && name.equalsIgnoreCase(recorder.getActiveDatasetName());
                            if (recorder.deleteDataset(name)) {
                                selectedDatasets.remove(name);
                                confirmDeleteName = null;
                                host.showToast(stoppedRec ? ("Stopped REC & deleted " + name) : ("Deleted: " + name));
                            } else {
                                host.showToast("Failed to delete " + name);
                            }
                        } else {
                            confirmDeleteName = name;
                            confirmDeleteExpireMs = now + CONFIRM_WINDOW_MS;
                            confirmBulkDeleteExpireMs = 0L;
                        }
                        return true;
                    }

                    confirmDeleteName = null;
                    if (recorder.selectDataset(name)) {
                        host.showToast("Selected: " + name + " (" + recorder.getSampleCount() + ")");
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private boolean handleTrainAndCheckClick(double mx, double my, float x, float y, float w, float h,
                                             NeuroDatasetRecorder recorder, GruRotationModel model, ClickGuiScreen host) {
        float recH = 60.0f;
        float btnY = y + 34.0f;
        float btnH = 19.0f;
        float clearW = 54.0f;
        float toggleW = Math.max(60.0f, w - 18.0f - clearW - 6.0f);

        if (isInside(mx, my, x + 9.0f, btnY, toggleW, btnH)) {
            typingDataset = false;
            if (recorder.isRecording()) {
                recorder.stopRecording();
                host.showToast("Recording stopped (" + recorder.getSampleCount() + " samples)");
            } else {
                recorder.startRecording();
                host.showToast("Recording aim trajectories...");
            }
            return true;
        }
        float clearX = x + 9.0f + toggleW + 6.0f;
        if (isInside(mx, my, clearX, btnY, clearW, btnH)) {
            typingDataset = false;
            recorder.clear();
            host.showToast("Cleared active dataset");
            return true;
        }

        float trainY = y + recH + 6.0f;
        String modePill = evalHoldoutOnly ? "Eval: 20%" : "Eval: All";
        float modePillW = Render2DHelper.getTextWidth(modePill, 0.62f) + 10.0f;
        float modePillX = x + w - 9.0f - modePillW;
        if (isInside(mx, my, modePillX, trainY + 5.5f, modePillW, 13.0f)) {
            typingDataset = false;
            evalHoldoutOnly = !evalHoldoutOnly;
            host.showToast(evalHoldoutOnly ? "Eval mode: Holdout 20%" : "Eval mode: All samples");
            return true;
        }

        float sx = x + 9.0f;
        float sw = w - 18.0f;
        float epY = trainY + 22.0f;
        float lrY = epY + 25.0f;

        if (isInside(mx, my, sx, epY, sw, 20.0f)) {
            typingDataset = false;
            draggingSlider = 1;
            sliderX = sx;
            sliderW = sw;
            updateSliderValue(mx);
            return true;
        }
        if (isInside(mx, my, sx, lrY, sw, 20.0f)) {
            typingDataset = false;
            draggingSlider = 2;
            sliderX = sx;
            sliderW = sw;
            updateSliderValue(mx);
            return true;
        }

        float actY = lrY + 26.0f;
        float actH = 19.0f;
        float btnGap = 5.0f;
        float checkW = Math.round(sw * 0.27f);
        float resetW = Math.round(sw * 0.25f);
        float trainW = Math.max(54.0f, sw - checkW - resetW - btnGap * 2.0f);

        if (isInside(mx, my, sx, actY, trainW, actH)) {
            typingDataset = false;
            if (model.isTraining()) {
                host.showToast("Training already in progress");
                return true;
            }
            List<NeuroDatasetRecorder.Sample> samples = recorder.getSamples();
            if (samples.size() < 8) {
                host.showToast("Need at least 8 recorded samples");
                return true;
            }
            if (model.trainAsync(samples, epochs, learningRate)) {
                host.showToast("Started GRU training (" + epochs + " epochs)");
            }
            return true;
        }

        float checkX = sx + trainW + btnGap;
        if (isInside(mx, my, checkX, actY, checkW, actH)) {
            typingDataset = false;
            if (model.isTraining()) {
                host.showToast("Wait for training to finish");
                return true;
            }
            if (!model.isEvaluating()) {
                String active = recorder.getActiveDatasetName();
                model.evaluateAsync(active, evalHoldoutOnly).thenAccept(report -> {
                    if (report != null) {
                        String msg = "Check: " + report.verdict().name() + " (" + report.evaluatedSamples() + " samp)";
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null) {
                            mc.execute(() -> host.showToast(msg));
                        } else {
                            host.showToast(msg);
                        }
                    }
                });
            }
            return true;
        }

        float resetX = checkX + checkW + btnGap;
        if (isInside(mx, my, resetX, actY, resetW, actH)) {
            typingDataset = false;
            if (model.isTraining()) {
                host.showToast("Wait for training to finish");
                return true;
            }
            model.resetToDefaultWeights();
            NeuroQuickEvaluator.resetForTests();
            host.showToast("GRU weights reset to defaults");
            return true;
        }
        return false;
    }

    private boolean handleArenaClick(double mx, double my, float x, float y, float w, float h, ClickGuiScreen host) {
        Minecraft mc = Minecraft.getInstance();
        if (!NeuroArenaGuard.canLaunchFromClient(mc)) {
            return isInside(mx, my, x, y, w, h);
        }
        boolean inArena = NeuroArenaGuard.isInDedicatedArena(mc);
        float ix = x + 9.0f;
        float iw = w - 18.0f;

        NeuroArenaConfig.BotMode[] modes = NeuroArenaConfig.BotMode.values();
        float mGap = 5.0f;
        float mW = (iw - mGap) * 0.5f;
        float mH = 19.0f;
        float mY0 = y + 36.0f;
        for (int i = 0; i < modes.length; i++) {
            int col = i % 2;
            int row = i / 2;
            float bx = ix + col * (mW + mGap);
            float by = mY0 + row * (mH + 4.0f);
            if (isInside(mx, my, bx, by, mW, mH)) {
                NeuroArenaConfig.setBotMode(modes[i]);
                host.showToast("Arena Bot: " + modes[i].label());
                return true;
            }
        }

        float togY = mY0 + 2 * (mH + 4.0f) + 6.0f;
        float togW = (iw - mGap) * 0.5f;
        float togH = 20.0f;
        if (isInside(mx, my, ix, togY, togW, togH)) {
            boolean next = !NeuroArenaConfig.isPracticeNoDeath();
            NeuroArenaConfig.setPracticeNoDeath(next);
            host.showToast("Practice No-Death: " + (next ? "ON" : "OFF"));
            return true;
        }
        if (isInside(mx, my, ix + togW + mGap, togY, togW, togH)) {
            boolean next = !NeuroArenaConfig.isAutoRecord();
            NeuroArenaConfig.setAutoRecord(next);
            host.showToast("Arena Auto-Record: " + (next ? "ON" : "OFF"));
            return true;
        }

        float actY = togY + togH + 8.0f;
        float actH = 22.0f;
        if (!inArena) {
            if (isInside(mx, my, ix, actY, iw, actH)) {
                NeuroArenaLauncher.launchArena(mc, host);
                return true;
            }
        } else {
            float resetW = 64.0f;
            float botW = iw - resetW - 6.0f;
            if (isInside(mx, my, ix, actY, botW, actH)) {
                if (NeuroArenaConfig.isBotEnabled()) {
                    NeuroArenaConfig.requestStopBot();
                    host.showToast("Arena Bot stopped");
                } else {
                    NeuroArenaConfig.requestStartBot();
                    host.showToast("Spawning Mannequin Bot...");
                }
                return true;
            }
            float rx = ix + botW + 6.0f;
            if (isInside(mx, my, rx, actY, resetW, actH)) {
                NeuroArenaConfig.requestResetArena();
                host.showToast("Resetting Neuro Arena...");
                return true;
            }
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my) {
        if (draggingSlider == 0) return false;
        updateSliderValue(mx);
        return true;
    }

    public void mouseReleased() {
        draggingSlider = 0;
    }

    private void updateSliderValue(double mx) {
        float frac = Mth.clamp((float) ((mx - sliderX) / Math.max(1.0f, sliderW)), 0.0f, 1.0f);
        if (draggingSlider == 1) {
            epochs = Math.round(MIN_EPOCHS + frac * (MAX_EPOCHS - MIN_EPOCHS));
        } else if (draggingSlider == 2) {
            float raw = MIN_LR + frac * (MAX_LR - MIN_LR);
            learningRate = Mth.clamp(Math.round(raw * 1000.0f) / 1000.0f, MIN_LR, MAX_LR);
        }
    }

    public boolean mouseScrolled(double verticalAmount) {
        listTargetScroll = Mth.clamp(listTargetScroll - (float) (verticalAmount * 22.0f), 0.0f, listMaxScroll);
        return true;
    }

    public boolean keyPressed(int key, ClickGuiScreen host) {
        if (!typingDataset) return false;
        if (key == InputConstants.KEY_BACKSPACE && !newDatasetName.isEmpty()) {
            newDatasetName.deleteCharAt(newDatasetName.length() - 1);
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            createDataset(host);
        } else if (key == InputConstants.KEY_ESCAPE) {
            typingDataset = false;
        }
        return true;
    }

    public boolean charTyped(String ch) {
        if (!typingDataset || ch == null || ch.isEmpty()) return false;
        char chr = ch.charAt(0);
        if (newDatasetName.length() < 32 && (Character.isLetterOrDigit(chr) || chr == '_' || chr == '-' || chr == '.')) {
            newDatasetName.append(chr);
        }
        return true;
    }

    private void createDataset(ClickGuiScreen host) {
        String raw = newDatasetName.toString().trim();
        if (raw.isEmpty()) {
            raw = "session_" + (NeuroDatasetRecorder.getInstance().listDatasets().size() + 1);
        }
        String sanitized = NeuroDatasetRecorder.sanitizeDatasetName(raw);
        if (sanitized == null) {
            host.showToast("Invalid dataset name");
            return;
        }
        if (NeuroDatasetRecorder.getInstance().createDataset(sanitized)) {
            newDatasetName.setLength(0);
            typingDataset = false;
            host.showToast("Created: " + sanitized);
        } else {
            host.showToast("Dataset already exists or invalid");
        }
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
