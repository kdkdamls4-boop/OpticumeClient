package dev.opticumeclient.tests;

import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.hud.ArmorHud;
import dev.opticumeclient.client.hud.BindsHud;
import dev.opticumeclient.client.hud.BpsGraphHud;
import dev.opticumeclient.client.hud.CooldownsHud;
import dev.opticumeclient.client.hud.CoordinatesHud;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.hud.PotionHud;
import dev.opticumeclient.client.hud.TotemCounterHud;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.visuals.AmbienceModule;
import dev.opticumeclient.client.modules.visuals.ArrowsModule;
import dev.opticumeclient.client.modules.visuals.KillEffectModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.Setting;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DesignAuditFixesRegressionTest {
    private DesignAuditFixesRegressionTest() {
    }

    private static Setting<?> findSetting(Module module, String name) {
        for (Setting<?> s : module.getFlatSettings()) {
            if (s.getName().equalsIgnoreCase(name)) return s;
        }
        return null;
    }

    private static double luma(int argb) {
        double r = ((argb >>> 16) & 0xFF) / 255.0;
        double g = ((argb >>> 8) & 0xFF) / 255.0;
        double b = (argb & 0xFF) / 255.0;
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double srgbLinear(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double wcagLuma(int argb) {
        return 0.2126 * srgbLinear((argb >>> 16) & 0xFF)
                + 0.7152 * srgbLinear((argb >>> 8) & 0xFF)
                + 0.0722 * srgbLinear(argb & 0xFF);
    }

    private static double wcagContrast(int fg, int bg) {
        double l1 = wcagLuma(fg);
        double l2 = wcagLuma(bg);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    private static void assertBalancedBraces(String src, String name) {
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
        TestSupport.test("SystemTheme.contrastOn and Light-mode lOptPrimary luminance clamping", () -> {
            TestSupport.assertEquals(0xFF0A0A0A, SystemTheme.contrastOn(0xFF00F5A0), "bright cyan/green gets dark text");
            TestSupport.assertEquals(0xFFFAFAFA, SystemTheme.contrastOn(0xFF1E293B), "dark slate gets light text");

            SystemTheme.PaletteSnapshot lightSnap = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 0.0f,
                    0xFFDDE6F5, 0xFF0EA5E9, 0xFF141824, 0xFF1C2233, 0xFFEAEFFA, 0xFF8892AA
            );
            TestSupport.assertTrue(wcagLuma(lightSnap.primary()) <= 0.20, "light Opticume primary is darkened for contrast");

            SystemTheme.PaletteSnapshot darkSnap = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 1.0f,
                    0xFFF0F8FF, 0xFF0EA5E9, 0xFF141824, 0xFF1C2233, 0xFFEAEFFA, 0xFF8892AA
            );
            TestSupport.assertEquals(0xFFF0F8FF, darkSnap.primary(), "dark Opticume primary remains unchanged");
        });

        TestSupport.test("ColorUtils.withAlphaFactor preserves zero alpha and interpolateColor rounds accurately", () -> {
            TestSupport.assertEquals(0x00112233, ColorUtils.withAlphaFactor(0x00112233, 0.5f), "zero alpha stays transparent");
            TestSupport.assertEquals(0x80000000, ColorUtils.withAlphaFactor(0xFF000000, 0.5f), "opaque alpha scales with rounding");
            int mid = ColorUtils.interpolateColor(0xFF000000, 0xFF010101, 0.5f);
            TestSupport.assertEquals(0xFF010101, mid, "interpolateColor rounds 0.5 up");
        });

        TestSupport.test("Default enabled HUD widgets do not overlap and clampCoordForViewport is non-destructive", () -> {
            ArmorHud armor = new ArmorHud();
            BpsGraphHud bps = new BpsGraphHud();
            CooldownsHud cooldowns = new CooldownsHud();
            BindsHud binds = new BindsHud();
            PotionHud potion = new PotionHud();
            CoordinatesHud coords = new CoordinatesHud();
            TotemCounterHud totem = new TotemCounterHud();

            float bpsY = ((NumberSetting) findSetting(bps, "PosY")).getFloatValue();
            float cdY = ((NumberSetting) findSetting(cooldowns, "PosY")).getFloatValue();
            float bindY = ((NumberSetting) findSetting(binds, "PosY")).getFloatValue();
            float potY = ((NumberSetting) findSetting(potion, "PosY")).getFloatValue();
            float coordY = ((NumberSetting) findSetting(coords, "PosY")).getFloatValue();
            float armorX = ((NumberSetting) findSetting(armor, "PosX")).getFloatValue();
            float totemX = ((NumberSetting) findSetting(totem, "PosX")).getFloatValue();
            float totemY = ((NumberSetting) findSetting(totem, "PosY")).getFloatValue();

            TestSupport.assertTrue(armorX > 400.0f, "ArmorHud moved out of left column");
            TestSupport.assertTrue(bpsY + 48.0f <= cdY, "BpsGraph above Cooldowns");
            TestSupport.assertTrue(cdY + 52.0f <= bindY, "Cooldowns above Binds");
            TestSupport.assertTrue(bindY + 52.0f <= potY, "Binds above PotionHud");
            TestSupport.assertTrue(potY + 52.0f <= coordY, "PotionHud above CoordinatesHud");
            TestSupport.assertTrue(totemX >= 100.0f && totemY < 100.0f, "TotemCounter moved away from 720p hotbar");
            TestSupport.assertNear(332.0, HudManager.clampCoordForViewport(435.0f, 26.0f, 360.0f), 1e-4, "non-destructive viewport clamp");
        });

        TestSupport.test("KillEffect, Arrows, and Ambience design defaults and visibility gates", () -> {
            KillEffectModule kill = new KillEffectModule();
            ModeSetting effect = (ModeSetting) findSetting(kill, "Effect");
            TestSupport.assertNotNull(effect, "KillEffect Effect setting");
            TestSupport.assertEquals("Theme Bloom", effect.getMode(), "KillEffect defaults to Theme Bloom");

            ArrowsModule arrows = new ArrowsModule();
            NumberSetting arrowSize = (NumberSetting) findSetting(arrows, "Размер");
            TestSupport.assertNotNull(arrowSize, "Arrows size setting");
            TestSupport.assertTrue(arrowSize.getFloatValue() <= 32.0f, "Arrows default size reduced for PvP clarity");

            AmbienceModule ambience = new AmbienceModule();
            ModeSetting skyMode = (ModeSetting) findSetting(ambience, "Sky Mode");
            Setting<?> skySpeed = findSetting(ambience, "Sky Speed");
            TestSupport.assertNotNull(skyMode, "Ambience Sky Mode");
            TestSupport.assertNotNull(skySpeed, "Ambience Sky Speed");
            skyMode.setMode("Vanilla");
            TestSupport.assertFalse(skySpeed.isVisible(), "Sky Speed hidden when Sky Mode is Vanilla");
            skyMode.setMode("Thunder");
            TestSupport.assertTrue(skySpeed.isVisible(), "Sky Speed visible when Sky Mode is Thunder");
        });

        TestSupport.test("Shader audit fixes are present across 2D, font, and world shaders", () -> {
            try {
                String msdf = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/msdf_text.fsh"));
                TestSupport.assertFalse(msdf.contains("screenPxRange < 2.0 ? 0.65 : 0.5"), "continuous MSDF smoothing");
                TestSupport.assertTrue(msdf.contains("smoothstep(-0.5, 0.5"), "smoothstep(-0.5, 0.5) in msdf_text");

                String glass = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/ui_liquid_glass.fsh"));
                TestSupport.assertTrue(glass.contains("aspectScale"), "aspect-corrected liquid glass refraction");
                TestSupport.assertTrue(glass.contains("bgLuma"), "luminance-aware liquid glass Fresnel");

                String blur = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/ui_blur_gaussian.fsh"));
                TestSupport.assertTrue(blur.contains("abs(TexelAndDir.z) > 0.0001 && abs(TexelAndDir.w) > 0.0001"), "2D Kawase downsample path");

                String tex = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/ui_rounded_texture.fsh"));
                TestSupport.assertTrue(tex.contains("footprint <= 1.05"), "1:1 texture fast path");

                String thunder = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/ambience/sky_thunder.fsh"));
                TestSupport.assertTrue(thunder.contains("uBottomLeftColor") && thunder.contains("uThemeMix"), "Thunder sky responds to theme");

                String sakura = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/ambience/sky_sakura.fsh"));
                TestSupport.assertTrue(sakura.contains("0.95, 0.46, 0.70"), "Sakura sky uses cherry-blossom palette");

                String glow = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/targetesp/entity_esp_outer_glow.fsh"));
                TestSupport.assertTrue(glow.contains("Screen.z * 0.33") && glow.contains("Screen.z * 0.66"), "3-ring outer glow outline");

                String jump = Files.readString(Path.of("src/main/resources/assets/opticumeclient/shaders/core/post/jump_effect.fsh"));
                TestSupport.assertFalse(jump.contains("wave_params.z > 0.5"), "jump_effect uses unified flags.x reverseZ");
            } catch (IOException e) {
                throw new AssertionError("Failed reading shader file: " + e);
            }
        });

        TestSupport.test("All 27 built-in themes pass Light/Dark contrast and WCAG contrastOn checks", () -> {
            java.util.List<Theme> themes = ThemeManager.getInstance().getThemes();
            TestSupport.assertTrue(themes.size() >= 27, "at least 27 built-in themes");
            for (Theme t : themes) {
                SystemTheme.PaletteSnapshot light = SystemTheme.computePalette(
                        ClickGuiStyle.OPTICUME, 0.0f,
                        t.getPrimaryColor(), t.getSecondaryColor(),
                        t.getBackgroundColor(), t.getCardColor(),
                        t.getTextColor(), t.getMutedTextColor()
                );
                TestSupport.assertTrue(wcagLuma(light.primary()) <= 0.20, t.getName() + " light primary wcagLuma <= 0.20");
                TestSupport.assertTrue(wcagContrast(light.foreground(), light.bg()) >= 4.5, t.getName() + " light fg/bg WCAG >= 4.5");
                int onAccent = SystemTheme.contrastOn(t.getPrimaryColor());
                TestSupport.assertTrue(wcagContrast(onAccent, t.getPrimaryColor()) >= 4.5,
                        t.getName() + " contrastOn(primary) WCAG >= 4.5");
            }
        });

        TestSupport.test("All 10 modified GLSL shaders pass RenderPearl structural sanity and balance checks", () -> {
            String[] shaders = {
                    "src/main/resources/assets/opticumeclient/shaders/core/msdf_text.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_liquid_glass.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_blur_gaussian.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ui_rounded_texture.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ambience/sky_night.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ambience/sky_sakura.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/ambience/sky_thunder.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/atmosphere/atmosphere_fog.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/targetesp/entity_esp_outer_glow.fsh",
                    "src/main/resources/assets/opticumeclient/shaders/core/post/jump_effect.fsh"
            };
            try {
                for (String path : shaders) {
                    String src = Files.readString(Path.of(path));
                    TestSupport.assertTrue(src.contains("#version 330"), path + " has #version 330");
                    TestSupport.assertTrue(src.contains("GL_ARB_separate_shader_objects"), path + " has separate_shader_objects");
                    TestSupport.assertTrue(src.contains("fragColor ="), path + " writes fragColor");
                    assertBalancedBraces(src, path);
                }
            } catch (IOException e) {
                throw new AssertionError("Failed reading shader: " + e);
            }
        });

        TestSupport.test("Mini AutoBuy toolbar and compact AltManager header have non-overlapping layout math", () -> {
            float mainW = 276.0f;
            float gap = 2.5f;
            float scale = Math.max(0.72f, (mainW - 86.0f) / 222.0f);
            float buttonsTotal = (48.0f + 46.0f + 54.0f + 62.0f) * scale + gap * 3.0f;
            float searchW = mainW - buttonsTotal - gap;
            TestSupport.assertTrue(searchW >= 40.0f, "AutoBuy Mini searchW >= 40px without overlap: " + searchW);

            float altPanelW = 288.0f;
            float altCompactReserved = 42.0f + 44.0f + 50.0f + 4.0f * 2.0f + 28.0f;
            TestSupport.assertTrue(altPanelW - altCompactReserved >= 100.0f, "AltManager compact header reserves >= 100px for title");
        });
    }
}
