package dev.opticumeclient.tests;

import dev.opticumeclient.client.hud.BpsGraphHud;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.Setting;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BpsCounterHudTest {
    private BpsCounterHudTest() {
    }

    private static Setting<?> findSetting(Module module, String name) {
        for (Setting<?> s : module.getFlatSettings()) {
            if (s.getName().equalsIgnoreCase(name)) return s;
        }
        return null;
    }

    public static void runAll() {
        TestSupport.test("BpsGraphHud defaults to Compact 20px capsule while keeping BPSGraph/BPS Graph IDs", () -> {
            BpsGraphHud bps = new BpsGraphHud();
            TestSupport.assertEquals("BPSGraph", bps.getName(), "module ID preserved");
            TestSupport.assertTrue(bps.isCompactStyle(), "defaults to Compact mode");
            TestSupport.assertNear(20.0, bps.getPreferredHeight(), 1e-4, "Compact height is 20px");
            float compactW = BpsGraphHud.computeCompactWidth(16.0f, 12.0f);
            TestSupport.assertTrue(compactW >= 66.0f && compactW <= 86.0f, "Compact width fits 66..86px: " + compactW);

            ModeSetting style = (ModeSetting) findSetting(bps, "Style");
            BooleanSetting smooth = (BooleanSetting) findSetting(bps, "Smooth");
            TestSupport.assertNotNull(style, "Style setting exists");
            TestSupport.assertNotNull(smooth, "Smooth setting exists");
            TestSupport.assertEquals("Compact", style.getMode(), "Style defaults to Compact");
            TestSupport.assertTrue(smooth.isEnabled(), "Smooth defaults to true");

            style.setMode("Graph");
            TestSupport.assertFalse(bps.isCompactStyle(), "switches to Graph mode");
            TestSupport.assertNear(136.0, bps.getPreferredWidth(), 1e-4, "Graph width 136px");
            TestSupport.assertNear(48.0, bps.getPreferredHeight(), 1e-4, "Graph height 48px");

            style.setMode("Compact");
            TestSupport.assertTrue(bps.isCompactStyle(), "switches back to Compact mode");
            TestSupport.assertNear(20.0, bps.getPreferredHeight(), 1e-4, "Compact height restored");

            TestSupport.assertEquals("BPSGraph", HudManager.mapWidgetToModuleName("BPS Graph"), "widget ID mapping preserved");
        });

        TestSupport.test("ArrayListHud and BpsGraphHud have no legacy hardcoded dark backgrounds and use theme scopes", () -> {
            try {
                String arraySrc = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/ArrayListHud.java"));
                TestSupport.assertFalse(arraySrc.contains("0xFF0D0F18"), "ArrayListHud removed hardcoded dark pill color");
                TestSupport.assertFalse(arraySrc.contains("0xFF9CA3AF"), "ArrayListHud removed hardcoded gray suffix");
                TestSupport.assertTrue(arraySrc.contains("HudPanelRenderer.beginWidget(\"ArrayList\")"), "ArrayListHud uses HudPanelRenderer scope");
                TestSupport.assertTrue(arraySrc.contains("ThemeShimmerScope.HUD_ARRAYLIST"), "ArrayListHud uses HUD_ARRAYLIST scope");
                TestSupport.assertTrue(arraySrc.contains("ThemeShimmerScope.HUD_TEXT"), "ArrayListHud uses HUD_TEXT scope");
                TestSupport.assertTrue(arraySrc.contains("SystemTheme.ensureContrastOn"), "ArrayListHud enforces Light WCAG contrast");

                String bpsSrc = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/BpsGraphHud.java"));
                TestSupport.assertFalse(bpsSrc.contains("0x4407090E"), "BpsGraphHud removed hardcoded dark graph container");
                TestSupport.assertTrue(bpsSrc.contains("SystemTheme.subtleContainer()"), "BpsGraphHud uses SystemTheme.subtleContainer()");
                TestSupport.assertTrue(bpsSrc.contains("HudPanelRenderer.beginWidget(\"BPS Graph\")"), "BpsGraphHud uses HudPanelRenderer scope");
            } catch (IOException e) {
                throw new AssertionError("Failed reading HUD source: " + e);
            }
        });
    }
}
