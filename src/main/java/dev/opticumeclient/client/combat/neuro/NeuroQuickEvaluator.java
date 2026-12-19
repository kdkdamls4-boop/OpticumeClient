package dev.opticumeclient.client.combat.neuro;

import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java, thread-safe quick validator and benchmark for {@link GruRotationModel} weight snapshots
 * and recorded {@link NeuroDatasetRecorder} datasets. Never mutates live model state.
 */
public final class NeuroQuickEvaluator {
    public enum Verdict {
        PASS,
        WARN,
        FAIL
    }

    public record DatasetHealth(int totalLines, int validSamples, int corruptedLines,
                                int sessionCount, int outlierSamples, float pitchCoverageFrac) {
    }

    public record QuickCheckReport(
            String datasetName,
            boolean holdoutOnly,
            boolean weightsFinite,
            int nanCount,
            DatasetHealth health,
            int evaluatedSamples,
            float maeYawDeg,
            float maePitchDeg,
            float rmseYawDeg,
            float rmsePitchDeg,
            float p95ErrDeg,
            float directionAgreementPct,
            float deltaRmsePct,
            float avgInferenceMicros,
            float p99InferenceMicros,
            Verdict verdict,
            List<String> hints,
            long timestampMs
    ) {
        public String shortSummary() {
            return String.format(Locale.US,
                    "%s | MAE Y/P %.2f/%.2f° | Dir %.0f%% | ΔBase %+.1f%% | %.1f µs/t",
                    verdict.name(), maeYawDeg, maePitchDeg, directionAgreementPct, deltaRmsePct, avgInferenceMicros);
        }
    }

    private static volatile QuickCheckReport lastReport = null;

    private NeuroQuickEvaluator() {
    }

    public static QuickCheckReport getLastReport() {
        return lastReport;
    }

    public static void clearLastReport() {
        lastReport = null;
    }

    public static void resetForTests() {
        clearLastReport();
    }

    public static QuickCheckReport evaluateAndStore(String datasetName,
                                                    NeuroDatasetRecorder.DatasetReadReport datasetReport,
                                                    GruRotationModel.WeightSnapshot snapshot,
                                                    GruRotationModel.WeightSnapshot defaultSnapshot,
                                                    boolean holdoutOnly) {
        QuickCheckReport report = evaluate(datasetName, datasetReport, snapshot, defaultSnapshot, holdoutOnly);
        lastReport = report;
        return report;
    }

