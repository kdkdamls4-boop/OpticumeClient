package dev.opticumeclient.tests;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

public final class TestRunner {
    private TestRunner() {
    }

    public static void main(String[] args) {
        TestSupport.resetTotals();

        // Phase 1: Pure math & non-bootstrapped suites
        TestSupport.runSuite("CommandFixTest", CommandFixTest::runAll);
        TestSupport.runSuite("CrystalDamageUtilTest", CrystalDamageUtilTest::runAll);
        TestSupport.runSuite("RotationManagerTest", RotationManagerTest::runAll);
        TestSupport.runSuite("CombatRotationEngineTest", CombatRotationEngineTest::runAll);
        TestSupport.runSuite("NeuroSubsystemTest", NeuroSubsystemTest::runAll);
        TestSupport.runSuite("AdaptiveAndBanStoreTest", AdaptiveAndBanStoreTest::runAll);
        TestSupport.runSuite("ProxyManagerTest", ProxyManagerTest::runAll);
        TestSupport.runSuite("UiAnimationAndEasingTest", UiAnimationAndEasingTest::runAll);
        TestSupport.runSuite("MsdfFontFaceCacheTest", MsdfFontFaceCacheTest::runAll);
        TestSupport.runSuite("ClickGuiStyleAndThemeTest", ClickGuiStyleAndThemeTest::runAll);
        TestSupport.runSuite("ThemeEditorAndModesTest", ThemeEditorAndModesTest::runAll);
        TestSupport.runSuite("TargetHudAndSdfRegressionTest", TargetHudAndSdfRegressionTest::runAll);
        TestSupport.runSuite("GuiScrollAndSnapTest", GuiScrollAndSnapTest::runAll);
        TestSupport.runSuite("ClickGuiWidgetsAndTooltipTest", ClickGuiWidgetsAndTooltipTest::runAll);
        TestSupport.runSuite("GlobalUiButtonPaletteTest", GlobalUiButtonPaletteTest::runAll);

        // Phase 2: One-time Minecraft registry bootstrap for ModuleManager/Config/Script suites
        System.out.println("[BOOT] Initializing Minecraft registries (SharedConstants + Bootstrap)...");
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestSupport.markBootstrapped();

        TestSupport.runSuite("ScriptManagerTest", ScriptManagerTest::runAll);
        TestSupport.runSuite("BpsCounterHudTest", BpsCounterHudTest::runAll);
        TestSupport.runSuite("ConfigSubsystemTest", ConfigSubsystemTest::runAll);
        TestSupport.runSuite("ConfigAutoSaveTest", ConfigAutoSaveTest::runAll);
        TestSupport.runSuite("AutoBuyConfigManagerTest", AutoBuyConfigManagerTest::runAll);
        TestSupport.runSuite("AutoBuyCustomItemTest", AutoBuyCustomItemTest::runAll);
        TestSupport.runSuite("InterfaceAndMenuCacheTest", InterfaceAndMenuCacheTest::runAll);
        TestSupport.runSuite("ModuleGridFilterCacheTest", ModuleGridFilterCacheTest::runAll);
        TestSupport.runSuite("ModuleBugfixRegressionTest", ModuleBugfixRegressionTest::runAll);
        TestSupport.runSuite("FivePartAuditRegressionTest", FivePartAuditRegressionTest::runAll);
        TestSupport.runSuite("SingleAuditRegressionTest", SingleAuditRegressionTest::runAll);
        TestSupport.runSuite("VisualPolishRegressionTest", VisualPolishRegressionTest::runAll);
        TestSupport.runSuite("DoubleSwarmFixesRegressionTest", DoubleSwarmFixesRegressionTest::runAll);
        TestSupport.runSuite("Round1RelayAuditRegressionTest", Round1RelayAuditRegressionTest::runAll);
        TestSupport.runSuite("Round3RelayAuditRegressionTest", Round3RelayAuditRegressionTest::runAll);
        TestSupport.runSuite("DesignAuditFixesRegressionTest", DesignAuditFixesRegressionTest::runAll);
        TestSupport.runSuite("OverhaulAuditFixesRegressionTest", OverhaulAuditFixesRegressionTest::runAll);
        TestSupport.runSuite("OverhaulStage2RegressionTest", OverhaulStage2RegressionTest::runAll);
        TestSupport.runSuite("DynamicIslandAndAudioTest", DynamicIslandAndAudioTest::runAll);

        int passed = TestSupport.getTotalPassed();
        int failed = TestSupport.getTotalFailed();
        System.out.printf("%n=== JAVA UNIT TESTS SUMMARY: %d passed, %d failed ===%n", passed, failed);
        System.exit(failed > 0 ? 1 : 0);
    }
}
