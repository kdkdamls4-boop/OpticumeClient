package dev.opticumeclient.tests;

import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class GlobalUiButtonPaletteTest {
    private GlobalUiButtonPaletteTest() {
    }

    private static int forceOpaque(int argb) {
        return (argb & 0x00FFFFFF) | 0xFF000000;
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

    public static void runAll() {
        TestSupport.test("OpticumeButtonStyle.computeButtonPalette passes WCAG >= 4.5 at fillT=0 and fillT=1 across all 35+ built-in themes", () -> {
            TestSupport.withTempGameDir(dir -> {
                List<Theme> themes = ThemeManager.getInstance().getThemes();
                TestSupport.assertTrue(themes.size() >= 35, "at least 35 built-in themes (Dark + Light), got " + themes.size());

                for (Theme theme : themes) {
                    for (ClickGuiStyle style : new ClickGuiStyle[]{ClickGuiStyle.SYSTEM, ClickGuiStyle.OPTICUME}) {
                        for (boolean dark : new boolean[]{true, false}) {
                            OpticumeButtonStyle.ButtonPalette pal =
                                    OpticumeButtonStyle.computeButtonPalette(style, dark, theme, true);

                            TestSupport.assertEquals(dark, pal.textShadow(),
                                    theme.getName() + " " + style + " dark=" + dark + " shadow flag");

                            double idleBgLuma = wcagLuma(forceOpaque(pal.bgIdle()));
                            if (dark) {
                                TestSupport.assertTrue(idleBgLuma < 0.15,
                                        theme.getName() + " " + style + " dark bgIdle is dark: " + idleBgLuma);
                            } else {
                                TestSupport.assertTrue(idleBgLuma > 0.70,
                                        theme.getName() + " " + style + " light bgIdle is bright: " + idleBgLuma);
                            }

                            float idleContrast = SystemTheme.wcagContrast(pal.textIdle(), forceOpaque(pal.bgIdle()));
                            TestSupport.assertTrue(idleContrast >= 4.5f,
                                    theme.getName() + " " + style + " dark=" + dark + " fillT=0 WCAG >= 4.5 (got " + idleContrast + ")");

                            float hoverContrast = SystemTheme.wcagContrast(pal.textHover(), forceOpaque(pal.fillMid()));
                            TestSupport.assertTrue(hoverContrast >= 4.5f,
                                    theme.getName() + " " + style + " dark=" + dark + " fillT=1 WCAG >= 4.5 (got " + hoverContrast + ")");

                            TestSupport.assertEquals(forceOpaque(pal.textIdle()),
                                    forceOpaque(OpticumeButtonStyle.resolveTextColor(pal, OpticumeButtonStyle.HoverFx.FILL_SWEEP, 0.0f, 1.0f)),
                                    "Fill Sweep at 0 uses textIdle");
                            TestSupport.assertEquals(forceOpaque(pal.textHover()),
                                    forceOpaque(OpticumeButtonStyle.resolveTextColor(pal, OpticumeButtonStyle.HoverFx.FILL_SWEEP, 1.0f, 1.0f)),
                                    "Fill Sweep at 1 uses textHover");
                            TestSupport.assertEquals(forceOpaque(pal.textHover()),
                                    forceOpaque(OpticumeButtonStyle.resolveTextColor(pal, OpticumeButtonStyle.HoverFx.CENTER_FILL, 1.0f, 1.0f)),
                                    "Center Fill at 1 uses textHover");
                            TestSupport.assertEquals(forceOpaque(pal.textIdle()),
                                    forceOpaque(OpticumeButtonStyle.resolveTextColor(pal, OpticumeButtonStyle.HoverFx.LIQUID_SHEEN, 1.0f, 1.0f)),
                                    "Liquid Sheen keeps textIdle");
                            TestSupport.assertEquals(forceOpaque(pal.textIdle()),
                                    forceOpaque(OpticumeButtonStyle.resolveTextColor(pal, OpticumeButtonStyle.HoverFx.GLOW_LIFT, 1.0f, 1.0f)),
                                    "Glow Lift keeps textIdle");

                            OpticumeButtonStyle.ButtonPalette dis =
                                    OpticumeButtonStyle.computeButtonPalette(style, dark, theme, false);
                            float disContrast = SystemTheme.wcagContrast(dis.textIdle(), forceOpaque(dis.bgIdle()));
                            TestSupport.assertTrue(disContrast >= 4.5f,
                                    theme.getName() + " " + style + " dark=" + dark + " disabled WCAG >= 4.5 (got " + disContrast + ")");
                        }
                    }
                }
            });
        });

        TestSupport.test("MenuConfigStore persists Global UI preferences cleanly", () -> {
            TestSupport.withTempGameDir(dir -> {
                TestSupport.assertTrue(MenuConfigStore.isGlobalMcTheme(), "globalMcTheme defaults to true");
                TestSupport.assertEquals("Auto", MenuConfigStore.getButtonMode(), "buttonMode defaults to Auto");
                TestSupport.assertEquals("Fill Sweep", MenuConfigStore.getButtonHoverFx(), "buttonHoverFx defaults to Fill Sweep");

                MenuConfigStore.setGlobalMcTheme(false);
                MenuConfigStore.setButtonMode("Light");
                MenuConfigStore.setButtonHoverFx("Center Fill");
                TestSupport.assertFalse(MenuConfigStore.isGlobalMcTheme(), "globalMcTheme updated to false");
                TestSupport.assertEquals("Light", MenuConfigStore.getButtonMode(), "buttonMode updated to Light");
                TestSupport.assertEquals("Center Fill", MenuConfigStore.getButtonHoverFx(), "buttonHoverFx updated to Center Fill");
            });
        });

        TestSupport.test("OpticumeButtonStyle uses float SDF primitives exclusively (no legacy rounded rect calls)", () -> {
            try {
                String src = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/ui/menu/OpticumeButtonStyle.java"));
                TestSupport.assertFalse(src.contains("drawRoundedRect("), "no legacy drawRoundedRect(");
                TestSupport.assertFalse(src.contains("drawRoundedOutline("), "no legacy drawRoundedOutline(");
                TestSupport.assertFalse(src.contains("drawGradientRoundedRect("), "no legacy drawGradientRoundedRect(");
                TestSupport.assertTrue(src.contains("UiSpring"), "uses UiSpring for button animations");
            } catch (IOException e) {
                throw new AssertionError("Failed reading OpticumeButtonStyle.java: " + e);
            }
        });
    }
}
