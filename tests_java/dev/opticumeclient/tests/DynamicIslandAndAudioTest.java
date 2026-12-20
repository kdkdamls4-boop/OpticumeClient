package dev.opticumeclient.tests;

import dev.opticumeclient.client.hud.DynamicIslandHud;
import dev.opticumeclient.client.hud.HudEditorOverlay;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.hud.WatermarkHud;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.services.media.AudioSpectrumBridge;
import dev.opticumeclient.client.services.media.CoverArtManager;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;

/**
 * Unit tests for unified DynamicIsland, Watermark auto-shift/toggles, and WASAPI audio spectrum helpers.
 */
public final class DynamicIslandAndAudioTest {
    private DynamicIslandAndAudioTest() {
    }

    public static void runAll() {
        TestSupport.test("AudioSpectrumBridge.parseBandsLine parses, clamps, and rejects malformed lines", () -> {
            float[] out = new float[4];
            TestSupport.assertTrue(AudioSpectrumBridge.parseBandsLine("B:0.25,0.50,0.75,1.25", out), "valid line parsed");
            TestSupport.assertNear(0.25f, out[0], 1e-4, "band 0");
            TestSupport.assertNear(0.50f, out[1], 1e-4, "band 1");
            TestSupport.assertNear(0.75f, out[2], 1e-4, "band 2");
            TestSupport.assertNear(1.00f, out[3], 1e-4, "band 3 clamped to 1.0");

            TestSupport.assertTrue(AudioSpectrumBridge.parseBandsLine("B:-0.5,0.1,0.2,0.3", out), "negative clamped");
            TestSupport.assertNear(0.0f, out[0], 1e-4, "band 0 clamped to 0.0");

            TestSupport.assertFalse(AudioSpectrumBridge.parseBandsLine("bad", out), "missing prefix rejected");
            TestSupport.assertFalse(AudioSpectrumBridge.parseBandsLine("B:0.1,0.2", out), "too few values rejected");
            TestSupport.assertFalse(AudioSpectrumBridge.parseBandsLine("B:NaN,0.1,0.2,0.3", out), "NaN rejected");
            TestSupport.assertFalse(AudioSpectrumBridge.parseBandsLine(null, out), "null rejected");
        });

        TestSupport.test("AudioSpectrumBridge.computeGoertzelBands distinguishes bass, treble, and silence", () -> {
            int sr = 48_000;
            int n = 512;
            float[] bass = new float[n];
            float[] treble = new float[n];
            float[] silence = new float[n];
            for (int i = 0; i < n; i++) {
                bass[i] = (float) Math.sin(2.0 * Math.PI * 85.0 * i / sr);
                treble[i] = (float) Math.sin(2.0 * Math.PI * 4200.0 * i / sr);
            }
            float[] outBass = new float[4];
            float[] outTreble = new float[4];
            float[] outSil = new float[4];
            AudioSpectrumBridge.computeGoertzelBands(bass, n, sr, outBass);
            AudioSpectrumBridge.computeGoertzelBands(treble, n, sr, outTreble);
            AudioSpectrumBridge.computeGoertzelBands(silence, n, sr, outSil);

            TestSupport.assertTrue(outBass[0] > outBass[3] && outBass[0] > 0.5f,
                    "85 Hz sine wave dominates bass band (got " + outBass[0] + " vs " + outBass[3] + ")");
            TestSupport.assertTrue(outTreble[3] > outTreble[0] && outTreble[3] > 0.5f,
                    "4200 Hz sine wave dominates treble band (got " + outTreble[3] + " vs " + outTreble[0] + ")");
            TestSupport.assertNear(0.0f, outSil[0] + outSil[1] + outSil[2] + outSil[3], 1e-5,
                    "silence produces zero energy");
        });

        TestSupport.test("WatermarkHud.computeOverlapShift shifts cleanly away from DynamicIsland", () -> {
            try {
                Method m = WatermarkHud.class.getDeclaredMethod("computeOverlapShift",
                        float.class, float.class, float.class,
                        float.class, float.class, float.class, float.class);
                m.setAccessible(true);

                float overlap = (float) m.invoke(null, 400f, 160f, 20f, 390f, 8f, 180f, 22f);
                TestSupport.assertNear(15.0f, overlap, 1e-4, "overlapping island pushes down to islY+islH+5");

                float expanded = (float) m.invoke(null, 400f, 160f, 20f, 390f, 8f, 240f, 30f);
                TestSupport.assertTrue(expanded > overlap, "expanded island increases shift");

                float apartX = (float) m.invoke(null, 100f, 120f, 20f, 390f, 8f, 180f, 22f);
                TestSupport.assertNear(0.0f, apartX, 1e-4, "horizontally separated returns 0");

                float farBelow = (float) m.invoke(null, 400f, 160f, 80f, 390f, 8f, 180f, 22f);
                TestSupport.assertNear(0.0f, farBelow, 1e-4, "far below island returns 0");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Failed to invoke computeOverlapShift: " + e.getMessage(), e);
            }
        });

        TestSupport.test("DynamicIslandHud & WatermarkHud register unified settings and bounds guard", () -> {
            DynamicIslandHud island = ModuleManager.getInstance().getModule(DynamicIslandHud.class);
            WatermarkHud wm = ModuleManager.getInstance().getModule(WatermarkHud.class);
            TestSupport.assertNotNull(island, "DynamicIslandHud registered");
            TestSupport.assertNotNull(wm, "WatermarkHud registered");

            TestSupport.assertTrue(hasSetting(island, "Show Logo"), "DynamicIsland has Show Logo");
            TestSupport.assertTrue(hasSetting(island, "Show Visualizer"), "DynamicIsland has Show Visualizer");
            TestSupport.assertTrue(hasSetting(island, "Visualizer Style"), "DynamicIsland has Visualizer Style");
            TestSupport.assertTrue(hasSetting(island, "Audio Reactive"), "DynamicIsland has Audio Reactive");
            TestSupport.assertTrue(hasSetting(island, "Separator"), "DynamicIsland has Separator");
            TestSupport.assertTrue(hasSetting(island, "Show User"), "DynamicIsland has Show User");
            TestSupport.assertTrue(hasSetting(island, "Show Server"), "DynamicIsland has Show Server");
            TestSupport.assertTrue(hasSetting(island, "Show FPS"), "DynamicIsland has Show FPS");
            TestSupport.assertTrue(hasSetting(island, "Show Ping"), "DynamicIsland has Show Ping");

            TestSupport.assertTrue(hasSetting(wm, "Avoid Island"), "Watermark has Avoid Island");
            TestSupport.assertTrue(hasSetting(wm, "Show User"), "Watermark has Show User");
            TestSupport.assertTrue(hasSetting(wm, "Show FPS"), "Watermark has Show FPS");
            TestSupport.assertTrue(hasSetting(wm, "Show Ping"), "Watermark has Show Ping");
            TestSupport.assertTrue(hasSetting(wm, "Show Time"), "Watermark has Show Time");
            TestSupport.assertTrue(hasSetting(wm, "Show Server"), "Watermark has Show Server");

            boolean prev = island.isEnabled();
            try {
                island.setEnabled(false);
                float[] buf = new float[4];
                TestSupport.assertFalse(DynamicIslandHud.getCurrentBounds(buf), "getCurrentBounds false when disabled");
            } finally {
                island.setEnabled(prev);
            }
        });

        TestSupport.test("DynamicIslandHud.computeCompactWidth shrinks dynamically when stats are disabled", () -> {
            float fullW = DynamicIslandHud.computeCompactWidth(false, true, true, 14.0f, 3, 120.0f, 24.0f);
            float tinyW = DynamicIslandHud.computeCompactWidth(false, true, true, 14.0f, 0, 0.0f, 0.0f);
            TestSupport.assertTrue(tinyW < 70.0f, "logo+viz only island shrinks below 70px (got " + tinyW + ")");
            TestSupport.assertTrue(fullW > tinyW + 80.0f, "full island expands significantly wider than minimal island");
        });

        TestSupport.test("CoverArtManager.roundImageCorners produces transparent corners and opaque center", () -> {
            BufferedImage src = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = src.createGraphics();
            g.setColor(Color.MAGENTA);
            g.fillRect(0, 0, 64, 64);
            g.dispose();

            BufferedImage rounded = CoverArtManager.roundImageCorners(src, 0.18f);
            int cornerAlpha = (rounded.getRGB(0, 0) >>> 24) & 0xFF;
            int centerAlpha = (rounded.getRGB(32, 32) >>> 24) & 0xFF;
            TestSupport.assertEquals(0, cornerAlpha, "top-left corner is fully transparent");
            TestSupport.assertEquals(255, centerAlpha, "center pixel stays fully opaque");
        });

        TestSupport.test("HudManager.computeHudAnimTransform covers all 6 HUD entrance styles", () -> {
            float[] out = new float[4];
            String[] styles = {"Scale Pop", "Bounce", "Slide Up", "Slide Down", "Fade", "Off"};
            for (String s : styles) {
                HudManager.computeHudAnimTransform(s, 1.0f, out);
                TestSupport.assertNear(1.0f, out[0], 1e-3, s + " p=1 scale=1");
                TestSupport.assertNear(0.0f, out[1], 1e-3, s + " p=1 dx=0");
                TestSupport.assertNear(0.0f, out[2], 1e-3, s + " p=1 dy=0");
                TestSupport.assertNear(1.0f, out[3], 1e-3, s + " p=1 alpha=1");
            }
            HudManager.computeHudAnimTransform("Slide Up", 0.0f, out);
            TestSupport.assertTrue(out[2] > 10.0f, "Slide Up starts below target");
            HudManager.computeHudAnimTransform("Slide Down", 0.0f, out);
            TestSupport.assertTrue(out[2] < -10.0f, "Slide Down starts above target");
        });

        TestSupport.test("HudEditorOverlay.computeFullOverlayHeight expands for settings and clamps to viewport", () -> {
            float base = HudEditorOverlay.computeOverlayHeight("DynamicIsland");
            float withSettings = HudEditorOverlay.computeFullOverlayHeight("DynamicIsland", 6, 540.0f);
            float clamped = HudEditorOverlay.computeFullOverlayHeight("DynamicIsland", 20, 260.0f);
            TestSupport.assertTrue(withSettings > base + 80.0f, "overlay grows for module settings");
            TestSupport.assertTrue(clamped <= 236.0f + 1e-3, "overlay clamps safely inside short viewport");
        });
    }

    private static boolean hasSetting(dev.opticumeclient.client.modules.Module m, String name) {
        return m.getSettings().stream().anyMatch(s -> s.getName().equals(name));
    }
}
