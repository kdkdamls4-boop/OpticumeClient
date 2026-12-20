package dev.opticumeclient.tests;

import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.ItemEntry;
import dev.opticumeclient.client.autobuy.ItemMatcher;
import dev.opticumeclient.client.autobuy.Lot;
import dev.opticumeclient.client.autobuy.Marker;
import dev.opticumeclient.client.autobuy.PriceAutoParser;
import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.combat.neuro.NeuroQuickEvaluator;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaServerController;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigPolicyStore;
import dev.opticumeclient.client.config.ConfigRecoveryManager;
import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.movement.VelocityModule;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.render.ThemeShimmerScope;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * Focused regression tests for the 20 verified Major audit bugs across
 * Themes/HUD/UI, AutoBuy, Neuro, and Config/Window Lifecycle.
 */
public final class OverhaulAuditFixesRegressionTest {
    private OverhaulAuditFixesRegressionTest() {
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

    public static void runAll() {
        TestSupport.test("Neuro: clearLastReport, non-blocking invalidateDatasetCache, and resetBotTimers", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                GruRotationModel.WeightSnapshot def = GruRotationModel.createDefaultSnapshot();
                NeuroDatasetRecorder.DatasetReadReport emptyReport =
                        new NeuroDatasetRecorder.DatasetReadReport(List.of(), 0, 0, 0, 0, 0, 0.0f);
                NeuroQuickEvaluator.evaluateAndStore("smoke.csv", emptyReport, def, def, false);
                TestSupport.assertNotNull(NeuroQuickEvaluator.getLastReport(), "report stored before clear");
                NeuroQuickEvaluator.clearLastReport();
                TestSupport.assertNull(NeuroQuickEvaluator.getLastReport(), "clearLastReport clears cached report");

                NeuroQuickEvaluator.evaluateAndStore("smoke2.csv", emptyReport, def, def, false);
                TestSupport.assertNotNull(NeuroQuickEvaluator.getLastReport(), "report stored before resetToDefaultWeights");
                GruRotationModel.getInstance().resetForTests();
                GruRotationModel.getInstance().resetToDefaultWeights();
                TestSupport.assertNull(NeuroQuickEvaluator.getLastReport(), "resetToDefaultWeights clears last report");

                try {
                    Field dirtyField = NeuroDatasetRecorder.class.getDeclaredField("datasetCacheDirty");
                    TestSupport.assertTrue(Modifier.isVolatile(dirtyField.getModifiers()),
                            "datasetCacheDirty must be volatile");
                    Method invMethod = NeuroDatasetRecorder.class.getDeclaredMethod("invalidateDatasetCache");
                    TestSupport.assertFalse(Modifier.isSynchronized(invMethod.getModifiers()),
                            "invalidateDatasetCache must not be synchronized");

                    Field tickField = NeuroArenaServerController.class.getDeclaredField("tickCounter");
                    Field strafeField = NeuroArenaServerController.class.getDeclaredField("nextStrafeSwitchTick");
                    Field attackField = NeuroArenaServerController.class.getDeclaredField("nextAttackTick");
                    Field jumpField = NeuroArenaServerController.class.getDeclaredField("nextJumpTick");
                    tickField.setAccessible(true);
                    strafeField.setAccessible(true);
                    attackField.setAccessible(true);
                    jumpField.setAccessible(true);
                    tickField.setInt(null, 123);
                    strafeField.setInt(null, 99);
                    attackField.setInt(null, 88);
                    jumpField.setInt(null, 77);

                    Method resetTimers = NeuroArenaServerController.class.getDeclaredMethod("resetBotTimers");
                    resetTimers.setAccessible(true);
                    resetTimers.invoke(null);

                    TestSupport.assertEquals(0, tickField.getInt(null), "tickCounter reset to 0");
                    TestSupport.assertEquals(20, strafeField.getInt(null), "nextStrafeSwitchTick reset to 20");
                    TestSupport.assertEquals(20, attackField.getInt(null), "nextAttackTick reset to 20");
                    TestSupport.assertEquals(30, jumpField.getInt(null), "nextJumpTick reset to 30");
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError("Reflection check failed: " + e.getMessage(), e);
                }
            });
        });

        TestSupport.test("AutoBuy: defaultPriceIfMissing=0, ALL-marker matching, null-mc guard, LORE excluded from custom NBT", () -> {
            AutoBuyConfig fresh = new AutoBuyConfig();
            TestSupport.assertEquals(0L, fresh.defaultPriceIfMissing, "defaultPriceIfMissing defaults to 0L");

            ItemEntry entry = new ItemEntry("minecraft:nether_star", "Test Star", 1_000_000L);
            entry.matchDisplayName = false;
            entry.markers.add(Marker.pbv("hw:a", "1"));
            entry.markers.add(Marker.pbv("hw:b", "2"));

            HashMap<String, String> onePbv = new HashMap<>();
            onePbv.put("hw:a", "1");
            Lot partialLot = new Lot(0, "minecraft:nether_star", "Test Star", "", "Seller", 1,
                    100L, 100L, 100, false, true, onePbv, new HashSet<>(), new HashMap<>());
            TestSupport.assertFalse(ItemMatcher.matches(entry, partialLot),
                    "lot matching only 1 of 2 markers must be rejected");

            HashMap<String, String> bothPbv = new HashMap<>();
            bothPbv.put("hw:a", "1");
            bothPbv.put("hw:b", "2");
            Lot fullLot = new Lot(0, "minecraft:nether_star", "Test Star", "", "Seller", 1,
                    100L, 100L, 100, false, true, bothPbv, new HashSet<>(), new HashMap<>());
            TestSupport.assertTrue(ItemMatcher.matches(entry, fullLot),
                    "lot matching ALL markers must be accepted");

            TestSupport.assertFalse(PriceAutoParser.canRunMarketAnalysis(null),
                    "canRunMarketAnalysis(null) must return false");

            try {
                String priceParserSrc = Files.readString(
                        Path.of("src/main/java/dev/opticumeclient/client/autobuy/PriceParser.java"));
                TestSupport.assertFalse(priceParserSrc.contains("DataComponents.LORE) != null")
                                && priceParserSrc.contains("if (!pbv.isEmpty() || !ench.isEmpty() || !custom.isEmpty())"),
                        "PriceParser must not flag LORE alone as custom NBT and checks filtered maps");
            } catch (IOException e) {
                throw new AssertionError("Failed reading PriceParser.java: " + e.getMessage(), e);
            }
        });

        TestSupport.test("Config: captureIfDirty clears stale pending recovery and saveConfig fork clears originalSource", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                ConfigRecoveryManager rm = ConfigRecoveryManager.getInstance();
                Module velocity = ModuleManager.getInstance().getModule(VelocityModule.class);
                TestSupport.assertNotNull(velocity, "Velocity present");

                // 1. captureIfDirty overwrites stale pending recovery from a previous snapshot
                TestSupport.assertTrue(cm.saveConfig("SourceCfg"), "create SourceCfg");
                ConfigPolicyStore.getInstance().setProtected("SourceCfg", true);
                velocity.setEnabled(!velocity.isEnabled());
                TestSupport.assertTrue(ConfigDirtyTracker.getInstance().isDirty(), "SourceCfg dirty");
                TestSupport.assertTrue(rm.captureIfDirty("initial"), "initial recovery written");

                // Simulate restart so hasPendingRecovery becomes true
                cm.setAutoLoadConfig("SourceCfg");
                cm.resetForTests();
                cm.init();
                TestSupport.assertTrue(rm.hasPendingRecovery(), "stale pending recovery active after restart");

                // Make new dirty edit -> captureIfDirty clears stale pending flag & updates payload
                Module velAfter = ModuleManager.getInstance().getModule(VelocityModule.class);
                velAfter.setEnabled(!velAfter.isEnabled());
                TestSupport.assertTrue(ConfigDirtyTracker.getInstance().isDirty(), "dirty after restart");
                TestSupport.assertTrue(rm.captureIfDirty("new_edit"), "new recovery snapshot captured");
                TestSupport.assertFalse(rm.hasPendingRecovery(), "captureIfDirty cleared stale hasPendingRecovery");

                // 2. Saving a protected config forks to a derived name AND clears recovery for originalSource
                TestSupport.assertTrue(cm.saveConfig("SourceCfg"), "saveConfig on protected SourceCfg forks cleanly");
                TestSupport.assertFalse("SourceCfg".equalsIgnoreCase(cm.getActiveConfigName()),
                        "protected SourceCfg forked to derived config name");
                TestSupport.assertFalse(rm.hasPendingRecovery(), "no pending recovery left after forked save");
                TestSupport.assertFalse(Files.exists(rm.getRecoveryFile().toPath()),
                        "_recovery.json for originalSource cleared after forked saveConfig");
            });
        });

        TestSupport.test("Themes & UI: cross-tone contrast, WORLD_VISUALS shimmer gate, and global screen/button mixins", () -> {
            // LIGHT-tone theme rendered in dark mode must stay dark with WCAG >= 4.5 fg/bg
            SystemTheme.PaletteSnapshot darkFromLightTone = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 1.0f,
                    0xFF2563EB, 0xFF0EA5E9, 0xFFF4F6FB, 0xFFFFFFFF, 0xFF111827, 0xFF6B7280,
                    Theme.ThemeTone.LIGHT, false
            );
            TestSupport.assertTrue(wcagLuma(darkFromLightTone.bg()) < 0.25,
                    "dark mode with LIGHT-tone theme produces dark bg");
            TestSupport.assertTrue(wcagContrast(darkFromLightTone.foreground(), darkFromLightTone.bg()) >= 4.5,
                    "dark mode with LIGHT-tone theme keeps fg/bg contrast >= 4.5");

            // Light mode primary accent must have WCAG >= 4.5 contrast against surface
            SystemTheme.PaletteSnapshot lightFromBrightPrimary = SystemTheme.computePalette(
                    ClickGuiStyle.OPTICUME, 0.0f,
                    0xFF38BDF8, 0xFF22D3EE, 0xFFF5F7FA, 0xFFFFFFFF, 0xFF111827, 0xFF6B7280,
                    Theme.ThemeTone.LIGHT, false
            );
            TestSupport.assertTrue(wcagContrast(lightFromBrightPrimary.primary(), lightFromBrightPrimary.surface()) >= 4.5,
                    "light mode primary has WCAG >= 4.5 contrast on surface");

            // ColorUtils respects ThemeShimmerScope.WORLD_VISUALS
            TestSupport.withTempGameDir(gameDir -> {
                ThemeManager tm = ThemeManager.getInstance();
                Theme prev = tm.getCurrentTheme();
                try {
                    Theme custom = new Theme("TestNoShimmer", 0xFFFF0055, 0xFF00AAFF, 0xFF101218, 0xFF181C24, 0xFFFFFFFF, 0xFF99A1B3);
                    custom.setShimmerEnabled(ThemeShimmerScope.WORLD_VISUALS, false);
                    tm.setCurrentTheme(custom);
                    int c0 = ColorUtils.getThemeColor(0, 3.0f);
                    int c1 = ColorUtils.getThemeColor(500, 3.0f);
                    TestSupport.assertEquals(c0, c1, "getThemeColor stays static when WORLD_VISUALS shimmer is disabled");
                    TestSupport.assertEquals(ColorUtils.getAccentGradient(0.0f), ColorUtils.getAccentGradient(0.5f),
                            "getAccentGradient stays static when WORLD_VISUALS shimmer is disabled");
                } finally {
                    if (prev != null) {
                        tm.setCurrentTheme(prev);
                    }
                }
            });

            try {
                String bgMixin = Files.readString(
                        Path.of("src/main/java/dev/opticumeclient/mixin/ScreenBackgroundMixin.java"));
                TestSupport.assertTrue(bgMixin.contains("extractMenuBackground")
                                && bgMixin.contains("opticume$renderThemedBackdrop"),
                        "ScreenBackgroundMixin injects extractMenuBackground via shared helper");
                TestSupport.assertTrue(bgMixin.contains("AbstractContainerScreen")
                                && !bgMixin.contains("0xFFF4F7FC"),
                        "ScreenBackgroundMixin handles container screens without milky white washout");

                String btnMixin = Files.readString(
                        Path.of("src/main/java/dev/opticumeclient/mixin/AbstractButtonMixin.java"));
                TestSupport.assertTrue(btnMixin.contains("SpriteIconButton"),
                        "AbstractButtonMixin skips SpriteIconButton");
            } catch (IOException e) {
                throw new AssertionError("Failed reading mixin source: " + e.getMessage(), e);
            }
        });
    }
}
