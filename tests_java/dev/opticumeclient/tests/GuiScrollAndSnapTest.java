package dev.opticumeclient.tests;

import dev.opticumeclient.client.gui.SmoothScrollUtil;
import dev.opticumeclient.client.hud.HudEditorOverlay;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.hud.HudSnapEngine;

import java.util.ArrayList;
import java.util.List;

public final class GuiScrollAndSnapTest {
    private GuiScrollAndSnapTest() {
    }

    public static void runAll() {
        TestSupport.test("SmoothScrollUtil converges, clamps on shrink, and is dt-consistent", () -> {
            float s = 0.0f;
            float target = 180.0f;
            float max = 300.0f;
            for (int i = 0; i < 60; i++) {
                s = SmoothScrollUtil.step(s, target, max, 0.016f);
                TestSupport.assertTrue(s >= 0.0f && s <= max, "scroll stays in [0, max]");
            }
            TestSupport.assertNear(target, s, 0.05, "smooth scroll converges to target");

            // Shrink maxScroll (e.g. item removed or search narrowed) -> clamps immediately
            float shrunkTarget = SmoothScrollUtil.clampTarget(target, 60.0f);
            float shrunkScroll = SmoothScrollUtil.step(s, shrunkTarget, 60.0f, 0.016f);
            TestSupport.assertNear(60.0, shrunkTarget, 1e-5, "target clamped to new maxScroll");
            TestSupport.assertNear(60.0, shrunkScroll, 1e-5, "scroll clamped to new maxScroll");
            TestSupport.assertNear(0.0, SmoothScrollUtil.step(120.0f, 120.0f, 0.0f, 0.016f), 1e-6, "zero maxScroll resets to 0");

            // Sub-stepping dt invariance (10 * 0.01s vs 1 * 0.1s)
            float singleStep = SmoothScrollUtil.step(0.0f, 100.0f, 200.0f, 0.1f);
            float tenSteps = 0.0f;
            for (int i = 0; i < 10; i++) {
                tenSteps = SmoothScrollUtil.step(tenSteps, 100.0f, 200.0f, 0.01f);
            }
            TestSupport.assertNear(singleStep, tenSteps, 1e-3, "exponential smooth scroll is dt-invariant");

            // NaN / negative dt safety
            TestSupport.assertNear(40.0, SmoothScrollUtil.step(40.0f, 100.0f, 200.0f, -0.1f), 1e-6, "negative dt preserves current");
            TestSupport.assertNear(40.0, SmoothScrollUtil.step(40.0f, 100.0f, 200.0f, Float.NaN), 1e-6, "NaN dt preserves current");
        });

        TestSupport.test("HudSnapEngine snaps to screen margins, 8px neighbor gap, and picks closest target", () -> {
            // 1. Screen margin & center snap
            HudSnapEngine.RectBounds leftNear = new HudSnapEngine.RectBounds("Watermark", 9.0f, 8.0f, 80.0f, 20.0f);
            HudSnapEngine.SnapOutcome marginOut = HudSnapEngine.computeSnap(leftNear, List.of(), 960.0f, 540.0f);
            TestSupport.assertTrue(marginOut.xSnapped() && marginOut.ySnapped(), "snaps to screen margins");
            TestSupport.assertNear(6.0, marginOut.x(), 1e-4, "snaps X to 6px margin");
            TestSupport.assertNear(6.0, marginOut.y(), 1e-4, "snaps Y to 6px margin");

            // 2. Neighbor 8px gap snap (horizontal left-to-right & vertical top-to-bottom)
            HudSnapEngine.RectBounds anchor = new HudSnapEngine.RectBounds("Anchor", 100.0f, 100.0f, 60.0f, 30.0f);
            // Right edge of anchor = 160 -> 8px gap = 168. Target at 166 (within 5.5px)
            // Bottom edge of anchor = 130 -> 8px gap = 138. Target at 136 (within 5.5px)
            HudSnapEngine.RectBounds dragged = new HudSnapEngine.RectBounds("Dragged", 166.0f, 136.0f, 50.0f, 24.0f);
            HudSnapEngine.SnapOutcome gapOut = HudSnapEngine.computeSnap(dragged, List.of(anchor), 960.0f, 540.0f);
            TestSupport.assertTrue(gapOut.xSnapped() && gapOut.ySnapped(), "snaps to 8px neighbor gap");
            TestSupport.assertNear(168.0, gapOut.x(), 1e-4, "X snapped with exact 8px gap");
            TestSupport.assertNear(138.0, gapOut.y(), 1e-4, "Y snapped with exact 8px gap");
            TestSupport.assertEquals(2, gapOut.matchedGuides().size(), "emits vertical + horizontal snap guides");
            HudSnapEngine.SnapGuide vGuide = gapOut.matchedGuides().stream().filter(HudSnapEngine.SnapGuide::vertical).findFirst().orElse(null);
            HudSnapEngine.SnapGuide hGuide = gapOut.matchedGuides().stream().filter(g -> !g.vertical()).findFirst().orElse(null);
            TestSupport.assertNotNull(vGuide, "vertical guide present");
            TestSupport.assertNotNull(hGuide, "horizontal guide present");
            TestSupport.assertNear(164.0, vGuide.coord(), 1e-4, "vertical guide centered in 8px gap (160 + 4)");
            TestSupport.assertNear(134.0, hGuide.coord(), 1e-4, "horizontal guide centered in 8px gap (130 + 4)");

            // 3. Best distance wins over earlier neighbor
            HudSnapEngine.RectBounds farNeighbor = new HudSnapEngine.RectBounds("Far", 200.0f, 200.0f, 40.0f, 20.0f);
            HudSnapEngine.RectBounds closeNeighbor = new HudSnapEngine.RectBounds("Close", 204.0f, 204.5f, 40.0f, 20.0f);
            HudSnapEngine.RectBounds probe = new HudSnapEngine.RectBounds("Probe", 203.5f, 204.0f, 40.0f, 20.0f);
            HudSnapEngine.SnapOutcome bestOut = HudSnapEngine.computeSnap(probe, List.of(farNeighbor, closeNeighbor), 960.0f, 540.0f);
            TestSupport.assertNear(204.0, bestOut.x(), 1e-4, "closest X alignment wins (204.0 vs 200.0)");
            TestSupport.assertNear(204.5, bestOut.y(), 1e-4, "closest Y alignment wins (204.5 vs 200.0)");
        });

        TestSupport.test("HudSnapEngine.GuideState smoothly fades in, sustains, and fades out to removal", () -> {
            List<HudSnapEngine.GuideState> states = new ArrayList<>();
            HudSnapEngine.SnapGuide g = new HudSnapEngine.SnapGuide(480.0f, 0.0f, 480.0f, 540.0f, true, 480.0f);

            // Fade in
            for (int i = 0; i < 15; i++) {
                HudSnapEngine.updateGuideStates(states, List.of(g), 0.016f);
            }
            TestSupport.assertEquals(1, states.size(), "one active guide state");
            TestSupport.assertTrue(states.get(0).isActive(), "guide marked active");
            TestSupport.assertTrue(states.get(0).getAlpha() > 0.90f, "guide alpha faded in near 1.0");

            // Deactivate -> partial fade out (still visible)
            HudSnapEngine.updateGuideStates(states, List.of(), 0.05f);
            TestSupport.assertEquals(1, states.size(), "guide remains visible during fade-out");
            TestSupport.assertFalse(states.get(0).isActive(), "guide marked inactive");
            TestSupport.assertTrue(states.get(0).getAlpha() > 0.10f && states.get(0).getAlpha() < 0.90f, "alpha decaying smoothly");

            // Complete fade out -> removed
            for (int i = 0; i < 60; i++) {
                HudSnapEngine.updateGuideStates(states, List.of(), 0.05f);
            }
            TestSupport.assertEquals(0, states.size(), "fully faded guide removed cleanly");
        });

        TestSupport.test("HudEditorOverlay bounds respect topSafeY=42, screen clamp, hit-test, and slider scale", () -> {
            // Widget near top in hudEditorMode: above doesn't fit cleanly above topSafeY=42, prefers below or clamps >= 42
            HudEditorOverlay.OverlayBounds topHud = HudEditorOverlay.computeOverlayBounds(
                    10.0f, 8.0f, 100.0f, 14.0f,
                    HudEditorOverlay.OVERLAY_W, HudEditorOverlay.BASE_OVERLAY_H,
                    960.0f, 540.0f, HudEditorOverlay.TOP_SAFE_Y_HUD_EDITOR
            );
            TestSupport.assertTrue(topHud.y() >= HudEditorOverlay.TOP_SAFE_Y_HUD_EDITOR, "respects topSafeY=42");
            TestSupport.assertTrue(topHud.y() >= 28.0f, "placed below top widget");

            // Widget near bottom-right corner: flips above and clamps inside screen
            HudEditorOverlay.OverlayBounds br = HudEditorOverlay.computeOverlayBounds(
                    900.0f, 500.0f, 50.0f, 30.0f,
                    HudEditorOverlay.OVERLAY_W, HudEditorOverlay.BASE_OVERLAY_H,
                    960.0f, 540.0f, HudEditorOverlay.TOP_SAFE_Y_HUD_EDITOR
            );
            TestSupport.assertTrue(br.x() + br.w() <= 960.0f - 6.0f + 0.01f, "clamped inside right edge");
            TestSupport.assertTrue(br.y() < 500.0f && br.y() >= HudEditorOverlay.TOP_SAFE_Y_HUD_EDITOR, "placed above bottom widget");

            // Hit-testing
            TestSupport.assertTrue(HudEditorOverlay.isPointInBounds(br.x() + 10.0, br.y() + 10.0, br), "point inside bounds");
            TestSupport.assertFalse(HudEditorOverlay.isPointInBounds(br.x() - 1.0, br.y() + 10.0, br), "point outside left");

            // Slider scale calculation & clamping [0.55, 1.65]
            TestSupport.assertNear(0.55, HudEditorOverlay.computeSliderScale(5.0, 10.0f, 100.0f), 1e-4, "left clamps to 0.55");
            TestSupport.assertNear(1.10, HudEditorOverlay.computeSliderScale(60.0, 10.0f, 100.0f), 1e-4, "midpoint maps to 1.10");
            TestSupport.assertNear(1.65, HudEditorOverlay.computeSliderScale(200.0, 10.0f, 100.0f), 1e-4, "right clamps to 1.65");
            TestSupport.assertTrue(HudEditorOverlay.computeOverlayHeight("Watermark") > HudEditorOverlay.computeOverlayHeight("ArrayList"),
                    "Watermark includes extra quick-align row");

            // NaN guard on slider scale
            TestSupport.assertNear(1.0, HudEditorOverlay.computeSliderScale(Double.NaN, 10.0f, 100.0f), 1e-6,
                    "NaN mouseX returns default 1.0 scale");
            TestSupport.assertNear(1.0, HudEditorOverlay.computeSliderScale(50.0, Float.NaN, 100.0f), 1e-6,
                    "NaN sliderX returns default 1.0 scale");
            TestSupport.assertNear(1.0, HudEditorOverlay.computeSliderScale(50.0, 10.0f, Float.NaN), 1e-6,
                    "NaN sliderW returns default 1.0 scale");

            // Animated isPointInside consistency with toLocalX/toLocalY (openAnim=0 -> scale=0.92, slideY=-5)
            HudEditorOverlay overlay = new HudEditorOverlay();
            TestSupport.assertFalse(overlay.isPointInside(83.0, 60.0), "closed overlay reports false");
            overlay.open(new HudManager.DraggableWidget("Watermark", 10.0f, 10.0f, 80.0f, 20.0f, () -> true));
            TestSupport.assertTrue(overlay.isPointInside(83.0, 60.0), "center inside opening animation bounds");
            TestSupport.assertFalse(overlay.isPointInside(83.0, 120.0),
                    "bottom edge outside scaled/slid overlay matches handleMousePress local coords");
        });

        TestSupport.test("HudManager.mapWidgetToModuleName maps widget aliases case-insensitively", () -> {
            TestSupport.assertEquals("BetterTab", HudManager.mapWidgetToModuleName("TabList"), "TabList -> BetterTab");
            TestSupport.assertEquals("BetterTab", HudManager.mapWidgetToModuleName("tablist"), "tablist -> BetterTab");
            TestSupport.assertEquals("BPSGraph", HudManager.mapWidgetToModuleName("BPS Graph"), "BPS Graph -> BPSGraph");
            TestSupport.assertEquals("BPSGraph", HudManager.mapWidgetToModuleName("bps graph"), "bps graph -> BPSGraph");
            TestSupport.assertEquals("Radar", HudManager.mapWidgetToModuleName("2D Radar"), "2D Radar -> Radar");
            TestSupport.assertEquals("Radar", HudManager.mapWidgetToModuleName("2d radar"), "2d radar -> Radar");
            TestSupport.assertEquals("Watermark", HudManager.mapWidgetToModuleName("Watermark"), "unmapped preserved");
            TestSupport.assertEquals("", HudManager.mapWidgetToModuleName(null), "null -> empty string");
        });
    }
}
