package dev.opticumeclient.tests;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class TargetHudAndSdfRegressionTest {
    private TargetHudAndSdfRegressionTest() {
    }

    private static void assertBalanced(String src, String name) {
        int curly = 0;
        int paren = 0;
        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') curly++;
            else if (c == '}') curly--;
            else if (c == '(') paren++;
            else if (c == ')') paren--;
            TestSupport.assertTrue(curly >= 0 && paren >= 0, name + " unbalanced closing delimiter");
        }
        TestSupport.assertEquals(0, curly, name + " balanced {}");
        TestSupport.assertEquals(0, paren, name + " balanced ()");
    }

    public static void runAll() {
        TestSupport.test("All UI SDF shaders use unified Euclidean AA, smoothstep, and RenderPearl headers", () -> {
            String[] shaders = {
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_rounded_rect.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_liquid_glass.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_rounded_texture.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_corner_arc.fsh"
            };
            try {
                for (String path : shaders) {
                    String src = Files.readString(Path.of(path));
                    TestSupport.assertTrue(src.contains("#version 330"), path + " #version 330");
                    TestSupport.assertTrue(src.contains("GL_ARB_separate_shader_objects"), path + " separate_shader_objects");
                    TestSupport.assertTrue(src.contains("fragColor ="), path + " writes fragColor");
                    TestSupport.assertTrue(src.contains("length(vec2(dFdx("), path + " uses Euclidean gradient AA");
                    TestSupport.assertTrue(src.contains("smoothstep("), path + " uses smoothstep AA");
                    assertBalanced(src, path);
                }

                String rectFrag = Files.readString(Path.of(shaders[0]));
                TestSupport.assertTrue(rectFrag.contains("effThick") && rectFrag.contains("alphaBoost"),
                        "ui_rounded_rect.fsh guards sub-pixel stroke thickness");

                String arcFrag = Files.readString(Path.of(shaders[3]));
                TestSupport.assertTrue(arcFrag.contains("sdArc("), "ui_corner_arc.fsh uses analytical sdArc");
            } catch (IOException e) {
                throw new AssertionError("Failed reading UI SDF shader: " + e);
            }
        });

        TestSupport.test("UI RenderStates expand quads by pad = 1.0f and CornerArcRenderState exposes corner bitmask", () -> {
            try {
                String rectRs = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/render/RoundedRectRenderState.java"));
                String blurRs = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/render/BlurredRectRenderState.java"));
                String texRs = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/render/RoundedTextureRenderState.java"));
                String arcRs = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/render/CornerArcRenderState.java"));

                TestSupport.assertTrue(rectRs.contains("float pad = 1.0f") && rectRs.contains("-pad / w"),
                        "RoundedRectRenderState uses pad = 1.0f and UV recalculation");
                TestSupport.assertTrue(blurRs.contains("float pad = 1.0f") && blurRs.contains("-pad / w"),
                        "BlurredRectRenderState uses pad = 1.0f and UV recalculation");
                TestSupport.assertTrue(texRs.contains("float pad = 1.0f") && texRs.contains("FilterMode filterMode"),
                        "RoundedTextureRenderState uses pad = 1.0f and supports FilterMode");
                TestSupport.assertTrue(arcRs.contains("CORNER_TL") && arcRs.contains("CORNER_BR") && arcRs.contains("PAD = 1.0f"),
                        "CornerArcRenderState exposes corner bitmask and PAD = 1.0f");
            } catch (IOException e) {
                throw new AssertionError("Failed reading RenderState sources: " + e);
            }
        });

        TestSupport.test("TargetHudModule uses float SDF primitives, rounded NEAREST head, and theme-aware colors", () -> {
            try {
                String th = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/modules/visuals/TargetHudModule.java"));
                TestSupport.assertFalse(th.contains("drawRoundedRect("), "no legacy integer drawRoundedRect in TargetHudModule");
                TestSupport.assertFalse(th.contains("drawRoundedOutline("), "no legacy integer drawRoundedOutline in TargetHudModule");
                TestSupport.assertFalse(th.contains("drawGradientRoundedRect("), "no legacy drawGradientRoundedRect in TargetHudModule");
                TestSupport.assertFalse(th.contains("drawPlayerHead("), "no square drawPlayerHead in TargetHudModule");
                TestSupport.assertFalse(th.contains("drawTexture("), "no integer drawTexture in TargetHudModule");
                TestSupport.assertTrue(th.contains("drawRoundedPlayerHeadFloat("), "uses float rounded player head");
                TestSupport.assertTrue(th.contains("HudPanelRenderer.hudTextColor("), "uses HudPanelRenderer.hudTextColor");
                TestSupport.assertTrue(th.contains("SystemTheme.subtleContainer()"), "uses SystemTheme.subtleContainer");

                int thIdx = th.indexOf("private void renderThunderHackStyle");
                int nextIdx = th.indexOf("private void renderTargetAvatar", thIdx);
                String thunderBody = th.substring(thIdx, nextIdx);
                TestSupport.assertFalse(thunderBody.contains("drawRoundedOutlineFloat"),
                        "duplicate outline removed from renderThunderHackStyle");
            } catch (IOException e) {
                throw new AssertionError("Failed reading TargetHudModule: " + e);
            }
        });

        TestSupport.test("ClickGuiWindowController uses drawRoundedCornerArcs for Opticume corners and resize grip", () -> {
            try {
                String ctrl = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/gui/ClickGuiWindowController.java"));
                TestSupport.assertFalse(ctrl.contains("drawCornerBrackets("), "replaced legacy drawCornerBrackets");
                TestSupport.assertTrue(ctrl.contains("drawRoundedCornerArcs("), "uses drawRoundedCornerArcs");
                TestSupport.assertTrue(ctrl.contains("ThemeShimmerScope.GUI_BORDERS"), "uses GUI_BORDERS shimmer scope");
                TestSupport.assertTrue(ctrl.contains("CornerArcRenderState.CORNER_BR"), "uses CORNER_BR resize grip");
            } catch (IOException e) {
                throw new AssertionError("Failed reading ClickGuiWindowController: " + e);
            }
        });

        TestSupport.test("HUD widgets use HudPanelRenderer theme text colors instead of hardcoded dark/white literals", () -> {
            try {
                String panel = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/HudPanelRenderer.java"));
                TestSupport.assertTrue(panel.contains("getCurrentTheme().getTextColor()"),
                        "HudPanelRenderer.hudTextColor reads theme text color");
                TestSupport.assertTrue(panel.contains("getCurrentTheme().getMutedTextColor()"),
                        "HudPanelRenderer.hudMutedColor reads theme muted color");

                String wm = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/WatermarkHud.java"));
                TestSupport.assertFalse(wm.contains("0xFFD0D4DC") || wm.contains("0xFF6B7080") || wm.contains("0xFF282A30"),
                        "WatermarkHud Relic hardcoded colors removed");

                String binds = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/BindsHud.java"));
                TestSupport.assertFalse(binds.contains("0xFF9CA3AF"), "BindsHud hardcoded muted gray removed");

                String pot = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/PotionHud.java"));
                TestSupport.assertFalse(pot.contains("0xFFE5E7EB"), "PotionHud hardcoded duration text color removed");

                String ab = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/AutoBuyReportHud.java"));
                TestSupport.assertFalse(ab.contains("0xFFC8CDD7") || ab.contains("0xFFF2F5FF"),
                        "AutoBuyReportHud hardcoded label/value colors removed");

                String mp = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/hud/MediaPlayerHud.java"));
                TestSupport.assertFalse(mp.contains("0xAA8E97AB"), "MediaPlayerHud hardcoded lyric gray removed");
            } catch (IOException e) {
                throw new AssertionError("Failed reading HUD sources: " + e);
            }
        });
    }
}
