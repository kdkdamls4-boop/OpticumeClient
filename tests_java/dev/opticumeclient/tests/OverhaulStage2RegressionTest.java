package dev.opticumeclient.tests;

import dev.opticumeclient.client.config.ConfigSerializer;
import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.gui.ThemeHudPreviewWidget;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.optimization.EntityCullingModule;
import dev.opticumeclient.client.modules.optimization.MemoryCleanerModule;
import dev.opticumeclient.client.modules.optimization.OptimizationCoordinator;
import dev.opticumeclient.client.modules.optimization.OptionsBackupStore;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.font.FontPreferences;
import dev.opticumeclient.client.render.font.OpticumeFonts;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Regression tests for Stage 1–4 overhaul:
 * - LowFire & CustomFontModule removal
 * - Optimization safety (OptionsBackupStore, zero-alloc OptimizationCoordinator, safe defaults, no System.gc)
 * - Unified FontPreferences & Single Font Gate + legacy config migration
 * - Screenshot UI fixes (no missing U+21A9 glyph in AutoBuy modals)
 * - Cross-tone dark-mode primary accent WCAG fix caught by Design Sandbox
 */
public final class OverhaulStage2RegressionTest {
    private OverhaulStage2RegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("LowFireModule and CustomFontModule removed cleanly and AutoBuy has no U+21A9 glyph", () -> {
            TestSupport.assertFalse(
                    Files.exists(Path.of("src/main/java/dev/opticumeclient/client/modules/optimization/LowFireModule.java")),
                    "LowFireModule.java must be deleted");
            TestSupport.assertFalse(
                    Files.exists(Path.of("src/main/java/dev/opticumeclient/client/modules/visuals/CustomFontModule.java")),
                    "CustomFontModule.java must be deleted");

            ModuleManager mm = ModuleManager.getInstance();
            TestSupport.assertTrue(mm.getModules().stream().noneMatch(m -> "LowFire".equalsIgnoreCase(m.getName())), "LowFire not registered");
            TestSupport.assertTrue(mm.getModules().stream().noneMatch(m -> "CustomFont".equalsIgnoreCase(m.getName())), "CustomFont not registered");

            try {
                for (String p : new String[]{
                        "src/main/java/dev/opticumeclient/client/gui/AutoBuyPresetConfirmModal.java",
                        "src/main/java/dev/opticumeclient/client/gui/AutoBuyConfigsModal.java",
                        "src/main/java/dev/opticumeclient/client/gui/AutoBuyPage.java"
                }) {
                    String src = Files.readString(Path.of(p));
                    TestSupport.assertFalse(src.contains("\u21A9"), p + " must not contain unsupported U+21A9 glyph");
                }
                String abSrc = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/gui/AutoBuyPage.java"));
                TestSupport.assertFalse(abSrc.contains("this.icon = new ItemStack(icon);"),
                        "AutoBuyPage.Section must initialize ItemStack lazily (Components not bound yet in Main Menu)");
                String btnSrc = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/ui/menu/OpticumeButtonStyle.java"));
                TestSupport.assertTrue(btnSrc.contains("resolveDirectFace(OpticumeFonts.KEY_ETERNAL_HEAVEN)"),
                        "drawScriptTitle must use resolveDirectFace for Vanilla orb fallback");
            } catch (IOException e) {
                throw new AssertionError("Failed reading UI source: " + e.getMessage(), e);
            }
        });

