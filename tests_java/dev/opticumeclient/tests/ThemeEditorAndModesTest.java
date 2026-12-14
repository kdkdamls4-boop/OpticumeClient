package dev.opticumeclient.tests;

import com.google.gson.JsonObject;
import dev.opticumeclient.client.config.ClipboardCodec;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.HexColorParser;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.OptionalInt;

public final class ThemeEditorAndModesTest {
    private ThemeEditorAndModesTest() {
    }

    public static void runAll() {
        TestSupport.test("HexColorParser parses #RGB, #RRGGBB, #AARRGGBB, 0x prefix and rejects invalid inputs", () -> {
            OptionalInt rgb3 = HexColorParser.parseHex("#F0A", 0xCC);
            TestSupport.assertTrue(rgb3.isPresent(), "#RGB parsed");
            TestSupport.assertEquals(0xCCFF00AA, rgb3.getAsInt(), "#RGB expands and keeps fallback alpha");

            OptionalInt rgb6 = HexColorParser.parseHex("1a2B3c", 0xAA);
            TestSupport.assertTrue(rgb6.isPresent(), "RRGGBB without # parsed");
            TestSupport.assertEquals(0xAA1A2B3C, rgb6.getAsInt(), "RRGGBB keeps fallback alpha");

            OptionalInt argb8 = HexColorParser.parseHex("0x80FF2244", 0xFF);
            TestSupport.assertTrue(argb8.isPresent(), "0xAARRGGBB parsed");
            TestSupport.assertEquals(0x80FF2244, argb8.getAsInt(), "AARRGGBB overrides alpha");

            TestSupport.assertFalse(HexColorParser.parseHex("", 255).isPresent(), "empty rejected");
            TestSupport.assertFalse(HexColorParser.parseHex("#12345", 255).isPresent(), "5-char rejected");
            TestSupport.assertFalse(HexColorParser.parseHex("#GGGGGG", 255).isPresent(), "non-hex rejected");
            TestSupport.assertEquals("#FF2244", HexColorParser.formatHex(0xFFFF2244, true), "opaque format");
            TestSupport.assertEquals("#80FF2244", HexColorParser.formatHex(0x80FF2244, true), "translucent format");
        });

        TestSupport.test("Theme singleColor mode collapses Secondary cleanly and preserves raw Secondary", () -> {
            Theme t = new Theme("SolidTest", false, Theme.ThemeTone.DARK, false,
                    0xFF112233, 0xFF445566, 0xFF0A0B10, 0xFF12141E, 0xFFFFFFFF, 0xFFF0F0F0, 0xFF888888);
            int rev0 = t.getRevision();
            TestSupport.assertEquals(0xFF445566, t.getSecondaryColor(), "dual mode returns secondary");

            t.setSingleColor(true);
            TestSupport.assertEquals(rev0 + 1, t.getRevision(), "revision increments");
            TestSupport.assertEquals(0xFF112233, t.getSecondaryColor(), "singleColor returns primary");
            TestSupport.assertEquals(0xFF445566, t.getRawSecondaryColor(), "raw secondary preserved");

            t.setSingleColor(false);
            TestSupport.assertEquals(0xFF445566, t.getSecondaryColor(), "restores raw secondary");
        });

        TestSupport.test("Built-in presets support non-destructive overrides, persistence, and reset", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ThemeManager tm = ThemeManager.getInstance();
                Theme preset = tm.getThemes().get(0);
                TestSupport.assertTrue(preset.isPreset(), "first theme is built-in preset");
                int origPrimary = preset.getPrimaryColor();
                TestSupport.assertFalse(preset.isModifiedPreset(), "unmodified initially");

                preset.setElementColor(Theme.KEY_PRIMARY, 0xFFAA11BB);
                preset.setSingleColor(true);
                TestSupport.assertTrue(preset.isModifiedPreset(), "marked modified after edit");
                tm.saveTheme(preset);

                Path overridesFile = gameDir.resolve("opticumeclient").resolve("themes").resolve("preset_overrides.json");
                TestSupport.assertTrue(Files.exists(overridesFile), "preset_overrides.json written");

                // Simulate cold reload while preserving files in temp gameDir
                tm.resetForTests();
                Theme reloaded = tm.getThemes().get(0);
                TestSupport.assertEquals(0xFFAA11BB, reloaded.getPrimaryColor(), "override persisted across reload");
                TestSupport.assertTrue(reloaded.isSingleColor(), "singleColor override persisted");
                TestSupport.assertTrue(reloaded.isModifiedPreset(), "reloaded preset marked modified");

                tm.resetPresetTheme(reloaded);
                TestSupport.assertFalse(reloaded.isModifiedPreset(), "reset clears modified flag");
                TestSupport.assertEquals(origPrimary, reloaded.getPrimaryColor(), "original primary restored");
                TestSupport.assertFalse(Files.exists(overridesFile), "overrides file cleaned when no presets modified");
            });
        });

        TestSupport.test("Light/Dark auto-switch, 8 Light presets, fallback on delete, and legacy tone migration", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                // Write legacy custom light theme without explicit "tone" field
                Path themesDir = gameDir.resolve("opticumeclient").resolve("themes");
                Files.createDirectories(themesDir);
                Files.writeString(themesDir.resolve("LegacyPaper.json"),
                        "{\"name\":\"LegacyPaper\",\"Primary\":\"#2563EB\",\"Secondary\":\"#0284C7\",\"Background\":\"#F5F7FB\",\"Card\":\"#FFFFFF\",\"Text\":\"#0F172A\",\"Inactive text\":\"#64748B\"}",
                        StandardCharsets.UTF_8);

                ThemeManager tm = ThemeManager.getInstance();
                List<Theme> lights = tm.getThemesByTone(Theme.ThemeTone.LIGHT);
                TestSupport.assertTrue(lights.size() >= 9, "8 built-in Light presets + LegacyPaper custom light");
                TestSupport.assertTrue(lights.stream().anyMatch(t -> "LegacyPaper".equals(t.getName())),
                        "legacy light JSON auto-classified as LIGHT");

                SystemTheme.setDark(true);
                TestSupport.assertEquals(ThemeManager.DEFAULT_AUTO_DARK, tm.getCurrentTheme().getName(),
                        "Dark mode auto-selects Nursultan Alpha");

                ConfigDirtyTracker.getInstance().resetForTests();
                SystemTheme.toggleDark();
                TestSupport.assertFalse(SystemTheme.isDark(), "toggled to Light");
                TestSupport.assertEquals(ThemeManager.DEFAULT_AUTO_LIGHT, tm.getCurrentTheme().getName(),
                        "Light mode auto-selects Opticume Daylight");
                TestSupport.assertFalse(ConfigDirtyTracker.getInstance().isDirty(),
                        "mode toggle auto-switch suppresses ConfigDirtyTracker");

                // Disable auto-switch -> toggleDark keeps current theme
                tm.setAutoSwitchOnModeChange(false);
                Theme frost = lights.stream().filter(t -> "Frost Mint".equals(t.getName())).findFirst().orElseThrow();
                tm.setCurrentTheme(frost);
                SystemTheme.toggleDark();
                TestSupport.assertEquals("Frost Mint", tm.getCurrentTheme().getName(),
                        "when auto-switch disabled, theme stays unchanged");

                // Re-enable and verify fallback if auto light theme is deleted
                tm.setAutoSwitchOnModeChange(true);
                Theme daylight = lights.stream().filter(t -> ThemeManager.DEFAULT_AUTO_LIGHT.equals(t.getName())).findFirst().orElseThrow();
                tm.deleteTheme(daylight);
                Theme fallback = tm.getAutoTheme(Theme.ThemeTone.LIGHT);
                TestSupport.assertNotNull(fallback, "fallback light theme returned");
                TestSupport.assertEquals(Theme.ThemeTone.LIGHT, fallback.getTone(), "fallback preserves LIGHT tone");
            });
        });

        TestSupport.test("SystemTheme.computePalette respects native Light colors and dark user Text in Light mode", () -> {
            SystemTheme.PaletteSnapshot nativeLight = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 0.0f,
                    0xFF4F46E5, 0xFF0284C7, 0xFFF4F7FC, 0xFFFFFFFF, 0xFF112233, 0xFF445566,
                    Theme.ThemeTone.LIGHT, true
            );
            TestSupport.assertEquals(0xFF112233, nativeLight.foreground(), "native Light theme uses custom dark Text");
            TestSupport.assertEquals(0xFF445566, nativeLight.mutedFg(), "native Light theme uses custom Muted text");

            SystemTheme.PaletteSnapshot darkThemeBlackText = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 0.0f,
                    0xFF7B61FF, 0xFF00E5FF, 0xFF0B0C12, 0xFF131520, 0xFF000000, 0xFF8C92AC,
                    Theme.ThemeTone.DARK, true
            );
            TestSupport.assertEquals(0xFF000000, darkThemeBlackText.foreground(),
                    "user #000000 Text is respected even on Dark theme viewed in Light mode");
        });

        TestSupport.test("ThemeShimmerScope controls animation per scope and round-trips via OC_THM1:", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ThemeManager tm = ThemeManager.getInstance();
                Theme custom = tm.createCustomTheme("ShimmerTest");
                custom.setElementColor(Theme.KEY_PRIMARY, 0xFF112233);
                custom.setElementColor(Theme.KEY_SECONDARY, 0xFF445566);
                custom.setTone(Theme.ThemeTone.LIGHT);
                custom.setShimmerSpeed(4.5f);
                custom.setShimmerEnabled(ThemeShimmerScope.HUD_ARRAYLIST, false);
                custom.setShimmerEnabled(ThemeShimmerScope.GUI_BORDERS, true);

                TestSupport.assertEquals(0xFF112233, tm.getAccentColor(ThemeShimmerScope.HUD_ARRAYLIST, 50),
                        "disabled shimmer scope returns static Primary");

                int[] pair = new int[2];
                custom.setSingleColor(true);
                tm.getGradientPair(ThemeShimmerScope.GUI_BORDERS, 0, 40, pair);
                TestSupport.assertEquals(0xFF112233, pair[0], "singleColor pair[0] is Primary");
                TestSupport.assertEquals(0xFF112233, pair[1], "singleColor pair[1] is Primary");

                String code = tm.exportThemeCode(custom);
                Theme imported = tm.importThemeCode(code);
                TestSupport.assertEquals(Theme.ThemeTone.LIGHT, imported.getTone(), "tone preserved in OC_THM1");
                TestSupport.assertTrue(imported.isSingleColor(), "singleColor preserved in OC_THM1");
                TestSupport.assertNear(4.5, imported.getShimmerSpeed(), 1e-4, "shimmerSpeed preserved in OC_THM1");
                TestSupport.assertFalse(imported.getShimmerScopes().contains(ThemeShimmerScope.HUD_ARRAYLIST),
                        "disabled scope preserved in OC_THM1");

                // Single-color OC_THM1 without Secondary field imports cleanly
                JsonObject singleObj = new JsonObject();
                singleObj.addProperty("name", "MinimalSolid");
                singleObj.addProperty("singleColor", true);
                singleObj.addProperty(Theme.KEY_PRIMARY, "#FF123456");
                String singleCode = ClipboardCodec.encode(ClipboardCodec.THEME_PREFIX, singleObj);
                Theme minimal = tm.importThemeCode(singleCode);
                TestSupport.assertEquals(0xFF123456, minimal.getPrimaryColor(), "singleColor Primary imported");
                TestSupport.assertEquals(0xFF123456, minimal.getSecondaryColor(), "singleColor Secondary defaults to Primary");
            });
        });

        TestSupport.test("Theme.autoMuted recomputes Inactive text when Text changes and yields to manual edits", () -> {
            Theme t = new Theme("AutoMutedTest", false, Theme.ThemeTone.LIGHT, false,
                    0xFF112233, 0xFF445566, 0xFFF4F7FC, 0xFFFFFFFF, 0xFF112233, 0xFF222222, 0xFFBBBBBB);
            TestSupport.assertTrue(t.isAutoMuted(), "autoMuted starts enabled");
            t.setElementColor(Theme.KEY_TEXT, 0xFF000000);
            TestSupport.assertTrue(t.getMutedTextColor() != 0xFFBBBBBB, "Inactive text auto-recomputed on Text change");

            t.setElementColor(Theme.KEY_MUTED, 0xFF334455);
            TestSupport.assertFalse(t.isAutoMuted(), "manual Inactive text edit turns off autoMuted");
            t.setElementColor(Theme.KEY_TEXT, 0xFF101010);
            TestSupport.assertEquals(0xFF334455, t.getMutedTextColor(), "manual Inactive text preserved");
        });
    }
}