    public static QuickCheckReport evaluate(String datasetName,
                                            NeuroDatasetRecorder.DatasetReadReport datasetReport,
                                            GruRotationModel.WeightSnapshot snapshot,
                                            GruRotationModel.WeightSnapshot defaultSnapshot,
                                            boolean holdoutOnly) {
        String safeName = (datasetName == null || datasetName.isBlank()) ? "dataset.csv" : datasetName;
        int nanCount = countNonFiniteWeights(snapshot);
        boolean weightsFinite = nanCount == 0;

        NeuroDatasetRecorder.DatasetReadReport dr = datasetReport != null
                ? datasetReport
                : new NeuroDatasetRecorder.DatasetReadReport(List.of(), 0, 0, 0, 0, 0, 0.0f);
        DatasetHealth health = new DatasetHealth(
                dr.totalLines(),
                dr.validSamples(),
                dr.corruptedLines(),
                dr.sessionCount(),
                dr.outlierSamples(),
                dr.pitchCoverageFrac()
        );

        List<String> hints = new ArrayList<>();
        if (!weightsFinite) {
            hints.add("FAIL: NaN/Inf in GRU weights (" + nanCount + ") — click Reset");
            return new QuickCheckReport(
                    safeName, holdoutOnly, false, nanCount, health, 0,
                    Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                    0.0f, 0.0f, 0.0f, 0.0f, Verdict.FAIL, Collections.unmodifiableList(hints), System.currentTimeMillis()
            );
        }

        List<NeuroDatasetRecorder.Sample> allSamples = dr.samples();
        if (allSamples.size() < 8) {
            hints.add("FAIL: Need at least 8 valid samples (" + allSamples.size() + " found)");
            return new QuickCheckReport(
                    safeName, holdoutOnly, true, 0, health, 0,
                    0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 0.0f, 0.0f, Verdict.FAIL, Collections.unmodifiableList(hints), System.currentTimeMillis()
            );
        }

        List<NeuroDatasetRecorder.Sample> evalSamples;
        if (holdoutOnly && allSamples.size() >= 40) {
            int splitIdx = Math.max(1, (int) Math.floor(allSamples.size() * 0.8));
            evalSamples = allSamples.subList(splitIdx, allSamples.size());
        } else {
            evalSamples = allSamples;
        }

        PassMetrics modelMetrics = runInferencePass(evalSamples, snapshot, true);
        PassMetrics defaultMetrics = runInferencePass(evalSamples,
                defaultSnapshot != null ? defaultSnapshot : GruRotationModel.createDefaultSnapshot(), false);

        float modelRmseCombined = (float) Math.hypot(modelMetrics.rmseYaw, modelMetrics.rmsePitch);
        float defaultRmseCombined = (float) Math.hypot(defaultMetrics.rmseYaw, defaultMetrics.rmsePitch);
        float deltaRmsePct = defaultRmseCombined > 1.0e-4f
                ? ((modelRmseCombined - defaultRmseCombined) / defaultRmseCombined) * 100.0f
                : 0.0f;

        boolean hasFail = !Float.isFinite(modelMetrics.rmseYaw) || !Float.isFinite(modelMetrics.rmsePitch);
        boolean hasWarn = false;

        if (health.validSamples() < 200) {
            hasWarn = true;
            hints.add("WARN: Low sample count (" + health.validSamples() + " < 200)");
        }
        if (health.corruptedLines() > 0) {
            hasWarn = true;
            hints.add("WARN: Skipped " + health.corruptedLines() + " corrupted CSV lines");
        }
        if (health.outlierSamples() > Math.max(3, health.validSamples() * 0.05)) {
            hasWarn = true;
            hints.add("WARN: High step outliers (" + health.outlierSamples() + ")");
        }
        if (health.pitchCoverageFrac() < 0.10f) {
            hasWarn = true;
            hints.add("WARN: Low pitch coverage (" + Math.round(health.pitchCoverageFrac() * 100.0f) + "% < 10%)");
        }
        if (deltaRmsePct > 5.0f) {
            hasWarn = true;
            hints.add(String.format(Locale.US, "WARN: %.1f%% worse RMSE than default weights", deltaRmsePct));
        }
        if (modelMetrics.dirAgreementPct < 60.0f) {
            hasWarn = true;
            hints.add(String.format(Locale.US, "WARN: Low direction match (%.0f%%)", modelMetrics.dirAgreementPct));
        }
        if (modelMetrics.p99Micros > 100.0f) {
            hasWarn = true;
            hints.add(String.format(Locale.US, "WARN: High latency p99=%.1f us", modelMetrics.p99Micros));
        }

        Verdict verdict = hasFail ? Verdict.FAIL : (hasWarn ? Verdict.WARN : Verdict.PASS);
        if (verdict == Verdict.PASS) {
            hints.add(String.format(Locale.US, "OK · %+.1f%% RMSE vs default · %.1f us/tick",
                    deltaRmsePct, modelMetrics.avgMicros));
        }

        return new QuickCheckReport(
                safeName,
                holdoutOnly,
                true,
                0,
                health,
                evalSamples.size(),
                modelMetrics.maeYaw,
                modelMetrics.maePitch,
                modelMetrics.rmseYaw,
                modelMetrics.rmsePitch,
                modelMetrics.p95Err,
                modelMetrics.dirAgreementPct,
                deltaRmsePct,
                modelMetrics.avgMicros,
                modelMetrics.p99Micros,
                verdict,
                Collections.unmodifiableList(hints),
                System.currentTimeMillis()
        );
    }

    private record PassMetrics(float maeYaw, float maePitch, float rmseYaw, float rmsePitch,
                               float p95Err, float dirAgreementPct, float avgMicros, float p99Micros) {
    }

