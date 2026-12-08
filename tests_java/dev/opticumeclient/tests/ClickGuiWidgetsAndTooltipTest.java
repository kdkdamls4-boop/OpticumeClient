package dev.opticumeclient.tests;

import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.gui.ClickGuiTooltipRenderer;
import dev.opticumeclient.client.setting.NumberSetting;

import java.nio.file.Path;
import java.util.List;

public final class ClickGuiWidgetsAndTooltipTest {
    private ClickGuiWidgetsAndTooltipTest() {
    }

    public static void runAll() {
        TestSupport.test("ClickGuiTooltipRenderer.wrapLines splits unbroken long words within maxTextW", () -> {
            ClickGuiTooltipRenderer.TextWidthMeasurer fixedWidth = s -> s.length() * 6.0f; // 6px per char

            String longToken = "SupercalifragilisticexpialidociousWithoutSpaces1234567890";
            float maxW = 60.0f; // max 10 chars per line
            List<String> lines = ClickGuiTooltipRenderer.wrapLines(longToken, maxW, fixedWidth);
            TestSupport.assertTrue(lines.size() > 1, "long unbroken word wrapped across multiple lines");

            StringBuilder reconstructed = new StringBuilder();
            for (String line : lines) {
                TestSupport.assertTrue(fixedWidth.measure(line) <= maxW + 0.01f,
                        "wrapped line fits maxW (" + line + ")");
                reconstructed.append(line);
            }
            TestSupport.assertEquals(longToken, reconstructed.toString(), "all characters preserved after split");

            // Multiline + mixed normal and long words
            List<String> multi = ClickGuiTooltipRenderer.wrapLines("Hello\nABCDEFGHIJKLMNOPQ world", 48.0f, fixedWidth);
            TestSupport.assertEquals("Hello", multi.get(0), "newline splits first line");
            for (String line : multi) {
                TestSupport.assertTrue(fixedWidth.measure(line) <= 48.0f + 0.01f, "mixed line fits maxW");
            }
            TestSupport.assertTrue(multi.get(multi.size() - 1).contains("world"), "trailing word kept");

            // Empty/null handling
            TestSupport.assertEquals(List.of(""), ClickGuiTooltipRenderer.wrapLines(null, 100.0f, fixedWidth), "null -> single empty line");
            TestSupport.assertEquals(List.of(""), ClickGuiTooltipRenderer.wrapLines("", 100.0f, fixedWidth), "empty -> single empty line");
        });

        TestSupport.test("NumberSetting.getFormattedValue caches identical strings and invalidates on setValue/reset", () -> {
            NumberSetting intSetting = new NumberSetting("FOV", "desc", 90.0, 15.0, 180.0, 5.0);
            String f1 = intSetting.getFormattedValue();
            String f2 = intSetting.getFormattedValue();
            TestSupport.assertEquals("90", f1, "integer step formats without decimal");
            TestSupport.assertTrue(f1 == f2, "repeated getFormattedValue returns exact cached String instance");

            intSetting.setValueClamped(123.0);
            String f3 = intSetting.getFormattedValue();
            TestSupport.assertEquals("125", f3, "stepped value formats to 125");
            TestSupport.assertTrue(f3 == intSetting.getFormattedValue(), "new value is cached");

            // Direct reset() mutates value in Setting<T> — must invalidate NumberSetting cache!
            intSetting.reset();
            TestSupport.assertEquals("90", intSetting.getFormattedValue(), "reset() invalidates cache back to default");

            NumberSetting decSetting = new NumberSetting("Cooldown", "desc", 0.90, 0.50, 1.00, 0.02);
            TestSupport.assertEquals("0.90", decSetting.getFormattedValue(), "2-decimal formatting with Locale.ROOT");

            NumberSetting fineSetting = new NumberSetting("Fog Density", "desc", 0.012, 0.001, 0.060, 0.001);
            TestSupport.assertEquals("0.012", fineSetting.getFormattedValue(), "3-decimal formatting for step < 0.01");

            // -0.0 normalization
            NumberSetting zeroSetting = new NumberSetting("Offset", "desc", 0.0, -5.0, 5.0, 0.5);
            zeroSetting.setValue(-0.0);
            TestSupport.assertEquals("0.00", zeroSetting.getFormattedValue(), "-0.0 normalized to 0.00");

            // Custom displayFormat
            zeroSetting.setDisplayFormat("%.1f%%");
            zeroSetting.setValue(2.5);
            TestSupport.assertEquals("2.5%", zeroSetting.getFormattedValue(), "custom displayFormat applied");
        });

        TestSupport.test("NumberSetting guards NaN/Infinity, out-of-range steps, and non-finite formatting", () -> {
            NumberSetting fov = new NumberSetting("FOV", "desc", 90.0, 15.0, 180.0, 5.0);
            fov.setValueClamped(Double.NaN);
            TestSupport.assertNear(90.0, fov.getValue(), 1e-9, "NaN clamp keeps previous valid value");

            fov.setValueClamped(Double.POSITIVE_INFINITY);
            TestSupport.assertNear(180.0, fov.getValue(), 1e-9, "+Infinity clamps to max");

            fov.setValueClamped(Double.NEGATIVE_INFINITY);
            TestSupport.assertNear(15.0, fov.getValue(), 1e-9, "-Infinity clamps to min");

            // Non-divisible step near max stays strictly inside [min, max]
            NumberSetting odd = new NumberSetting("Odd", "desc", 5.0, 1.0, 10.0, 4.0);
            odd.setValueClamped(9.9);
            TestSupport.assertTrue(odd.getValue() >= 1.0 && odd.getValue() <= 10.0,
                    "stepped value re-clamped within [min, max]");

            // Non-finite formatting when step >= 1.0 (must not return "0" or Long.MAX_VALUE)
            fov.setValue(Double.NaN);
            TestSupport.assertEquals("NaN", fov.getFormattedValue(), "NaN formats as NaN for step >= 1");
            fov.setValue(Double.POSITIVE_INFINITY);
            TestSupport.assertEquals("Infinity", fov.getFormattedValue(), "+Infinity formats as Infinity for step >= 1");
            fov.setValue(Double.NEGATIVE_INFINITY);
            TestSupport.assertEquals("-Infinity", fov.getFormattedValue(), "-Infinity formats as -Infinity for step >= 1");
        });

        TestSupport.test("NeuroDatasetRecorder.resetForTests isolates neuro directory across temp gameDirs", () -> {
            final Path[] dirA = new Path[1];
            TestSupport.withTempGameDir(gameDirA -> {
                NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
                dirA[0] = rec.getNeuroDirectory().toPath().toAbsolutePath().normalize();
                TestSupport.assertTrue(dirA[0].startsWith(gameDirA.toAbsolutePath().normalize()),
                        "neuro directory placed inside temp gameDir A");
                TestSupport.assertTrue(rec.createDataset("run_a"), "created dataset in gameDir A");
                TestSupport.assertTrue(rec.listDatasets().contains("run_a.csv"), "dataset listed in gameDir A");
            });

            TestSupport.withTempGameDir(gameDirB -> {
                NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
                Path dirB = rec.getNeuroDirectory().toPath().toAbsolutePath().normalize();
                TestSupport.assertTrue(dirB.startsWith(gameDirB.toAbsolutePath().normalize()),
                        "neuro directory switches to temp gameDir B");
                TestSupport.assertFalse(dirA[0].equals(dirB), "directories A and B are distinct");
                TestSupport.assertFalse(rec.listDatasets().contains("run_a.csv"),
                        "datasets from gameDir A do not leak into gameDir B");
            });
        });
    }
}