        TestSupport.test("OptionsBackupStore preserves first original value across repeated calls", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                OptionsBackupStore store = OptionsBackupStore.getInstance();
                store.backupIfAbsent("enableVsync", Boolean.TRUE);
                // Subsequent call with already-overridden value must NOT overwrite true original
                store.backupIfAbsent("enableVsync", Boolean.FALSE);
                store.backupIfAbsent("framerateLimit", 144);
                store.backupIfAbsent("framerateLimit", 260);
                TestSupport.assertTrue(store.hasBackup("enableVsync"), "enableVsync backed up");
                TestSupport.assertTrue(store.hasBackup("framerateLimit"), "framerateLimit backed up");

                Path backupJson = gameDir.resolve("opticumeclient").resolve("options_backup.json");
                TestSupport.assertTrue(Files.exists(backupJson), "options_backup.json written");
                try {
                    String raw = Files.readString(backupJson);
                    TestSupport.assertTrue(raw.contains("\"enableVsync\": true"), "original enableVsync=true preserved");
                    TestSupport.assertTrue(raw.contains("\"framerateLimit\": 144"), "original framerateLimit=144 preserved");
                } catch (IOException e) {
                    throw new AssertionError("Failed reading options_backup.json: " + e.getMessage(), e);
                }
            });
        });

        TestSupport.test("OptimizationCoordinator telemetry, AtomicInteger, safe defaults, and no System.gc()", () -> {
            OptimizationCoordinator.resetTelemetryCounters();
            OptimizationCoordinator.recordCulledEntity();
            OptimizationCoordinator.recordCulledBlockEntity();
            OptimizationCoordinator.recordCulledParticle();
            TestSupport.assertEquals(1L, OptimizationCoordinator.getCulledEntities(), "culledEntities incremented");
            TestSupport.assertEquals(1L, OptimizationCoordinator.getCulledBlockEntities(), "culledBlockEntities incremented");
            TestSupport.assertEquals(1L, OptimizationCoordinator.getCulledParticles(), "culledParticles incremented");

            try {
                Field f = OptimizationCoordinator.class.getDeclaredField("PARTICLE_THIN_COUNTER");
                TestSupport.assertTrue(Modifier.isStatic(f.getModifiers()) && Modifier.isFinal(f.getModifiers()),
                        "PARTICLE_THIN_COUNTER is static final AtomicInteger");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Missing PARTICLE_THIN_COUNTER: " + e.getMessage(), e);
            }

            EntityCullingModule culling = EntityCullingModule.getInstance();
            TestSupport.assertNotNull(culling, "EntityCullingModule present");
            TestSupport.assertFalse(culling.isRenderStatePoolEnabled(), "renderStatePool defaults to false");
            TestSupport.assertFalse(culling.isRestingItemsEnabled(), "restingItems defaults to false");

            MemoryCleanerModule cleaner = MemoryCleanerModule.getInstance();
            TestSupport.assertNotNull(cleaner, "MemoryCleanerModule present");
            TestSupport.assertTrue(cleaner.getMode().getModes().contains("Deep Trim"), "Deep Trim mode available");
            TestSupport.assertFalse(cleaner.getMode().getModes().contains("Aggressive GC"), "Aggressive GC removed");

            Render2DHelper.trimTextCaches();
            OpticumeFonts.trimWidthCaches();

            try {
                String mcSrc = Files.readString(
                        Path.of("src/main/java/dev/opticumeclient/client/modules/optimization/MemoryCleanerModule.java"));
                TestSupport.assertFalse(mcSrc.contains("System::gc") || mcSrc.contains("System.gc("),
                        "MemoryCleanerModule must not invoke System.gc()");
            } catch (IOException e) {
                throw new AssertionError("Failed reading MemoryCleanerModule.java: " + e.getMessage(), e);
            }
        });

        TestSupport.test("FontPreferences single font gate, all 5 families, and legacy CustomFont migration", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                TestSupport.assertEquals(5, FontPreferences.FontFamily.values().length, "5 font families");
                TestSupport.assertEquals(FontPreferences.FontFamily.SF_PRO, FontPreferences.getFamily(), "default SF_PRO");

                // Legacy migration from old config containing modules.CustomFont
                JsonObject root = new JsonObject();
                JsonObject mods = new JsonObject();
                JsonObject cf = new JsonObject();
                cf.addProperty("enabled", true);
                JsonObject settings = new JsonObject();
                settings.addProperty("Style", "Smooth");
                settings.addProperty("Scale", 1.15);
                settings.addProperty("Shadow", false);
                cf.add("settings", settings);
                mods.add("CustomFont", cf);
                root.add("modules", mods);

                ConfigSerializer.deserializeStateInner(root, false, false, false, false, false);
                TestSupport.assertEquals(FontPreferences.FontFamily.PRODUCT_SANS, FontPreferences.getFamily(),
                        "legacy Smooth migrates to PRODUCT_SANS");
                TestSupport.assertEquals(1.15f, FontPreferences.getRawScale(), "legacy scale migrated");
                TestSupport.assertFalse(FontPreferences.isShadowEnabled(), "legacy shadow migrated");

                // VANILLA disables direct MSDF face resolution uniformly
                FontPreferences.setFamily(FontPreferences.FontFamily.VANILLA);
                TestSupport.assertNull(OpticumeFonts.resolveDirectFace(OpticumeFonts.KEY_HUD_SEMIBOLD),
                        "VANILLA returns null for HUD direct face");
                TestSupport.assertNull(OpticumeFonts.resolveDirectFace(OpticumeFonts.KEY_MENU_INTER),
                        "VANILLA returns null for menu direct face");
                TestSupport.assertNull(OpticumeFonts.resolveDirectFace(OpticumeFonts.KEY_ETERNAL_HEAVEN),
                        "VANILLA returns null for script logo face");
            });
        });

        TestSupport.test("All built-in themes pass Design Sandbox dark+light primary/surface contrast", () -> {
            for (Theme t : ThemeManager.getInstance().getThemes()) {
                for (boolean dark : new boolean[]{true, false}) {
                    SystemTheme.PaletteSnapshot pal = SystemTheme.computePalette(
                            ClickGuiStyle.OPTICUME, dark ? 1.0f : 0.0f,
                            t.getPrimaryColor(), t.getSecondaryColor(),
                            t.getBackgroundColor(), t.getCardColor(),
                            t.getTextColor(), t.getMutedTextColor(),
                            t.getTone(), t.hasUserModifiedText()
                    );
                    double fgBg = SystemTheme.wcagContrast(pal.foreground(), pal.bg());
                    double onPrim = SystemTheme.wcagContrast(pal.onPrimary(), pal.primary());
                    TestSupport.assertTrue(fgBg >= 4.5, t.getName() + " fg/bg >= 4.5 (" + dark + ")");
                    TestSupport.assertTrue(onPrim >= 4.5, t.getName() + " onPrimary/primary >= 4.5 (" + dark + ")");
                    if (t.getTone() == Theme.ThemeTone.LIGHT && dark) {
                        double ps = SystemTheme.wcagContrast(pal.primary(), pal.surface());
                        TestSupport.assertTrue(ps >= 3.0, t.getName() + " cross-tone dark primary/surface >= 3.0 (got " + ps + ")");
                    }
                }
            }
        });
        TestSupport.test("ClickGUI simplification invariants (collapsed preview, no dup Search, tab guard, contextual KeyHintBar)", () -> {
            TestSupport.assertFalse(new ThemeHudPreviewWidget().isVisible(),
                    "ThemeHudPreviewWidget should default to hidden");
            try {
                String sidebar = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/gui/ClickGuiSidebar.java"));
                String themes = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/gui/ThemesPage.java"));
                String screen = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/gui/ClickGuiScreen.java"));
                TestSupport.assertFalse(sidebar.contains("\"Search (Ctrl+F)\""),
                        "ClickGuiSidebar must not duplicate Search (Ctrl+F)");
                TestSupport.assertTrue(themes.contains("return editorTab == 0 && (typingName || editingHexKey != null);"),
                        "ThemesPage.isTyping() must guard editorTab == 0");
                TestSupport.assertTrue(screen.contains("shouldShowKeyHintBar()"),
                        "ClickGuiScreen must gate KeyHintBar with shouldShowKeyHintBar()");
            } catch (IOException e) {
                throw new AssertionError("Failed to read GUI sources: " + e.getMessage(), e);
            }
        });
    }
}
