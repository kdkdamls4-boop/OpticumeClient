package dev.opticumeclient.tests;

import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.combat.neuro.NeuroQuickEvaluator;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaConfig;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaGuard;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class NeuroSubsystemTest {
    private NeuroSubsystemTest() {
    }

    public static void runAll() {
        TestSupport.test("NeuroDatasetRecorder delete, bulk delete, path traversal, clear fix, trim, DatasetInfo", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
                File dir = rec.getNeuroDirectory();

                TestSupport.assertNull(NeuroDatasetRecorder.sanitizeDatasetName("../evil"), "rejects parent traversal");
                TestSupport.assertNull(NeuroDatasetRecorder.sanitizeDatasetName("sub/file"), "rejects slash");
                TestSupport.assertNull(NeuroDatasetRecorder.sanitizeDatasetName("C:bad"), "rejects colon");
                TestSupport.assertFalse(rec.deleteDataset("../evil.csv"), "delete rejects traversal");

                TestSupport.assertTrue(rec.createDataset("alpha"), "create alpha");
                Path alphaPath = dir.toPath().resolve("alpha.csv");
                Files.writeString(alphaPath,
                        "10.0,2.0,3.0,0.1,0.0,4.5,0.8\n"
                                + "8.0,1.5,3.0,0.1,0.0,3.6,0.6\n"
                                + "5.0,1.0,3.0,0.1,0.0,2.2,0.4\n",
                        StandardCharsets.UTF_8);
                TestSupport.assertTrue(rec.selectDataset("alpha.csv"), "reload alpha");
                TestSupport.assertEquals(3, rec.getSampleCount(), "alpha has 3 samples");

                // clear() must keep the file on disk and in listDatasets()
                rec.clear();
                TestSupport.assertTrue(Files.exists(alphaPath), "clear() preserves file on disk");
                TestSupport.assertEquals(0L, Files.size(alphaPath), "clear() writes empty file");
                TestSupport.assertEquals(0, rec.getSampleCount(), "clear() empties buffer");
                TestSupport.assertTrue(rec.listDatasets().contains("alpha.csv"), "cleared file remains listed");

                // trimLastSamples
                Files.writeString(alphaPath,
                        "12.0,4.0,3.0,0.1,0.0,5.0,1.0\n"
                                + "10.0,3.0,3.0,0.1,0.0,4.0,0.8\n"
                                + "8.0,2.0,3.0,0.1,0.0,3.0,0.6\n"
                                + "6.0,1.0,3.0,0.1,0.0,2.0,0.4\n",
                        StandardCharsets.UTF_8);
                TestSupport.assertTrue(rec.createDataset("beta"), "create beta");
                TestSupport.assertTrue(rec.selectDataset("alpha.csv"), "select alpha");
                int trimmed = rec.trimLastSamples(2);
                TestSupport.assertEquals(2, trimmed, "trimmed 2 samples");
                TestSupport.assertEquals(2, rec.getSampleCount(), "2 samples remain");

                rec.invalidateDatasetCache();
                List<NeuroDatasetRecorder.DatasetInfo> infos = rec.listDatasetInfos();
                NeuroDatasetRecorder.DatasetInfo alphaInfo = infos.stream()
                        .filter(i -> i.name().equals("alpha.csv"))
                        .findFirst()
                        .orElse(null);
                TestSupport.assertNotNull(alphaInfo, "DatasetInfo present for alpha.csv");
                TestSupport.assertEquals(2, alphaInfo.sampleCount(), "DatasetInfo sampleCount matches trimmed");
                TestSupport.assertEquals(1, alphaInfo.sessionCount(), "DatasetInfo sessionCount is 1");

                // Bulk delete
                TestSupport.assertTrue(rec.createDataset("gamma"), "create gamma");
                int deleted = rec.deleteDatasets(List.of("alpha.csv", "beta.csv", "../escape.csv"));
                TestSupport.assertEquals(2, deleted, "bulk delete removed 2 valid files");
                TestSupport.assertFalse(Files.exists(alphaPath), "alpha deleted");
                TestSupport.assertTrue(rec.listDatasets().contains("gamma.csv"), "gamma remains");
            });
        });

        TestSupport.test("NeuroDatasetRecorder merge preserves #META/#SESSION, skips bad lines, enforces 64k limit", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
                File dir = rec.getNeuroDirectory();

                Files.writeString(dir.toPath().resolve("part1.csv"),
                        "20.0,5.0,3.2,0.2,0.0,8.0,2.0\n"
                                + "bad,line,here\n"
                                + "NaN,1.0,3.0,0.1,0.0,1.0,0.5\n"
                                + "14.0,3.0,3.1,0.2,0.0,5.5,1.2\n",
                        StandardCharsets.UTF_8);
                Files.writeString(dir.toPath().resolve("part2.csv"),
                        "14.0,3.0,3.1,0.2,0.0,5.5,1.2\n"
                                + "9.0,2.0,3.0,0.1,0.0,3.5,0.8\n",
                        StandardCharsets.UTF_8);
                rec.invalidateDatasetCache();

                NeuroDatasetRecorder.MergeResult res = rec.mergeDatasets(List.of("part1.csv", "part2.csv"), "combo.csv", false);
                TestSupport.assertTrue(res.success(), "merge succeeds: " + res.message());
                TestSupport.assertEquals("combo.csv", res.targetName(), "merged target name");
                TestSupport.assertEquals(4, res.totalSamples(), "4 valid samples merged");
                TestSupport.assertEquals(2, res.sessionCount(), "2 session boundaries");
                TestSupport.assertEquals(2, res.skippedLines(), "2 corrupted lines skipped");

                String diskContent = Files.readString(dir.toPath().resolve("combo.csv"), StandardCharsets.UTF_8);
                TestSupport.assertTrue(diskContent.contains("#META schema=1"), "contains #META header");
                TestSupport.assertTrue(diskContent.contains("#SESSION part1.csv"), "contains #SESSION part1.csv");
                TestSupport.assertTrue(diskContent.contains("#SESSION part2.csv"), "contains #SESSION part2.csv");

                // Re-merge with a 3rd file and verify internal boundaries survive
                Files.writeString(dir.toPath().resolve("part3.csv"),
                        "18.0,4.0,3.0,0.1,0.0,7.0,1.5\n",
                        StandardCharsets.UTF_8);
                rec.invalidateDatasetCache();
                NeuroDatasetRecorder.MergeResult res2 = rec.mergeDatasets(List.of("combo.csv", "part3.csv"), "combo.csv", false);
                TestSupport.assertTrue(res2.success(), "re-merge overwriting target succeeds");
                TestSupport.assertEquals(5, res2.totalSamples(), "5 total samples");
                TestSupport.assertEquals(3, res2.sessionCount(), "3 session boundaries preserved on re-merge");

                List<NeuroDatasetRecorder.Sample> loaded = rec.getSamples();
                TestSupport.assertTrue(loaded.get(0).sessionStart(), "sample 0 starts session 1");
                TestSupport.assertFalse(loaded.get(1).sessionStart(), "sample 1 continues session 1");
                TestSupport.assertTrue(loaded.get(2).sessionStart(), "sample 2 starts session 2");
                TestSupport.assertFalse(loaded.get(3).sessionStart(), "sample 3 continues session 2");
                TestSupport.assertTrue(loaded.get(4).sessionStart(), "sample 4 starts session 3");

                // 64,000 limit enforcement
                StringBuilder big1 = new StringBuilder();
                StringBuilder big2 = new StringBuilder();
                for (int i = 0; i < 40_000; i++) {
                    big1.append("10.0,2.0,3.0,0.1,0.0,4.0,0.8\n");
                    big2.append("12.0,3.0,3.0,0.1,0.0,5.0,1.0\n");
                }
                Files.writeString(dir.toPath().resolve("big1.csv"), big1.toString(), StandardCharsets.UTF_8);
                Files.writeString(dir.toPath().resolve("big2.csv"), big2.toString(), StandardCharsets.UTF_8);
                rec.invalidateDatasetCache();
                NeuroDatasetRecorder.MergeResult bigRes = rec.mergeDatasets(List.of("big1.csv", "big2.csv"), "big_merged.csv", false);
                TestSupport.assertTrue(bigRes.success(), "big merge succeeds");
                TestSupport.assertTrue(bigRes.truncated(), "big merge reports truncated=true");
                TestSupport.assertEquals(NeuroDatasetRecorder.MAX_SAMPLES, bigRes.totalSamples(), "capped at 64000");
                TestSupport.assertTrue(rec.getSamples().get(0).sessionStart(), "head sample retains sessionStart=true");
            });
        });

        TestSupport.test("GruRotationModel.executeTrainingPass resets localH on sessionStart even with zero jump", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                GruRotationModel model = GruRotationModel.getInstance();

                // Build two datasets with IDENTICAL errYaw and dist across the middle boundary (zero errJump/distJump)
                List<NeuroDatasetRecorder.Sample> withBoundary = new ArrayList<>();
                List<NeuroDatasetRecorder.Sample> withoutBoundary = new ArrayList<>();
                for (int i = 0; i < 6; i++) {
                    NeuroDatasetRecorder.Sample s = new NeuroDatasetRecorder.Sample(
                            18.0f, 6.0f, 3.0f, 0.25f, 0.0f, 7.5f, 2.1f, false);
                    withBoundary.add(s);
                    withoutBoundary.add(s);
                }
                // Boundary sample has the exact same errYaw=18.0 and dist=3.0, but different step
                withBoundary.add(new NeuroDatasetRecorder.Sample(
                        18.0f, 6.0f, 3.0f, 0.25f, 0.0f, 11.5f, 3.2f, true));
                withoutBoundary.add(new NeuroDatasetRecorder.Sample(
                        18.0f, 6.0f, 3.0f, 0.25f, 0.0f, 11.5f, 3.2f, false));
                for (int i = 0; i < 4; i++) {
                    NeuroDatasetRecorder.Sample tail = new NeuroDatasetRecorder.Sample(
                            12.0f, 4.0f, 3.0f, 0.20f, 0.0f, 5.0f, 1.4f, false);
                    withBoundary.add(tail);
                    withoutBoundary.add(tail);
                }

                model.resetToDefaultWeights();
                model.trainFromDataset(withBoundary, 5, 0.02f);
                GruRotationModel.WeightSnapshot snapWith = model.captureSnapshot();

                model.resetToDefaultWeights();
                model.trainFromDataset(withoutBoundary, 5, 0.02f);
                GruRotationModel.WeightSnapshot snapWithout = model.captureSnapshot();

                double maxDiff = 0.0;
                for (int j = 0; j < GruRotationModel.HIDDEN_DIM; j++) {
                    maxDiff = Math.max(maxDiff, Math.abs(snapWith.wOut[0][j] - snapWithout.wOut[0][j]));
                }
                TestSupport.assertTrue(maxDiff > 1.0e-5,
                        "sessionStart=true must reset localH even when errJump==0 and distJump==0 (maxDiff=" + maxDiff + ")");
            });
        });

        TestSupport.test("NeuroQuickEvaluator validates without mutating live GRU state and detects NaN/WARN/PASS", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                GruRotationModel model = GruRotationModel.getInstance();
                model.resetToDefaultWeights();

                // Warm live hidden state and verify QuickEvaluator does not mutate it
                model.step(101, 20.0f, 5.0f, 3.0f, 0.2f, 0.0f, 45.0f, 35.0f);
                GruRotationModel.WeightSnapshot liveSnapBefore = model.captureSnapshot();

                List<NeuroDatasetRecorder.Sample> synth = new ArrayList<>();
                for (int i = 0; i < 240; i++) {
                    float errY = (float) Math.sin(i * 0.15) * 28.0f;
                    float errP = (float) Math.cos(i * 0.11) * 14.0f;
                    float stepY = errY * 0.55f;
                    float stepP = errP * 0.48f;
                    synth.add(new NeuroDatasetRecorder.Sample(errY, errP, 3.0f, 0.22f, 0.0f, stepY, stepP, i == 0));
                }

                // Train so model improves over default snapshot
                model.trainFromDataset(synth, 15, 0.02f);
                GruRotationModel.WeightSnapshot trainedSnap = model.captureSnapshot();
                GruRotationModel.WeightSnapshot defSnap = GruRotationModel.createDefaultSnapshot();

                NeuroDatasetRecorder.DatasetReadReport cleanReport = new NeuroDatasetRecorder.DatasetReadReport(
                        synth, synth.size(), synth.size(), 0, 1, 0, 0.75f);

                // Re-prime live state before running evaluator
                model.resetState();
                float[] probeBefore = model.step(55, 14.0f, -6.0f, 3.0f, 0.15f, 0.0f, 45.0f, 35.0f);

                // Re-reset to same state and run evaluator between identical calls
                model.resetState();
                model.step(55, 14.0f, -6.0f, 3.0f, 0.15f, 0.0f, 45.0f, 35.0f);
                NeuroQuickEvaluator.QuickCheckReport passReport = NeuroQuickEvaluator.evaluateAndStore(
                        "synth.csv", cleanReport, trainedSnap, defSnap, false);
                float[] probeAfter = model.step(55, 14.0f, -6.0f, 3.0f, 0.15f, 0.0f, 45.0f, 35.0f);

                model.resetState();
                model.step(55, 14.0f, -6.0f, 3.0f, 0.15f, 0.0f, 45.0f, 35.0f);
                float[] probeControl = model.step(55, 14.0f, -6.0f, 3.0f, 0.15f, 0.0f, 45.0f, 35.0f);

                TestSupport.assertNear(probeControl[0], probeAfter[0], 1e-6, "Live GRU yaw state untouched by evaluator");
                TestSupport.assertNear(probeControl[1], probeAfter[1], 1e-6, "Live GRU pitch state untouched by evaluator");
                TestSupport.assertTrue(Float.isFinite(probeBefore[0]) && Float.isFinite(liveSnapBefore.yawGain), "Valid probe");

                TestSupport.assertTrue(passReport.weightsFinite(), "weightsFinite=true");
                TestSupport.assertEquals(0, passReport.nanCount(), "nanCount=0");
                TestSupport.assertTrue(passReport.deltaRmsePct() < 0.0f,
                        "Trained model improves RMSE vs default: " + passReport.deltaRmsePct());
                TestSupport.assertTrue(passReport.directionAgreementPct() > 80.0f,
                        "Direction agreement high: " + passReport.directionAgreementPct());
                TestSupport.assertTrue(passReport.avgInferenceMicros() >= 0.0f, "Latency measured");
                TestSupport.assertEquals(NeuroQuickEvaluator.Verdict.PASS, passReport.verdict(),
                        "Clean trained dataset passes: " + passReport.hints());

                // Corrupted lines + low pitch coverage -> WARN
                NeuroDatasetRecorder.DatasetReadReport warnInput = new NeuroDatasetRecorder.DatasetReadReport(
                        synth.subList(0, 60), 65, 60, 5, 1, 0, 0.02f);
                NeuroQuickEvaluator.QuickCheckReport warnReport = NeuroQuickEvaluator.evaluate(
                        "warn.csv", warnInput, trainedSnap, defSnap, false);
                TestSupport.assertEquals(NeuroQuickEvaluator.Verdict.WARN, warnReport.verdict(), "Triggers WARN");

                // NaN weight -> FAIL
                GruRotationModel.WeightSnapshot badSnap = trainedSnap.copy();
                badSnap.bOut[0] = Float.NaN;
                NeuroQuickEvaluator.QuickCheckReport failReport = NeuroQuickEvaluator.evaluate(
                        "synth.csv", cleanReport, badSnap, defSnap, false);
                TestSupport.assertFalse(failReport.weightsFinite(), "Detects NaN weight");
                TestSupport.assertEquals(1, failReport.nanCount(), "Counts 1 NaN weight");
                TestSupport.assertEquals(NeuroQuickEvaluator.Verdict.FAIL, failReport.verdict(), "NaN produces FAIL");

                NeuroQuickEvaluator.resetForTests();
                TestSupport.assertNull(NeuroQuickEvaluator.getLastReport(), "resetForTests clears lastReport");
            });
        });

        TestSupport.test("NeuroArenaGuard and NeuroArenaConfig enforce strict Singleplayer defaults", () -> {
            NeuroArenaConfig.resetForTests();
            TestSupport.assertFalse(NeuroArenaGuard.isSingleplayerWorld(null), "null mc blocked");
            TestSupport.assertFalse(NeuroArenaGuard.canLaunchFromClient(null), "null mc cannot launch");
            TestSupport.assertFalse(NeuroArenaGuard.isPrivateIntegratedServer(null), "null server blocked");
            TestSupport.assertFalse(NeuroArenaGuard.isInDedicatedArena(null), "null mc not in arena");
            TestSupport.assertFalse(NeuroArenaConfig.isActiveArenaBot(null), "null entity is not bot");

            TestSupport.assertEquals(NeuroArenaConfig.BotMode.STRAFE, NeuroArenaConfig.BotMode.fromString("strafe"), "strafe");
            TestSupport.assertEquals(NeuroArenaConfig.BotMode.PVP_NORMAL, NeuroArenaConfig.BotMode.fromString("pvp"), "pvp");
            TestSupport.assertEquals(NeuroArenaConfig.BotMode.COMBO, NeuroArenaConfig.BotMode.fromString("combo"), "combo");
            TestSupport.assertEquals(NeuroArenaConfig.BotMode.VERTICAL, NeuroArenaConfig.BotMode.fromString("vertical"), "vertical");

            NeuroArenaConfig.setArenaServerActive(true);
            NeuroArenaConfig.setActiveBot(UUID.randomUUID(), 42);
            TestSupport.assertNotNull(NeuroArenaConfig.getActiveBotUuid(), "UUID stored");
            NeuroArenaConfig.resetForTests();
            TestSupport.assertNull(NeuroArenaConfig.getActiveBotUuid(), "resetForTests clears activeBotUuid");
            TestSupport.assertFalse(NeuroArenaConfig.isArenaServerActive(), "resetForTests clears arenaServerActive");
        });
    }
}
