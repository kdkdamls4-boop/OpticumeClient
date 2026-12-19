package dev.opticumeclient.client.combat.neuro;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pure-Java 1-layer GRU neural rotation predictor (8 inputs -> 16 hidden -> 2 angular step outputs)
 * producing human-like ballistic acceleration, subtle overshoot damping, and trainable weights from .neuro datasets.
 */
public final class GruRotationModel {
    public static final int INPUT_DIM = 8;
    public static final int HIDDEN_DIM = 16;
    public static final int OUTPUT_DIM = 2;

    private static final GruRotationModel INSTANCE = new GruRotationModel();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService TRAIN_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "opticume-neuro-train");
        t.setDaemon(true);
        return t;
    });

    // GRU gates (z = update, r = reset, n = candidate)
    private final float[][] wz = new float[HIDDEN_DIM][INPUT_DIM];
    private final float[][] uz = new float[HIDDEN_DIM][HIDDEN_DIM];
    private final float[] bz = new float[HIDDEN_DIM];

    private final float[][] wr = new float[HIDDEN_DIM][INPUT_DIM];
    private final float[][] ur = new float[HIDDEN_DIM][HIDDEN_DIM];
    private final float[] br = new float[HIDDEN_DIM];

    private final float[][] wn = new float[HIDDEN_DIM][INPUT_DIM];
    private final float[][] un = new float[HIDDEN_DIM][HIDDEN_DIM];
    private final float[] bn = new float[HIDDEN_DIM];

    // Linear readout head from hidden state + direct residual skip weights
    private final float[][] wOut = new float[OUTPUT_DIM][HIDDEN_DIM];
    private final float[] bOut = new float[OUTPUT_DIM];
    private float yawGain = 0.68f;
    private float pitchGain = 0.56f;
    private volatile boolean lastSaveFailed = false;

    private final float[] h = new float[HIDDEN_DIM];
    private float prevStepYaw = 0.0f;
    private float prevStepPitch = 0.0f;
    private int lastTargetId = Integer.MIN_VALUE;
    private File weightsFile;
    private boolean initialized = false;

    private final AtomicBoolean trainingActive = new AtomicBoolean(false);
    private final AtomicBoolean evaluatingActive = new AtomicBoolean(false);
    private volatile int currentEpoch = 0;
    private volatile int totalEpochs = 0;
    private volatile float lastLoss = 0.0f;
    private volatile int lastTrainedSamples = 0;
    private volatile long lastTrainDurationMs = 0L;
    private volatile String lastTrainError = "";

    public static final class WeightSnapshot {
        public final float[][] wz, uz, wr, ur, wn, un, wOut;
        public final float[] bz, br, bn, bOut;
        public final float yawGain, pitchGain;

        WeightSnapshot(GruRotationModel m) {
            this.wz = clone2D(m.wz);
            this.uz = clone2D(m.uz);
            this.bz = m.bz.clone();
            this.wr = clone2D(m.wr);
            this.ur = clone2D(m.ur);
            this.br = m.br.clone();
            this.wn = clone2D(m.wn);
            this.un = clone2D(m.un);
            this.bn = m.bn.clone();
            this.wOut = clone2D(m.wOut);
            this.bOut = m.bOut.clone();
            this.yawGain = m.yawGain;
            this.pitchGain = m.pitchGain;
        }

        private WeightSnapshot(WeightSnapshot src) {
            this.wz = clone2D(src.wz);
            this.uz = clone2D(src.uz);
            this.bz = src.bz.clone();
            this.wr = clone2D(src.wr);
            this.ur = clone2D(src.ur);
            this.br = src.br.clone();
            this.wn = clone2D(src.wn);
            this.un = clone2D(src.un);
            this.bn = src.bn.clone();
            this.wOut = clone2D(src.wOut);
            this.bOut = src.bOut.clone();
            this.yawGain = src.yawGain;
            this.pitchGain = src.pitchGain;
        }

        public WeightSnapshot copy() {
            return new WeightSnapshot(this);
        }

        private static float[][] clone2D(float[][] src) {
            float[][] out = new float[src.length][];
            for (int i = 0; i < src.length; i++) {
                out[i] = src[i].clone();
            }
            return out;
        }
    }

    private GruRotationModel() {
    }

    public static GruRotationModel getInstance() {
        return INSTANCE;
    }

    public synchronized void ensureInitialized() {
        if (initialized) return;
        initialized = true;
        initPretrainedWeights();
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        File dir = new File(gameDir, "opticumeclient/neuro");
        if (!dir.exists()) dir.mkdirs();
        weightsFile = new File(dir, "gru_weights.json");
        loadWeights();
    }

    public synchronized void resetForTests() {
        initialized = false;
        weightsFile = null;
        lastSaveFailed = false;
        resetState();
        initPretrainedWeights();
        currentEpoch = 0;
        totalEpochs = 0;
        lastLoss = 0.0f;
        lastTrainedSamples = 0;
        lastTrainDurationMs = 0L;
        lastTrainError = "";
        evaluatingActive.set(false);
        NeuroQuickEvaluator.resetForTests();
    }

    public synchronized WeightSnapshot captureSnapshot() {
        ensureInitialized();
        return new WeightSnapshot(this);
    }

    public static WeightSnapshot createDefaultSnapshot() {
        GruRotationModel temp = new GruRotationModel();
        temp.initPretrainedWeights();
        return new WeightSnapshot(temp);
    }

    public boolean isEvaluating() {
        return evaluatingActive.get();
    }

    public CompletableFuture<NeuroQuickEvaluator.QuickCheckReport> evaluateAsync(String datasetName, boolean holdoutOnly) {
        if (!evaluatingActive.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(NeuroQuickEvaluator.getLastReport());
        }
        final WeightSnapshot snap = captureSnapshot();
        final WeightSnapshot defSnap = createDefaultSnapshot();
        return CompletableFuture.supplyAsync(() -> {
            try {
                NeuroDatasetRecorder.DatasetReadReport readReport = NeuroDatasetRecorder.getInstance().readDatasetReport(datasetName);
                String resolvedName = (datasetName == null || datasetName.isBlank())
                        ? NeuroDatasetRecorder.getInstance().getActiveDatasetName()
                        : datasetName;
                return NeuroQuickEvaluator.evaluateAndStore(resolvedName, readReport, snap, defSnap, holdoutOnly);
            } finally {
                evaluatingActive.set(false);
            }
        }, TRAIN_EXECUTOR);
    }

    static float[] predictRawStep(WeightSnapshot w,
                                float[] localH,
                                float prevStepYaw,
                                float prevStepPitch,
                                float errYawDeg,
                                float errPitchDeg,
                                float distance,
                                float targetVelHoriz,
                                float targetHurtFrac) {
        float[] x = buildInputVector(errYawDeg, errPitchDeg, distance, targetVelHoriz,
                prevStepYaw, prevStepPitch, targetHurtFrac);
        float[] hNext = forwardCell(x, localH, w);
        System.arraycopy(hNext, 0, localH, 0, HIDDEN_DIM);

        float out0 = w.bOut[0];
        float out1 = w.bOut[1];
        for (int j = 0; j < HIDDEN_DIM; j++) {
            out0 += w.wOut[0][j] * localH[j];
            out1 += w.wOut[1][j] * localH[j];
        }

        float yawNorm = Mth.clamp(errYawDeg / 45.0f, -1.0f, 1.0f);
        float pitchNorm = Mth.clamp(errPitchDeg / 35.0f, -1.0f, 1.0f);
        float modYaw = 0.65f + 0.35f * (float) Math.tanh(out0);
        float modPitch = 0.65f + 0.35f * (float) Math.tanh(out1);

        float rawStepYaw = yawNorm * 45.0f * w.yawGain * modYaw + prevStepYaw * 0.14f;
        float rawStepPitch = pitchNorm * 35.0f * w.pitchGain * modPitch + prevStepPitch * 0.12f;

        if (Math.abs(errYawDeg) < 1.2f) rawStepYaw *= 0.45f;
        if (Math.abs(errPitchDeg) < 1.0f) rawStepPitch *= 0.45f;

        return new float[]{rawStepYaw, rawStepPitch};
    }

    public synchronized void resetState() {
        for (int i = 0; i < HIDDEN_DIM; i++) h[i] = 0.0f;
        prevStepYaw = 0.0f;
        prevStepPitch = 0.0f;
        lastTargetId = Integer.MIN_VALUE;
    }

    /**
     * Predicts organic angular step [stepYawDeg, stepPitchDeg] for the current tick.
     */
    public synchronized float[] step(int targetId,
                                     float errYawDeg,
                                     float errPitchDeg,
                                     float distance,
                                     float targetVelHoriz,
                                     float targetHurtFrac,
                                     float maxYawSpeed,
                                     float maxPitchSpeed) {
        ensureInitialized();
        if (targetId != lastTargetId) {
            for (int i = 0; i < HIDDEN_DIM; i++) h[i] *= 0.25f;
            lastTargetId = targetId;
        }

        float[] x = buildInputVector(errYawDeg, errPitchDeg, distance, targetVelHoriz,
                prevStepYaw, prevStepPitch, targetHurtFrac);
        float[] hNext = forwardCell(x, h);
        System.arraycopy(hNext, 0, h, 0, HIDDEN_DIM);

        float out0 = bOut[0];
        float out1 = bOut[1];
        for (int j = 0; j < HIDDEN_DIM; j++) {
            out0 += wOut[0][j] * h[j];
            out1 += wOut[1][j] * h[j];
        }

        // Combine learned non-linear GRU modulation with proportional target-center convergence
        float yawNorm = Mth.clamp(errYawDeg / 45.0f, -1.0f, 1.0f);
        float pitchNorm = Mth.clamp(errPitchDeg / 35.0f, -1.0f, 1.0f);
        float modYaw = 0.65f + 0.35f * (float) Math.tanh(out0);
        float modPitch = 0.65f + 0.35f * (float) Math.tanh(out1);

        float rawStepYaw = yawNorm * 45.0f * yawGain * modYaw + prevStepYaw * 0.14f;
        float rawStepPitch = pitchNorm * 35.0f * pitchGain * modPitch + prevStepPitch * 0.12f;

        // Soft deadzone damping right on hitbox center for realistic micro-settle
        if (Math.abs(errYawDeg) < 1.2f) rawStepYaw *= 0.45f;
        if (Math.abs(errPitchDeg) < 1.0f) rawStepPitch *= 0.45f;

        float stepYaw = Mth.clamp(rawStepYaw, -maxYawSpeed, maxYawSpeed);
        float stepPitch = Mth.clamp(rawStepPitch, -maxPitchSpeed, maxPitchSpeed);
        prevStepYaw = stepYaw;
        prevStepPitch = stepPitch;
        return new float[]{stepYaw, stepPitch};
    }

    public boolean isTraining() {
        return trainingActive.get();
    }

    public int getCurrentEpoch() {
        return currentEpoch;
    }

    public int getTotalEpochs() {
        return totalEpochs;
    }

    public float getTrainProgress() {
        int tot = totalEpochs;
        return tot > 0 ? Mth.clamp((float) currentEpoch / tot, 0.0f, 1.0f) : 0.0f;
    }

    public float getLastLoss() {
        return lastLoss;
    }

    public int getLastTrainedSamples() {
        return lastTrainedSamples;
    }

    public long getLastTrainDurationMs() {
        return lastTrainDurationMs;
    }

    public String getLastTrainError() {
        return lastTrainError;
    }

    public boolean trainAsync(List<NeuroDatasetRecorder.Sample> samples, int epochs, float lr) {
        if (samples == null || samples.size() < 8) {
            lastTrainError = "Need at least 8 samples";
            return false;
        }
        if (!trainingActive.compareAndSet(false, true)) {
            return false;
        }
        final int clampedEpochs = Mth.clamp(epochs, 1, 100);
        final float clampedLr = Mth.clamp(lr, 1.0e-4f, 0.2f);
        final List<NeuroDatasetRecorder.Sample> snapshotSamples = List.copyOf(samples);
        currentEpoch = 0;
        totalEpochs = clampedEpochs;
        lastTrainError = "";

        TRAIN_EXECUTOR.execute(() -> {
            try {
                executeTrainingPass(snapshotSamples, clampedEpochs, clampedLr);
            } catch (Throwable t) {
                lastTrainError = t.getMessage() != null ? t.getMessage() : "Training failed";
            } finally {
                trainingActive.set(false);
            }
        });
        return true;
    }

    public int trainFromDataset(List<NeuroDatasetRecorder.Sample> samples, int epochs, float lr) {
        if (samples == null || samples.size() < 8) {
            lastTrainError = "Need at least 8 samples";
            return 0;
        }
        if (!trainingActive.compareAndSet(false, true)) {
            return 0;
        }
        try {
            int clampedEpochs = Mth.clamp(epochs, 1, 100);
            float clampedLr = Mth.clamp(lr, 1.0e-4f, 0.2f);
            currentEpoch = 0;
            totalEpochs = clampedEpochs;
            lastTrainError = "";
            return executeTrainingPass(samples, clampedEpochs, clampedLr);
        } finally {
            trainingActive.set(false);
        }
    }

    private int executeTrainingPass(List<NeuroDatasetRecorder.Sample> samples, int epochs, float lr) {
        NeuroQuickEvaluator.clearLastReport();
        long startNs = System.nanoTime();
        WeightSnapshot snap;
        synchronized (this) {
            ensureInitialized();
            snap = new WeightSnapshot(this);
        }

        float[] localH = new float[HIDDEN_DIM];
        float finalMse = 0.0f;

        for (int ep = 0; ep < epochs; ep++) {
            for (int i = 0; i < HIDDEN_DIM; i++) localH[i] = 0.0f;
            float trainPrevYaw = 0.0f;
            float trainPrevPitch = 0.0f;
            float prevErrYaw = Float.NaN;
            float prevDist = Float.NaN;
            double sqErrSum = 0.0;
            int lossCount = 0;

            for (NeuroDatasetRecorder.Sample s : samples) {
                boolean resetBoundary = s.sessionStart();
                if (!resetBoundary && !Float.isNaN(prevErrYaw)) {
                    float errJump = Math.abs(Mth.wrapDegrees(s.errYaw() - prevErrYaw));
                    float distJump = Math.abs(s.dist() - prevDist);
                    if (errJump > 40.0f || distJump > 1.8f) {
                        resetBoundary = true;
                    }
                }
                if (resetBoundary) {
                    for (int i = 0; i < HIDDEN_DIM; i++) localH[i] = 0.0f;
                    trainPrevYaw = 0.0f;
                    trainPrevPitch = 0.0f;
                }
                float[] x = buildInputVector(s.errYaw(), s.errPitch(), s.dist(), s.velHoriz(),
                        trainPrevYaw, trainPrevPitch, s.hurtFrac());
                localH = forwardCell(x, localH, snap);

                // Supervise readout head against the exact inference modulation equation:
                // rawStep = (norm * range * gain * (0.65 + 0.35 * tanh(out)) + prevStep * decay) * deadzoneScale
                float baseYaw = Mth.clamp(s.errYaw() / 45.0f, -1.0f, 1.0f) * 45.0f * snap.yawGain;
                float basePitch = Mth.clamp(s.errPitch() / 35.0f, -1.0f, 1.0f) * 35.0f * snap.pitchGain;
                float dzYaw = Math.abs(s.errYaw()) < 1.2f ? 0.45f : 1.0f;
                float dzPitch = Math.abs(s.errPitch()) < 1.0f ? 0.45f : 1.0f;

                float pred0 = snap.bOut[0];
                float pred1 = snap.bOut[1];
                for (int j = 0; j < HIDDEN_DIM; j++) {
                    pred0 += snap.wOut[0][j] * localH[j];
                    pred1 += snap.wOut[1][j] * localH[j];
                }
                float err0 = 0.0f;
                if (Math.abs(baseYaw * dzYaw) > 1.0e-3f) {
                    float desiredModY = ((s.humanStepYaw() / dzYaw) - trainPrevYaw * 0.14f) / baseYaw;
                    float targetTanhY = Mth.clamp((desiredModY - 0.65f) / 0.35f, -1.0f, 1.0f);
                    err0 = (float) Math.tanh(pred0) - targetTanhY;
                    sqErrSum += err0 * err0;
                    lossCount++;
                }
                float err1 = 0.0f;
                if (Math.abs(basePitch * dzPitch) > 1.0e-3f) {
                    float desiredModP = ((s.humanStepPitch() / dzPitch) - trainPrevPitch * 0.12f) / basePitch;
                    float targetTanhP = Mth.clamp((desiredModP - 0.65f) / 0.35f, -1.0f, 1.0f);
                    err1 = (float) Math.tanh(pred1) - targetTanhP;
                    sqErrSum += err1 * err1;
                    lossCount++;
                }

                snap.bOut[0] -= lr * err0;
                snap.bOut[1] -= lr * err1;
                for (int j = 0; j < HIDDEN_DIM; j++) {
                    snap.wOut[0][j] = Mth.clamp(snap.wOut[0][j] - lr * err0 * localH[j], -1.5f, 1.5f);
                    snap.wOut[1][j] = Mth.clamp(snap.wOut[1][j] - lr * err1 * localH[j], -1.5f, 1.5f);
                }

                trainPrevYaw = s.humanStepYaw();
                trainPrevPitch = s.humanStepPitch();
                prevErrYaw = s.errYaw();
                prevDist = s.dist();
            }

            finalMse = lossCount > 0 ? (float) (sqErrSum / lossCount) : 0.0f;
            lastLoss = finalMse;
            currentEpoch = ep + 1;
        }

        synchronized (this) {
            System.arraycopy(snap.bOut, 0, bOut, 0, OUTPUT_DIM);
            for (int rIdx = 0; rIdx < OUTPUT_DIM; rIdx++) {
                System.arraycopy(snap.wOut[rIdx], 0, wOut[rIdx], 0, HIDDEN_DIM);
            }
            saveWeights();
        }
        lastTrainedSamples = samples.size();
        lastTrainDurationMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
        return samples.size();
    }

    private static float[] buildInputVector(float errYaw, float errPitch, float dist, float velHoriz,
                                            float prevYawStep, float prevPitchStep, float hurtFrac) {
        return new float[]{
                Mth.clamp(errYaw / 45.0f, -1.5f, 1.5f),
                Mth.clamp(errPitch / 35.0f, -1.5f, 1.5f),
                Mth.clamp(dist / 6.0f, 0.0f, 1.5f),
                Mth.clamp(velHoriz * 2.5f, 0.0f, 1.5f),
                Mth.clamp(prevYawStep / 30.0f, -1.5f, 1.5f),
                Mth.clamp(prevPitchStep / 30.0f, -1.5f, 1.5f),
                Mth.clamp(hurtFrac, 0.0f, 1.0f),
                1.0f
        };
    }

    private float[] forwardCell(float[] x, float[] prevH) {
        return forwardCellArrays(x, prevH, wz, uz, bz, wr, ur, br, wn, un, bn);
    }

    private static float[] forwardCell(float[] x, float[] prevH, WeightSnapshot w) {
        return forwardCellArrays(x, prevH, w.wz, w.uz, w.bz, w.wr, w.ur, w.br, w.wn, w.un, w.bn);
    }

    private static float[] forwardCellArrays(float[] x, float[] prevH,
                                             float[][] wz, float[][] uz, float[] bz,
                                             float[][] wr, float[][] ur, float[] br,
                                             float[][] wn, float[][] un, float[] bn) {
        float[] z = new float[HIDDEN_DIM];
        float[] r = new float[HIDDEN_DIM];
        float[] n = new float[HIDDEN_DIM];
        float[] nextH = new float[HIDDEN_DIM];

        for (int i = 0; i < HIDDEN_DIM; i++) {
            float accZ = bz[i];
            float accR = br[i];
            for (int k = 0; k < INPUT_DIM; k++) {
                accZ += wz[i][k] * x[k];
                accR += wr[i][k] * x[k];
            }
            for (int j = 0; j < HIDDEN_DIM; j++) {
                accZ += uz[i][j] * prevH[j];
                accR += ur[i][j] * prevH[j];
            }
            z[i] = sigmoid(accZ);
            r[i] = sigmoid(accR);
        }

        for (int i = 0; i < HIDDEN_DIM; i++) {
            float accN = bn[i];
            for (int k = 0; k < INPUT_DIM; k++) {
                accN += wn[i][k] * x[k];
            }
            for (int j = 0; j < HIDDEN_DIM; j++) {
                accN += un[i][j] * (r[j] * prevH[j]);
            }
            n[i] = (float) Math.tanh(accN);
            nextH[i] = (1.0f - z[i]) * prevH[i] + z[i] * n[i];
        }
        return nextH;
    }

    private static float sigmoid(float x) {
        return 1.0f / (1.0f + (float) Math.exp(-Mth.clamp(x, -12.0f, 12.0f)));
    }

    public synchronized void resetToDefaultWeights() {
        ensureInitialized();
        initPretrainedWeights();
        currentEpoch = 0;
        totalEpochs = 0;
        lastLoss = 0.0f;
        lastTrainedSamples = 0;
        lastTrainDurationMs = 0L;
        lastTrainError = "";
        NeuroQuickEvaluator.clearLastReport();
        saveWeights();
    }

    private void initPretrainedWeights() {
        Random rng = new Random(20260326L);
        for (int i = 0; i < HIDDEN_DIM; i++) {
            bz[i] = -0.25f + (rng.nextFloat() - 0.5f) * 0.2f;
            br[i] = 0.1f + (rng.nextFloat() - 0.5f) * 0.2f;
            bn[i] = (rng.nextFloat() - 0.5f) * 0.12f;
            for (int k = 0; k < INPUT_DIM; k++) {
                wz[i][k] = (rng.nextFloat() - 0.5f) * 0.35f;
                wr[i][k] = (rng.nextFloat() - 0.5f) * 0.35f;
                wn[i][k] = (rng.nextFloat() - 0.5f) * 0.42f;
            }
            for (int j = 0; j < HIDDEN_DIM; j++) {
                uz[i][j] = (rng.nextFloat() - 0.5f) * 0.18f;
                ur[i][j] = (rng.nextFloat() - 0.5f) * 0.18f;
                un[i][j] = (rng.nextFloat() - 0.5f) * 0.22f;
            }
            // Structured features for organic error->acceleration coupling
            wn[i][0] += (i % 2 == 0 ? 0.55f : -0.45f);
            wn[i][1] += (i % 3 == 0 ? 0.45f : -0.35f);
            wOut[0][i] = (i % 2 == 0 ? 0.18f : -0.10f);
            wOut[1][i] = (i % 3 == 0 ? 0.16f : -0.09f);
        }
        bOut[0] = 0.22f;
        bOut[1] = 0.18f;
        yawGain = 0.68f;
        pitchGain = 0.56f;
    }

    public boolean hasSaveFailed() {
        return lastSaveFailed;
    }

    private void loadWeights() {
        if (weightsFile == null || !weightsFile.exists()) return;
        try (Reader r = Files.newBufferedReader(weightsFile.toPath(), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(r);
            if (!el.isJsonObject()) return;
            JsonObject o = el.getAsJsonObject();

            float tmpYawGain = yawGain;
            float tmpPitchGain = pitchGain;
            float[] tmpBOut = bOut.clone();
            float[][] tmpWOut = new float[OUTPUT_DIM][HIDDEN_DIM];
            for (int rIdx = 0; rIdx < OUTPUT_DIM; rIdx++) {
                System.arraycopy(wOut[rIdx], 0, tmpWOut[rIdx], 0, HIDDEN_DIM);
            }

            if (o.has("yawGain")) {
                float v = o.get("yawGain").getAsFloat();
                if (!Float.isFinite(v)) return;
                tmpYawGain = v;
            }
            if (o.has("pitchGain")) {
                float v = o.get("pitchGain").getAsFloat();
                if (!Float.isFinite(v)) return;
                tmpPitchGain = v;
            }
            if (o.has("bOut")) {
                if (!o.get("bOut").isJsonArray()) return;
                JsonArray b = o.getAsJsonArray("bOut");
                for (int i = 0; i < Math.min(OUTPUT_DIM, b.size()); i++) {
                    float v = b.get(i).getAsFloat();
                    if (!Float.isFinite(v)) return;
                    tmpBOut[i] = v;
                }
            }
            if (o.has("wOut")) {
                if (!o.get("wOut").isJsonArray()) return;
                JsonArray rows = o.getAsJsonArray("wOut");
                for (int rIdx = 0; rIdx < Math.min(OUTPUT_DIM, rows.size()); rIdx++) {
                    if (!rows.get(rIdx).isJsonArray()) return;
                    JsonArray row = rows.get(rIdx).getAsJsonArray();
                    for (int cIdx = 0; cIdx < Math.min(HIDDEN_DIM, row.size()); cIdx++) {
                        float v = row.get(cIdx).getAsFloat();
                        if (!Float.isFinite(v)) return;
                        tmpWOut[rIdx][cIdx] = v;
                    }
                }
            }

            yawGain = tmpYawGain;
            pitchGain = tmpPitchGain;
            System.arraycopy(tmpBOut, 0, bOut, 0, OUTPUT_DIM);
            for (int rIdx = 0; rIdx < OUTPUT_DIM; rIdx++) {
                System.arraycopy(tmpWOut[rIdx], 0, wOut[rIdx], 0, HIDDEN_DIM);
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean saveWeights() {
        if (weightsFile == null) {
            lastSaveFailed = true;
            return false;
        }
        try {
            JsonObject o = new JsonObject();
            o.addProperty("yawGain", yawGain);
            o.addProperty("pitchGain", pitchGain);
            JsonArray b = new JsonArray();
            for (float v : bOut) b.add(v);
            o.add("bOut", b);
            JsonArray rows = new JsonArray();
            for (int rIdx = 0; rIdx < OUTPUT_DIM; rIdx++) {
                JsonArray row = new JsonArray();
                for (int cIdx = 0; cIdx < HIDDEN_DIM; cIdx++) row.add(wOut[rIdx][cIdx]);
                rows.add(row);
            }
            o.add("wOut", rows);
            AtomicFileWriter.writeUtf8(weightsFile, w -> GSON.toJson(o, w));
            lastSaveFailed = false;
            return true;
        } catch (Throwable t) {
            lastSaveFailed = true;
            System.err.println("[OpticumeClient] Failed to save GRU weights: " + t.getMessage());
            return false;
        }
    }
}
