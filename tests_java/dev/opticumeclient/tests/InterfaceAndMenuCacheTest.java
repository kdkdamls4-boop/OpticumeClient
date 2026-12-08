package dev.opticumeclient.tests;

import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.hud.InterfaceModule;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;

public final class InterfaceAndMenuCacheTest {
    private InterfaceAndMenuCacheTest() {
    }

    public static void runAll() {
        TestSupport.test("InterfaceModule caches widget bg overrides and invalidates cleanly on save/reset", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                InterfaceModule iface = ModuleManager.getInstance().getModule(InterfaceModule.class);
                TestSupport.assertNotNull(iface, "InterfaceModule registered");
                iface.invalidateBgOverridesCache();

                ModeSetting bgMode = iface.getSettings().stream()
                        .filter(s -> s instanceof ModeSetting && "BgMode".equals(s.getName()))
                        .map(s -> (ModeSetting) s)
                        .findFirst()
                        .orElse(null);
                TestSupport.assertNotNull(bgMode, "BgMode setting present");
                String origBgMode = bgMode.getMode();
                boolean origEnabled = iface.isEnabled();
                try {
                    iface.setEnabled(true);
                    bgMode.setMode("Жидкое стекло");

                    TestSupport.assertEquals("global", iface.getWidgetBgOverride("Watermark"), "default override is global");
                    TestSupport.assertTrue(iface.isEffectiveLiquidGlass("Watermark"), "follows global Liquid Glass");

                    iface.setWidgetBgOverride("Watermark", "solid");
                    TestSupport.assertEquals("solid", iface.getWidgetBgOverride("Watermark"), "cached override updated to solid");
                    TestSupport.assertFalse(iface.isEffectiveLiquidGlass("Watermark"), "solid override disables glass");

                    // Clear in-memory cache and ensure persisted value in menu.json is reloaded
                    iface.invalidateBgOverridesCache();
                    TestSupport.assertEquals("solid", iface.getWidgetBgOverride("Watermark"), "solid override persisted in menu.json");
                    TestSupport.assertFalse(iface.isEffectiveLiquidGlass("Watermark"), "reloaded solid override disables glass");

                    // Switch global mode to solid, override Watermark to glass
                    bgMode.setMode("Обычный");
                    TestSupport.assertFalse(iface.isEffectiveLiquidGlass("ArrayList"), "ArrayList follows global solid");
                    iface.setWidgetBgOverride("Watermark", "glass");
                    TestSupport.assertTrue(iface.isEffectiveLiquidGlass("Watermark"), "glass override enables glass");

                    // Resetting override back to global follows global mode again
                    iface.setWidgetBgOverride("Watermark", "global");
                    TestSupport.assertFalse(iface.isEffectiveLiquidGlass("Watermark"), "global override follows solid global");

                    // Resetting MenuConfigStore invalidates InterfaceModule cache too
                    iface.setWidgetBgOverride("Watermark", "glass");
                    MenuConfigStore.resetForTests();
                    // Overwrite menu.json with solid to ensure cache was truly invalidated rather than stale
                    MenuConfigStore.save(obj -> obj.addProperty("hudBg_Watermark", "solid"));
                    TestSupport.assertEquals("solid", iface.getWidgetBgOverride("Watermark"), "cache invalidated by MenuConfigStore.resetForTests()");
                } finally {
                    bgMode.setMode(origBgMode);
                    iface.setEnabled(origEnabled);
                    iface.invalidateBgOverridesCache();
                }
            });
        });
    }
}
