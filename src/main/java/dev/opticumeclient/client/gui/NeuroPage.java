package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.render.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Locale;

/**
 * ClickGUI page for managing Neuro GRU combat rotation datasets and non-blocking async training.
 */
public final class NeuroPage {
    private static final int MIN_EPOCHS = 1;
    private static final int MAX_EPOCHS = 30;
    private static final float MIN_LR = 0.002f;
    private static final float MAX_LR = 0.050f;

    private int epochs = 8;
    private float learningRate = 0.015f;

    private final StringBuilder newDatasetName = new StringBuilder();
    private boolean typingDataset = false;

    private int draggingSlider = 0; // 1 = epochs, 2 = lr
    private float sliderX, sliderW;

    private float listScroll = 0.0f;
    private float listTargetScroll = 0.0f;
    private float listMaxScroll = 0.0f;

    private float lastX, lastY, lastW, lastH;
    private float lastLrValue = Float.NaN;
    private String lastFormattedLr = "0.015";
    private float lastLossVal = Float.NaN;
    private int lastTrainedSamples = -1;
    private String lastFormattedLoss = "Loss: 0.00000  ·  Trained: 0";

    public void unfocus() {
        typingDataset = false;
        draggingSlider = 0;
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
        this.lastX = x;
        this.lastY = y;
        this.lastW = w;
        this.lastH = h;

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

        renderControlsColumn(context, recorder, model, ix, iy, leftW, ih, mouseX, mouseY, alpha);
        renderDatasetsColumn(context, dt, recorder, rightX, iy, rightW, ih, mouseX, mouseY, alpha);
    }

