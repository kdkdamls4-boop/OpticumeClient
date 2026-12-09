package dev.opticumeclient.tests;

import dev.opticumeclient.client.hud.InventoryHud;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.visuals.AmbienceModule;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.Setting;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class VisualPolishRegressionTest {
    private static final String[] SKY_SHADERS = {
            "sky_aurora2", "sky_northern", "sky_sakura", "sky_plasma", "sky_plasma2",
            "sky_night", "sky_summer", "sky_caustic", "sky_thunder"
    };

    private VisualPolishRegressionTest() {
    }

    private static String readShader(String name) {
        String path = "/assets/opticumeclient/shaders/core/ambience/" + name + ".fsh";
        try (InputStream in = VisualPolishRegressionTest.class.getResourceAsStream(path)) {
            TestSupport.assertNotNull(in, "shader resource must exist: " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError("cannot read " + path + ": " + e);
        }
    }

    private static Setting<?> findSetting(Module module, String name) {
        for (Setting<?> s : module.getFlatSettings()) {
            if (s.getName().equalsIgnoreCase(name)) return s;
        }
        return null;
    }

    public static void runAll() {
        TestSupport.test("All 9 sky shaders use stable ray, no sin-hash, no flat basis projection, no horizon seams or blow-out gains", () -> {
            for (String name : SKY_SHADERS) {
                String src = readShader(name);
                TestSupport.assertTrue(src.contains("texCoord * 2.0 - 1.0, 0.5, 1.0"), name + " must reconstruct ray with stable z=0.5");
                TestSupport.assertFalse(src.contains("43758.5453"), name + " must not use sin-based hash");
                TestSupport.assertFalse(src.contains("basisX = normalize(vec3(0.74, 0.18, 0.65))"), name + " must not use flat basis projection");
                TestSupport.assertFalse(src.contains("? 1.0 : mix(0.75"), name + " must not have horizon seam (0.75)");
                TestSupport.assertFalse(src.contains("? 1.0 : mix(0.82"), name + " must not have horizon seam (0.82)");
                TestSupport.assertFalse(src.contains("Intensity * 22.0"), name + " must not blow out with 22x gain");
                TestSupport.assertFalse(src.contains("Intensity * 14.0"), name + " must not blow out with 14x gain");
                TestSupport.assertFalse(src.contains("ParamsIntensity * 10.0"), name + " must not blow out with 10x gain");
            }
        });

        TestSupport.test("AmbienceModule sky resolution: Fast = 0.5x, Balanced/Ultra = full resolution", () -> {
            AmbienceModule module = new AmbienceModule();
            ModeSetting quality = (ModeSetting) findSetting(module, "Shader Quality");
            TestSupport.assertNotNull(quality, "Shader Quality setting exists");
            quality.setMode("Fast");
            TestSupport.assertNear(0.5, module.getSkyResolutionScale(), 1e-6, "Fast half-res");
            quality.setMode("Balanced");
            TestSupport.assertNear(1.0, module.getSkyResolutionScale(), 1e-6, "Balanced full-res");
            quality.setMode("Ultra");
            TestSupport.assertNear(1.0, module.getSkyResolutionScale(), 1e-6, "Ultra full-res");
            quality.setMode("Balanced");
        });

        TestSupport.test("InventoryHud exposes Show Hotbar / Hide Empty / Slot Counter and computes panel dimensions", () -> {
            InventoryHud hud = new InventoryHud();
            BooleanSetting hotbar = (BooleanSetting) findSetting(hud, "Show Hotbar");
            BooleanSetting hideEmpty = (BooleanSetting) findSetting(hud, "Hide Empty");
            BooleanSetting counter = (BooleanSetting) findSetting(hud, "Slot Counter");
            TestSupport.assertNotNull(hotbar, "Show Hotbar exists");
            TestSupport.assertNotNull(hideEmpty, "Hide Empty exists");
            TestSupport.assertNotNull(counter, "Slot Counter exists");
            TestSupport.assertTrue(hotbar.isEnabled(), "Show Hotbar default true");
            TestSupport.assertFalse(hideEmpty.isEnabled(), "Hide Empty default false");
            TestSupport.assertTrue(counter.isEnabled(), "Slot Counter default true");

            float[] three = InventoryHud.computePanelDimensions(false);
            float[] four = InventoryHud.computePanelDimensions(true);
            TestSupport.assertNear(188.0, three[0], 1e-4, "width");
            TestSupport.assertNear(86.0, three[1], 1e-4, "height without hotbar");
            TestSupport.assertNear(188.0, four[0], 1e-4, "width with hotbar");
            TestSupport.assertNear(109.0, four[1], 1e-4, "height with hotbar");
        });

        TestSupport.test("UI rounded rect AA is sub-pixel and circles/glow use float SDF/bilinear paths", () -> {
            try {
                String frag = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/ui_rounded_rect.fsh"));
                TestSupport.assertFalse(frag.contains("max(fwidth(dist), 0.75)"), "AA must not be clamped from below at 0.75px");
                String helper = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/render/Render2DHelper.java"));
                int circle = helper.indexOf("public static void drawCircle(");
                TestSupport.assertTrue(circle >= 0, "drawCircle exists");
                String circleBody = helper.substring(circle, helper.indexOf('}', circle));
                TestSupport.assertTrue(circleBody.contains("drawRoundedRectFloat("), "drawCircle must delegate to drawRoundedRectFloat");
                int glow = helper.indexOf("public static void drawGlow(");
                TestSupport.assertTrue(glow >= 0, "drawGlow exists");
                String glowBody = helper.substring(glow, helper.indexOf("\n    }", glow));
                TestSupport.assertTrue(glowBody.contains("drawCroppedTextureFloat("), "drawGlow must use bilinear float blit");
            } catch (IOException e) {
                throw new AssertionError("cannot read sources: " + e);
            }
        });
    }
}
