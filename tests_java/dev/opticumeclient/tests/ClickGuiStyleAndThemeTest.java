package dev.opticumeclient.tests;

import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClickGuiStyleAndThemeTest {
    private ClickGuiStyleAndThemeTest() {
    }

    public static void runAll() {
        TestSupport.test("ClickGuiStyle fromName and next() cycle consistently", () -> {
            TestSupport.assertEquals(ClickGuiStyle.OPTICUME, ClickGuiStyle.fromName(null), "null defaults to OPTICUME");
            TestSupport.assertEquals(ClickGuiStyle.OPTICUME, ClickGuiStyle.fromName(""), "empty defaults to OPTICUME");
            TestSupport.assertEquals(ClickGuiStyle.OPTICUME, ClickGuiStyle.fromName("unknown"), "unknown defaults to OPTICUME");
            TestSupport.assertEquals(ClickGuiStyle.SYSTEM, ClickGuiStyle.fromName("system"), "lowercase system");
            TestSupport.assertEquals(ClickGuiStyle.SYSTEM, ClickGuiStyle.fromName(" SYSTEM "), "trimmed uppercase SYSTEM");
            TestSupport.assertEquals(ClickGuiStyle.OPTICUME, ClickGuiStyle.fromName("Opticume"), "display name Opticume");
            TestSupport.assertEquals(ClickGuiStyle.SYSTEM, ClickGuiStyle.OPTICUME.next(), "OPTICUME.next() -> SYSTEM");
            TestSupport.assertEquals(ClickGuiStyle.OPTICUME, ClickGuiStyle.SYSTEM.next(), "SYSTEM.next() -> OPTICUME");
        });

        TestSupport.test("MenuConfigStore.getFloat parses numbers/strings and ignores NaN/garbage", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                MenuConfigStore.save(obj -> {
                    obj.addProperty("numFloat", 0.75f);
                    obj.addProperty("strFloat", " 1.25 ");
                    obj.addProperty("badFloat", "not_a_number");
                    obj.addProperty("nanStr", "NaN");
                    obj.addProperty("infStr", "Infinity");
                });
                TestSupport.assertNear(0.75, MenuConfigStore.getFloat("numFloat", 0.1f), 1e-5, "numeric float");
                TestSupport.assertNear(1.25, MenuConfigStore.getFloat("strFloat", 0.1f), 1e-5, "string float");
                TestSupport.assertNear(0.42, MenuConfigStore.getFloat("badFloat", 0.42f), 1e-5, "garbage returns default");
                TestSupport.assertNear(0.42, MenuConfigStore.getFloat("nanStr", 0.42f), 1e-5, "NaN returns default");
                TestSupport.assertNear(0.42, MenuConfigStore.getFloat("infStr", 0.42f), 1e-5, "Infinity returns default");
                TestSupport.assertNear(0.99, MenuConfigStore.getFloat("missingKey", 0.99f), 1e-5, "missing returns default");
            });
        });

        TestSupport.test("SystemTheme pure-Java computePalette produces accurate System and Opticume palettes", () -> {
            SystemTheme.PaletteSnapshot sysDark = SystemTheme.computePalette(
                    ClickGuiStyle.SYSTEM, 1.0f,
                    0xFF2DD4BF, 0xFF0EA5E9, 0xEC0B0C12, 0xD8131520, 0xFFF4F6FF, 0xFF8C92AC
            );
            TestSupport.assertEquals(0xFF0A0A0A, sysDark.bg(), "SYSTEM dark bg");
            TestSupport.assertEquals(0xFF171717, sysDark.surface(), "SYSTEM dark surface");
            TestSupport.assertEquals(0xFFFAFAFA, sysDark.foreground(), "SYSTEM dark foreground");

            SystemTheme.PaletteSnapshot sysLight = SystemTheme.computePalette(
                    ClickGuiStyle.SYSTEM, 0.0f,
                    0xFF2DD4BF, 0xFF0EA5E9, 0xEC0B0C12, 0xD8131520, 0xFFF4F6FF, 0xFF8C92AC
            );
            TestSupport.assertEquals(0xFFFFFFFF, sysLight.bg(), "SYSTEM light bg");
            TestSupport.assertEquals(0xFFFAFAFA, sysLight.surface(), "SYSTEM light surface");
            TestSupport.assertEquals(0xFF0A0A0A, sysLight.foreground(), "SYSTEM light foreground");

            SystemTheme.PaletteSnapshot optBrightPrim = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 1.0f,
                    0xFFF0F8FF, 0xFF0EA5E9, 0xFF141824, 0xFF1C2233, 0xFFEAEFFA, 0xFF8892AA
            );
            TestSupport.assertEquals(0xFFF0F8FF, optBrightPrim.primary(), "OPTICUME primary reflects theme primary");
            TestSupport.assertEquals(0xFF0A0A0A, optBrightPrim.onPrimary(), "bright primary uses dark onPrimary contrast");
            TestSupport.assertEquals(0xFFEAEFFA, optBrightPrim.foreground(), "OPTICUME dark fg reflects theme text");

            SystemTheme.PaletteSnapshot optDarkPrim = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 1.0f,
                    0xFF1E293B, 0xFF0EA5E9, 0xFF141824, 0xFF1C2233, 0xFFEAEFFA, 0xFF8892AA
            );
            TestSupport.assertEquals(0xFFFAFAFA, optDarkPrim.onPrimary(), "dark primary uses light onPrimary contrast");
        });

        TestSupport.test("SystemTheme persists style & glass settings, clamps bounds, and resets with MenuConfigStore", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                // Simulate legacy menu.json without style or glass fields (backward compatibility)
                Path menuFile = gameDir.resolve("opticumeclient").resolve("menu.json");
                Files.createDirectories(menuFile.getParent());
                Files.writeString(menuFile, "{\"clickGuiDark\":true}", StandardCharsets.UTF_8);
                MenuConfigStore.resetForTests();

                TestSupport.assertEquals(ClickGuiStyle.OPTICUME, SystemTheme.style(), "legacy menu.json defaults to OPTICUME");
                TestSupport.assertNear(1.0, SystemTheme.getGlassIntensity(), 1e-4, "default glassIntensity");
                TestSupport.assertNear(0.012, SystemTheme.getGlassRefraction(), 1e-4, "default glassRefraction");

                SystemTheme.setStyle(ClickGuiStyle.SYSTEM);
                int bgBeforeUpdate = SystemTheme.bg();
                TestSupport.assertEquals(0xFF0A0A0A, bgBeforeUpdate, "setStyle immediately updates cached bg without update(dt)");

                SystemTheme.setGlassIntensity(99.0f);
                SystemTheme.setGlassRefraction(-5.0f);
                SystemTheme.setGlassFresnel(Float.NaN);
                SystemTheme.setGlassBlur(2.5f);
                TestSupport.assertNear(1.5, SystemTheme.getGlassIntensity(), 1e-4, "glassIntensity clamped to 1.5");
                TestSupport.assertNear(0.0, SystemTheme.getGlassRefraction(), 1e-5, "glassRefraction clamped to 0.0");
                TestSupport.assertNear(0.28, SystemTheme.getGlassFresnel(), 1e-4, "NaN glassFresnel falls back to default");
                TestSupport.assertNear(1.5, SystemTheme.getGlassBlur(), 1e-4, "glassBlur clamped to 1.5");

                // Clear in-memory caches and reload from disk
                MenuConfigStore.resetForTests();
                TestSupport.assertEquals(ClickGuiStyle.SYSTEM, SystemTheme.style(), "SYSTEM style persisted and reloaded");
                TestSupport.assertNear(1.5, SystemTheme.getGlassIntensity(), 1e-4, "persisted glassIntensity");

                // Verify update(dt) smoothly interpolates darkMix and updates palette
                SystemTheme.toggleDark();
                int afterToggle = SystemTheme.bg();
                SystemTheme.update(0.05f);
                int afterStep = SystemTheme.bg();
                TestSupport.assertTrue(afterStep != afterToggle, "update(dt) interpolates dark/light transition");
            });
        });

        TestSupport.test("Theme.getRevision increments on custom theme edits and updates SystemTheme cache", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ThemeManager tm = ThemeManager.getInstance();
                Theme custom = tm.createCustomTheme("M2TestTheme");
                TestSupport.assertNotNull(custom, "custom theme created");
                int rev0 = custom.getRevision();
                SystemTheme.setStyle(ClickGuiStyle.OPTICUME);
                SystemTheme.update(0.016f);
                int primBefore = SystemTheme.primary();

                custom.setElementColor(Theme.KEY_PRIMARY, 0xFFFF5500);
                TestSupport.assertEquals(rev0 + 1, custom.getRevision(), "revision increments on color change");
                SystemTheme.update(0.016f);
                TestSupport.assertEquals(0xFFFF5500, SystemTheme.primary(), "SystemTheme cache picks up Theme edit");
            });
        });

        TestSupport.test("SystemTheme getters sync immediately on ThemeManager switch and Theme edits without update(dt)", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ThemeManager tm = ThemeManager.getInstance();
                SystemTheme.setStyle(ClickGuiStyle.OPTICUME);
                int firstPrimary = SystemTheme.primary();

                // Switch to a different theme without calling SystemTheme.update(dt)
                Theme custom = tm.createCustomTheme("InstantSyncTheme");
                TestSupport.assertNotNull(custom, "InstantSyncTheme created");
                custom.setElementColor(Theme.KEY_PRIMARY, 0xFF12AB34);
                TestSupport.assertEquals(0xFF12AB34, SystemTheme.primary(),
                        "SystemTheme.primary() reflects setElementColor immediately without update(dt)");

                custom.setElementColor(Theme.KEY_CARD, 0xFF223344);
                int surfaceAfterCard = SystemTheme.surface();
                TestSupport.assertTrue(surfaceAfterCard != 0, "SystemTheme.surface() computed cleanly");

                tm.nextTheme();
                int afterNext = SystemTheme.primary();
                TestSupport.assertTrue(afterNext != 0xFF12AB34,
                        "SystemTheme.primary() reflects nextTheme() immediately without update(dt)");
                TestSupport.assertTrue(firstPrimary != 0, "initial primary valid");
            });
        });
    }
}