    private void renderControlsColumn(GuiGraphicsExtractor context, NeuroDatasetRecorder recorder, GruRotationModel model,
                                      float x, float y, float w, float h, int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(0);
        boolean rec = recorder.isRecording();
        int samples = recorder.getSampleCount();
        String activeName = recorder.getActiveDatasetName();

        // 1. Recorder Card
        float recH = 66.0f;
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, recH, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, recH, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        Render2DHelper.drawScaledText(context, "Trajectory Recorder", x + 9.0f, y + 8.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.86f, false);

        String statusTag = rec ? "REC" : "IDLE";
        int statusCol = rec ? 0xFFEF4444 : SystemTheme.mutedFg();
        float tagW = Render2DHelper.getTextWidth(statusTag, 0.65f) + 12.0f;
        float tagX = x + w - 9.0f - tagW;
        Render2DHelper.drawRoundedRectFloat(context, tagX, y + 6.5f, tagW, 13.0f, 4.0f,
                ColorUtils.withAlpha(statusCol, Math.round((rec ? 42 : 24) * alpha)));
        Render2DHelper.drawCircle(context, tagX + 5.5f, y + 13.0f, 2.0f, ColorUtils.withAlphaFactor(statusCol, alpha));
        Render2DHelper.drawScaledText(context, statusTag, tagX + 10.0f, y + 9.5f,
                ColorUtils.withAlphaFactor(statusCol, alpha), 0.65f, false);

        String dsInfo = Render2DHelper.trimToWidth("Dataset: " + activeName + " (" + samples + " samples)", 0.70f, w - 18.0f);
        Render2DHelper.drawScaledText(context, dsInfo, x + 9.0f, y + 23.0f,
                SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.70f, false);

        float btnY = y + 38.0f;
        float btnH = 20.0f;
        float clearW = 58.0f;
        float toggleW = Math.max(60.0f, w - 18.0f - clearW - 6.0f);

        boolean tHov = isInside(mouseX, myOrNeg(mouseY), x + 9.0f, btnY, toggleW, btnH);
        int toggleBg = rec
                ? ColorUtils.interpolateColor(0xFFDC2626, 0xFFFFFFFF, tHov ? 0.16f : 0.0f)
                : ColorUtils.interpolateColor(accent, 0xFFFFFFFF, tHov ? 0.18f : 0.0f);
        Render2DHelper.drawRoundedRectFloat(context, x + 9.0f, btnY, toggleW, btnH, 5.5f,
                ColorUtils.withAlphaFactor(toggleBg, alpha));
        int recTextCol = rec ? 0xFFFFFFFF : SystemTheme.contrastOn(toggleBg);
        Render2DHelper.drawCenteredText(context, rec ? "Stop Recording" : "Start Recording",
                x + 9.0f + toggleW * 0.5f, btnY + 6.5f,
                SystemTheme.fade(recTextCol, alpha), false);

        float clearX = x + 9.0f + toggleW + 6.0f;
        boolean cHov = isInside(mouseX, mouseY, clearX, btnY, clearW, btnH);
        Render2DHelper.drawRoundedRectFloat(context, clearX, btnY, clearW, btnH, 5.5f,
                SystemTheme.fade(cHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, clearX, btnY, clearW, btnH, 5.5f, 0.9f,
                SystemTheme.fade(cHov ? SystemTheme.DANGER : SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, "Clear", clearX + clearW * 0.5f, btnY + 6.5f,
                SystemTheme.fade(cHov ? SystemTheme.DANGER : SystemTheme.foreground(), alpha), false);

        // 2. Training Card
        float trainY = y + recH + 8.0f;
        float trainH = Math.max(100.0f, h - recH - 8.0f);
        Render2DHelper.drawRoundedRectFloat(context, x, trainY, w, trainH, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, trainY, w, trainH, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        Render2DHelper.drawScaledText(context, "GRU Model Training", x + 9.0f, trainY + 8.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.86f, false);
        Render2DHelper.drawScaledText(context, "8 -> 16 -> 2", x + w - 9.0f - Render2DHelper.getTextWidth("8 -> 16 -> 2", 0.66f),
                trainY + 9.5f, SystemTheme.fade(SystemTheme.mutedFg(), alpha), 0.66f, false);

        float sx = x + 9.0f;
        float sw = w - 18.0f;

        // Epochs slider
        float epY = trainY + 25.0f;
        float epFrac = (epochs - MIN_EPOCHS) / (float) (MAX_EPOCHS - MIN_EPOCHS);
        drawSlider(context, sx, epY, sw, "Epochs", String.valueOf(epochs), epFrac,
                draggingSlider == 1 || isInside(mouseX, mouseY, sx, epY, sw, 22.0f), accent, alpha);

        // LR slider
        float lrY = epY + 28.0f;
        float lrFrac = (learningRate - MIN_LR) / (MAX_LR - MIN_LR);
        if (learningRate != lastLrValue) {
            lastLrValue = learningRate;
            lastFormattedLr = String.format(Locale.US, "%.3f", learningRate);
        }
        drawSlider(context, sx, lrY, sw, "Learning Rate", lastFormattedLr, lrFrac,
                draggingSlider == 2 || isInside(mouseX, mouseY, sx, lrY, sw, 22.0f), accent, alpha);

        // Train & Reset buttons
        float actY = lrY + 30.0f;
        float actH = 20.0f;
        float resetW = 70.0f;
        float trainW = Math.max(60.0f, sw - resetW - 6.0f);
        boolean isTraining = model.isTraining();
        boolean canTrain = !isTraining && samples >= 8;
        boolean trHov = canTrain && isInside(mouseX, mouseY, sx, actY, trainW, actH);

        int trainBg = isTraining
                ? SystemTheme.elevated()
                : (canTrain ? ColorUtils.interpolateColor(accent, 0xFFFFFFFF, trHov ? 0.18f : 0.0f) : SystemTheme.surface());
        Render2DHelper.drawRoundedRectFloat(context, sx, actY, trainW, actH, 5.5f,
                SystemTheme.fade(trainBg, alpha));
        if (!canTrain && !isTraining) {
            Render2DHelper.drawRoundedOutlineFloat(context, sx, actY, trainW, actH, 5.5f, 0.9f,
                    SystemTheme.fade(SystemTheme.border(), alpha));
        }
        String trainLabel = isTraining
                ? ("Training " + model.getCurrentEpoch() + "/" + model.getTotalEpochs())
                : (samples < 8 ? "Need 8+ samples" : "Train Async");
        int trainTextCol = isTraining
                ? SystemTheme.foreground()
                : (canTrain ? SystemTheme.contrastOn(trainBg) : SystemTheme.mutedFg());
        Render2DHelper.drawCenteredText(context, trainLabel, sx + trainW * 0.5f, actY + 6.5f,
                ColorUtils.withAlphaFactor(trainTextCol, alpha), false);

        float resetX = sx + trainW + 6.0f;
        boolean rHov = !isTraining && isInside(mouseX, mouseY, resetX, actY, resetW, actH);
        Render2DHelper.drawRoundedRectFloat(context, resetX, actY, resetW, actH, 5.5f,
                SystemTheme.fade(rHov ? SystemTheme.elevated() : SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, resetX, actY, resetW, actH, 5.5f, 0.9f,
                SystemTheme.fade(rHov ? accent : SystemTheme.border(), alpha));
        Render2DHelper.drawCenteredText(context, "Reset", resetX + resetW * 0.5f, actY + 6.5f,
                SystemTheme.fade(isTraining ? SystemTheme.mutedFg() : SystemTheme.foreground(), alpha), false);

        // Progress & metrics box
        float statY = actY + actH + 8.0f;
        float statH = Math.max(30.0f, trainY + trainH - statY - 8.0f);
        Render2DHelper.drawRoundedRectFloat(context, sx, statY, sw, statH, 5.5f, SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, sx, statY, sw, statH, 5.5f, 0.8f, SystemTheme.fade(SystemTheme.border(), alpha * 0.8f));

        float prog = model.getTrainProgress();
        float barX = sx + 7.0f;
        float barW = sw - 14.0f;
        float barY = statY + 7.0f;
        Render2DHelper.drawRoundedRectFloat(context, barX, barY, barW, 4.0f, 2.0f,
                SystemTheme.fade(SystemTheme.subtleTrack(0.11f), alpha));
        if (prog > 0.005f) {
            int c2 = ThemeManager.getInstance().getCurrentTheme().getSecondaryColor();
            Render2DHelper.drawGradientRoundedRectFloat(context, barX, barY, Math.max(4.0f, barW * prog), 4.0f, 2.0f,
                    ColorUtils.withAlphaFactor(accent, alpha), ColorUtils.withAlphaFactor(accent, alpha),
                    ColorUtils.withAlphaFactor(c2, alpha), ColorUtils.withAlphaFactor(c2, alpha));
        }

        float curLoss = model.getLastLoss();
        int curTrained = model.getLastTrainedSamples();
        if (curLoss != lastLossVal || curTrained != lastTrainedSamples) {
            lastLossVal = curLoss;
            lastTrainedSamples = curTrained;
            lastFormattedLoss = String.format(Locale.US, "Loss: %.5f  ·  Trained: %d", curLoss, curTrained);
        }
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(lastFormattedLoss, 0.68f, barW),
                barX, statY + 15.0f, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.68f, false);

        String subLine;
        int subCol = SystemTheme.mutedFg();
        if (!model.getLastTrainError().isEmpty()) {
            subLine = model.getLastTrainError();
            subCol = SystemTheme.DANGER;
        } else if (model.hasSaveFailed()) {
            subLine = "Warning: failed to save gru_weights.json";
            subCol = SystemTheme.DANGER;
        } else if (isTraining) {
            subLine = "Running non-blocking epoch " + model.getCurrentEpoch() + " / " + model.getTotalEpochs() + "...";
            subCol = accent;
        } else if (model.getLastTrainDurationMs() > 0L) {
            subLine = "Last run: " + model.getLastTrainDurationMs() + " ms · Weights ready";
            subCol = SystemTheme.SUCCESS;
        } else {
            subLine = "Ready · Select Neuro (GRU) in Aura";
        }
        Render2DHelper.drawScaledText(context, Render2DHelper.trimToWidth(subLine, 0.64f, barW),
                barX, statY + 25.0f, ColorUtils.withAlphaFactor(subCol, alpha), 0.64f, false);
    }

    private void renderDatasetsColumn(GuiGraphicsExtractor context, float dt, NeuroDatasetRecorder recorder,
                                      float x, float y, float w, float h, int mouseX, int mouseY, float alpha) {
        int accent = ThemeManager.getInstance().getAccentColor(0);
        Render2DHelper.drawRoundedRectFloat(context, x, y, w, h, 7.5f, SystemTheme.fade(SystemTheme.bg(), alpha * 0.92f));
        Render2DHelper.drawRoundedOutlineFloat(context, x, y, w, h, 7.5f, 1.0f, SystemTheme.fade(SystemTheme.border(), alpha));

        float pad = 9.0f;
        float ix = x + pad;
        float iw = w - pad * 2.0f;

        Render2DHelper.drawScaledText(context, "Datasets (.csv)", ix, y + 8.0f,
                SystemTheme.fade(SystemTheme.foreground(), alpha), 0.86f, false);

        // Input + Create button
        float barY = y + 23.0f;
        float barH = 20.0f;
        float createW = 46.0f;
        float fieldW = Math.max(40.0f, iw - createW - 5.0f);

        Render2DHelper.drawRoundedRectFloat(context, ix, barY, fieldW, barH, 5.0f, SystemTheme.fade(SystemTheme.surface(), alpha));
        Render2DHelper.drawRoundedOutlineFloat(context, ix, barY, fieldW, barH, 5.0f, 1.0f,
                SystemTheme.fade(typingDataset ? accent : SystemTheme.border(), alpha));

        String shown = newDatasetName.toString();
        float tx = ix + 6.0f;
        float maxTxtW = fieldW - 12.0f;
        while (!shown.isEmpty() && Render2DHelper.getTextWidth(shown, 0.70f) > maxTxtW) {
            shown = shown.substring(1);
        }
        if (shown.isEmpty() && !typingDataset) {
            Render2DHelper.drawScaledText(context, "New dataset..", tx, barY + 6.5f,
                    SystemTheme.fade(SystemTheme.mutedFg(), alpha * 0.75f), 0.70f, false);
        } else {
            Render2DHelper.drawScaledText(context, shown, tx, barY + 6.5f,
                    SystemTheme.fade(SystemTheme.foreground(), alpha), 0.70f, false);
            if (typingDataset && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                float cx = tx + Render2DHelper.getTextWidth(shown, 0.70f) + 1.0f;
                Render2DHelper.drawRect(context, cx, barY + 5.0f, 1.0f, 10.0f, SystemTheme.fade(SystemTheme.foreground(), alpha));
            }
        }

        float createX = ix + iw - createW;
        boolean crHov = isInside(mouseX, mouseY, createX, barY, createW, barH);
        Render2DHelper.drawRoundedRectFloat(context, createX, barY, createW, barH, 5.0f,
                ColorUtils.withAlphaFactor(ColorUtils.interpolateColor(accent, 0xFFFFFFFF, crHov ? 0.2f : 0.0f), alpha));
        Render2DHelper.drawCenteredText(context, "Create", createX + createW * 0.5f, barY + 6.5f,
                ColorUtils.rgba(14, 16, 22, Math.round(255 * alpha)), false);

        // Dataset list
        float listY = barY + barH + 8.0f;
        float listH = Math.max(24.0f, y + h - pad - listY);
        List<String> datasets = recorder.listDatasets();
        String activeName = recorder.getActiveDatasetName();

        float rowH = 22.0f;
        float rowGap = 4.0f;
        float totalH = datasets.isEmpty() ? 0.0f : (datasets.size() * (rowH + rowGap) - rowGap);
        listMaxScroll = Math.max(0.0f, totalH - listH);
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, listMaxScroll);
        listScroll += (listTargetScroll - listScroll) * (1.0f - (float) Math.exp(-16.0f * dt));

        context.enableScissor(Math.round(ix - 1), Math.round(listY - 1), Math.round(ix + iw + 1), Math.round(listY + listH + 1));
        try {
            if (datasets.isEmpty()) {
                Render2DHelper.drawCenteredText(context, "No saved .csv datasets", ix + iw * 0.5f, listY + listH * 0.44f,
                        SystemTheme.fade(SystemTheme.mutedFg(), alpha), false);
            } else {
                boolean allowHover = isInside(mouseX, mouseY, ix, listY, iw, listH);
                for (int i = 0; i < datasets.size(); i++) {
                    String name = datasets.get(i);
                    float ry = listY + i * (rowH + rowGap) - listScroll;
                    if (ry + rowH < listY || ry > listY + listH) continue;

                    boolean active = name.equalsIgnoreCase(activeName);
                    boolean hov = allowHover && isInside(mouseX, mouseY, ix, ry, iw, rowH);
                    int rowBg = active ? ColorUtils.withAlpha(accent, 28) : (hov ? SystemTheme.elevated() : SystemTheme.surface());
                    Render2DHelper.drawRoundedRectFloat(context, ix, ry, iw, rowH, 5.0f, ColorUtils.withAlphaFactor(rowBg, alpha));
                    if (active) {
                        Render2DHelper.drawRoundedOutlineFloat(context, ix, ry, iw, rowH, 5.0f, 0.9f,
                                ColorUtils.withAlphaFactor(accent, alpha * 0.85f));
                    }

                    float delSize = 14.0f;
                    float delX = ix + iw - delSize - 4.0f;
                    float delY = ry + (rowH - delSize) * 0.5f;
                    boolean delHov = allowHover && isInside(mouseX, mouseY, delX, delY, delSize, delSize);
                    Render2DHelper.drawTextureFloat(context, TextureAssets.DESIRE_GUI_TRASH, delX + 2.0f, delY + 2.0f, 10.0f, 10.0f,
                            SystemTheme.fade(delHov ? SystemTheme.DANGER : SystemTheme.mutedFg(), alpha));

                    String label = Render2DHelper.trimToWidth(name, 0.72f, iw - delSize - 18.0f);
                    Render2DHelper.drawScaledText(context, label, ix + 7.0f, ry + 7.5f,
                            ColorUtils.withAlphaFactor(active ? accent : SystemTheme.foreground(), alpha), 0.72f, false);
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
        Render2DHelper.drawScaledText(context, label, x, y, SystemTheme.fade(SystemTheme.foreground(), alpha), 0.72f, false);
        float vw = Render2DHelper.getTextWidth(value, 0.70f);
        Render2DHelper.drawScaledText(context, value, x + w - vw, y,
                ColorUtils.withAlphaFactor(highlight ? accent : SystemTheme.mutedFg(), alpha), 0.70f, false);

        float trackY = y + 13.0f;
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

        // Recorder buttons
        float recH = 66.0f;
        float btnY = iy + 38.0f;
        float btnH = 20.0f;
        float clearW = 58.0f;
        float toggleW = Math.max(60.0f, leftW - 18.0f - clearW - 6.0f);

        if (isInside(mx, my, ix + 9.0f, btnY, toggleW, btnH)) {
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
        float clearX = ix + 9.0f + toggleW + 6.0f;
        if (isInside(mx, my, clearX, btnY, clearW, btnH)) {
            typingDataset = false;
            recorder.clear();
            host.showToast("Cleared active dataset");
            return true;
        }

        // Training sliders & buttons
        float trainY = iy + recH + 8.0f;
        float sx = ix + 9.0f;
        float sw = leftW - 18.0f;
        float epY = trainY + 25.0f;
        float lrY = epY + 28.0f;

        if (isInside(mx, my, sx, epY, sw, 22.0f)) {
            typingDataset = false;
            draggingSlider = 1;
            sliderX = sx;
            sliderW = sw;
            updateSliderValue(mx);
            return true;
        }
        if (isInside(mx, my, sx, lrY, sw, 22.0f)) {
            typingDataset = false;
            draggingSlider = 2;
            sliderX = sx;
            sliderW = sw;
            updateSliderValue(mx);
            return true;
        }

        float actY = lrY + 30.0f;
        float actH = 20.0f;
        float resetW = 70.0f;
        float trainW = Math.max(60.0f, sw - resetW - 6.0f);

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

        float resetX = sx + trainW + 6.0f;
        if (isInside(mx, my, resetX, actY, resetW, actH)) {
            typingDataset = false;
            if (model.isTraining()) {
                host.showToast("Wait for training to finish");
                return true;
            }
            model.resetToDefaultWeights();
            host.showToast("GRU weights reset to defaults");
            return true;
        }

        // Datasets column
        float dPad = 9.0f;
        float dix = rightX + dPad;
        float diw = rightW - dPad * 2.0f;
        float barY = iy + 23.0f;
        float barH = 20.0f;
        float createW = 46.0f;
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

        float listY = barY + barH + 8.0f;
        float listH = Math.max(24.0f, iy + ih - dPad - listY);
        if (isInside(mx, my, dix, listY, diw, listH)) {
            List<String> datasets = recorder.listDatasets();
            float rowH = 22.0f;
            float rowGap = 4.0f;
            for (int i = 0; i < datasets.size(); i++) {
                float ry = listY + i * (rowH + rowGap) - listScroll;
                if (isInside(mx, my, dix, ry, diw, rowH)) {
                    String name = datasets.get(i);
                    float delSize = 14.0f;
                    float delX = dix + diw - delSize - 4.0f;
                    float delY = ry + (rowH - delSize) * 0.5f;
                    if (isInside(mx, my, delX, delY, delSize, delSize)) {
                        if (recorder.deleteDataset(name)) {
                            host.showToast("Deleted: " + name);
                        } else {
                            host.showToast("Failed to delete " + name);
                        }
                    } else if (recorder.selectDataset(name)) {
                        host.showToast("Selected: " + name + " (" + recorder.getSampleCount() + ")");
                    }
                    return true;
                }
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

    private static int myOrNeg(int mouseY) {
        return mouseY;
    }

    private static boolean isInside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}