    private static PassMetrics runInferencePass(List<NeuroDatasetRecorder.Sample> samples,
                                              GruRotationModel.WeightSnapshot snap,
                                              boolean measureLatency) {
        int n = samples.size();
        float[] evalH = new float[GruRotationModel.HIDDEN_DIM];
        float prevYaw = 0.0f;
        float prevPitch = 0.0f;
        float prevErrYaw = Float.NaN;
        float prevDist = Float.NaN;

        if (measureLatency) {
            // Brief warmup pass for consistent timing
            int warm = Math.min(n, 32);
            for (int i = 0; i < warm; i++) {
                NeuroDatasetRecorder.Sample s = samples.get(i);
                GruRotationModel.predictRawStep(snap, evalH, prevYaw, prevPitch,
                        s.errYaw(), s.errPitch(), s.dist(), s.velHoriz(), s.hurtFrac());
            }
            Arrays.fill(evalH, 0.0f);
        }

        double absYaw = 0.0;
        double absPitch = 0.0;
        double sqYaw = 0.0;
        double sqPitch = 0.0;
        double[] errs = new double[n];
        long[] latenciesNs = measureLatency ? new long[n] : null;
        long totalNs = 0L;
        int dirTotal = 0;
        int dirMatch = 0;

        for (int i = 0; i < n; i++) {
            NeuroDatasetRecorder.Sample s = samples.get(i);
            boolean boundary = (i == 0) || s.sessionStart();
            if (!boundary && !Float.isNaN(prevErrYaw)) {
                float errJump = Math.abs(Mth.wrapDegrees(s.errYaw() - prevErrYaw));
                float distJump = Math.abs(s.dist() - prevDist);
                if (errJump > 40.0f || distJump > 1.8f) {
                    boundary = true;
                }
            }
            if (boundary) {
                Arrays.fill(evalH, 0.0f);
                prevYaw = 0.0f;
                prevPitch = 0.0f;
            }

            long t0 = measureLatency ? System.nanoTime() : 0L;
            float[] raw = GruRotationModel.predictRawStep(snap, evalH, prevYaw, prevPitch,
                    s.errYaw(), s.errPitch(), s.dist(), s.velHoriz(), s.hurtFrac());
            float predYaw = Mth.clamp(raw[0], -45.0f, 45.0f);
            float predPitch = Mth.clamp(raw[1], -35.0f, 35.0f);
            if (measureLatency) {
                long dt = Math.max(0L, System.nanoTime() - t0);
                latenciesNs[i] = dt;
                totalNs += dt;
            }

            float dy = Math.abs(predYaw - s.humanStepYaw());
            float dp = Math.abs(predPitch - s.humanStepPitch());
            absYaw += dy;
            absPitch += dp;
            sqYaw += (double) dy * dy;
            sqPitch += (double) dp * dp;
            errs[i] = Math.hypot(dy, dp);

            if (Math.abs(s.humanStepYaw()) >= 0.5f) {
                dirTotal++;
                if (predYaw * s.humanStepYaw() > 0.0f) {
                    dirMatch++;
                }
            }

            prevYaw = predYaw;
            prevPitch = predPitch;
            prevErrYaw = s.errYaw();
            prevDist = s.dist();
        }

        Arrays.sort(errs);
        int p95Idx = Math.min(n - 1, Math.max(0, (int) Math.floor(0.95 * (n - 1))));
        float p95Err = (float) errs[p95Idx];

        float avgMicros = 0.0f;
        float p99Micros = 0.0f;
        if (measureLatency && n > 0) {
            avgMicros = (float) (totalNs / (1000.0 * n));
            Arrays.sort(latenciesNs);
            int p99Idx = Math.min(n - 1, Math.max(0, (int) Math.floor(0.99 * (n - 1))));
            p99Micros = latenciesNs[p99Idx] / 1000.0f;
        }

        float dirPct = dirTotal > 0 ? (100.0f * dirMatch / dirTotal) : 100.0f;
        return new PassMetrics(
                (float) (absYaw / n),
                (float) (absPitch / n),
                (float) Math.sqrt(sqYaw / n),
                (float) Math.sqrt(sqPitch / n),
                p95Err,
                dirPct,
                avgMicros,
                p99Micros
        );
    }

    public static int countNonFiniteWeights(GruRotationModel.WeightSnapshot w) {
        if (w == null) return 1;
        int bad = 0;
        if (!Float.isFinite(w.yawGain)) bad++;
        if (!Float.isFinite(w.pitchGain)) bad++;
        bad += countBad1D(w.bz) + countBad1D(w.br) + countBad1D(w.bn) + countBad1D(w.bOut);
        bad += countBad2D(w.wz) + countBad2D(w.uz)
                + countBad2D(w.wr) + countBad2D(w.ur)
                + countBad2D(w.wn) + countBad2D(w.un)
                + countBad2D(w.wOut);
        return bad;
    }

    private static int countBad1D(float[] arr) {
        if (arr == null) return 1;
        int bad = 0;
        for (float v : arr) {
            if (!Float.isFinite(v)) bad++;
        }
        return bad;
    }

    private static int countBad2D(float[][] arr) {
        if (arr == null) return 1;
        int bad = 0;
        for (float[] row : arr) {
            bad += countBad1D(row);
        }
        return bad;
    }
}
