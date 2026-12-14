package dev.opticumeclient.tests;

import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.AutoBuyConfigManager;
import dev.opticumeclient.client.autobuy.AutoBuyPresets;
import dev.opticumeclient.client.autobuy.ItemEntry;
import dev.opticumeclient.client.autobuy.PriceAutoParser;
import dev.opticumeclient.client.autobuy.PurchaseRecord;
import dev.opticumeclient.client.config.ClipboardCodec;
import dev.opticumeclient.client.modules.other.AutoBuyModule;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class AutoBuyConfigManagerTest {
    private AutoBuyConfigManagerTest() {
    }

    public static void runAll() {
        TestSupport.test("AutoBuyConfigManager migrates legacy autobuy.json to Default and user_default", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                Path legacy = gameDir.resolve("opticumeclient").resolve("autobuy.json");
                Files.createDirectories(legacy.getParent());
                String legacyJson = """
                        {
                          "minPrice": 25000,
                          "banList": ["Scammer1"],
                          "totalSpent": 123456,
                          "entries": [
                            {
                              "itemId": "minecraft:diamond",
                              "displayName": "CustomDiamond",
                              "userAdded": true,
                              "enabled": true,
                              "maxUnitPrice": 77777
                            }
                          ]
                        }
                        """;
                Files.writeString(legacy, legacyJson, StandardCharsets.UTF_8);

                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();

                TestSupport.assertEquals("Default", mgr.getActiveProfileName(), "active profile starts at Default");
                TestSupport.assertTrue(Files.exists(gameDir.resolve("opticumeclient/autobuy/configs/Default.json")),
                        "Default.json created on migration");
                TestSupport.assertTrue(mgr.hasUserDefault(), "user_default.json created on first migration");
                TestSupport.assertTrue(cfg.ignored("Scammer1"), "legacy banList preserved");
                TestSupport.assertEquals(123456L, cfg.totalSpent, "legacy totalSpent preserved");
                TestSupport.assertTrue(cfg.entries.stream().anyMatch(e -> e.userAdded && e.maxUnitPrice == 77777L),
                        "legacy userAdded item migrated into Default");
            });
        });

        TestSupport.test("AutoBuyConfigManager profile CRUD protects Default and isolates globals", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();

                cfg.addBan("GlobalBan");
                cfg.addSpent(5000L);
                cfg.addHistory(new PurchaseRecord(System.currentTimeMillis(), "minecraft:diamond", "Diamond", "Seller", 5000L, 5000L, 1));
                cfg.minPrice = 33000L;
                AutoBuyConfig.save();

                TestSupport.assertTrue(mgr.createProfile("HW-Main", true), "create HW-Main");
                TestSupport.assertEquals("HW-Main", mgr.getActiveProfileName(), "HW-Main became active");

                ItemEntry custom = new ItemEntry("minecraft:emerald", "MyEmerald", 99000L);
                custom.userAdded = true;
                cfg.addOrUpdateUserEntry(custom);
                cfg.minPrice = 99000L;
                AutoBuyConfig.save();

                TestSupport.assertTrue(mgr.loadProfile("Default"), "switch back to Default");
                TestSupport.assertEquals(33000L, AutoBuyConfig.cfg().minPrice, "Default keeps its own minPrice");
                TestSupport.assertFalse(AutoBuyConfig.cfg().entries.stream().anyMatch(e -> "MyEmerald".equals(e.displayName)),
                        "HW-Main custom entry does not leak into Default");
                TestSupport.assertTrue(AutoBuyConfig.cfg().ignored("GlobalBan"), "global banList preserved across profile switch");
                TestSupport.assertEquals(5000L, AutoBuyConfig.cfg().totalSpent, "global totalSpent preserved across profile switch");

                TestSupport.assertFalse(mgr.deleteProfile("Default"), "Default cannot be deleted");
                TestSupport.assertFalse(mgr.renameProfile("Default", "NotDefault"), "Default cannot be renamed");
                TestSupport.assertTrue(mgr.renameProfile("HW-Main", "HW-Renamed"), "rename custom profile");
                TestSupport.assertTrue(mgr.profileExists("HW-Renamed"), "renamed profile exists");
                TestSupport.assertTrue(mgr.setAutoLoadProfile("HW-Renamed"), "set autoload profile");
                TestSupport.assertEquals("HW-Renamed", mgr.getAutoLoadProfileName(), "autoload updated");

                TestSupport.assertTrue(mgr.loadProfile("HW-Renamed"), "load renamed profile");
                TestSupport.assertTrue(mgr.deleteProfile("HW-Renamed"), "delete active custom profile");
                TestSupport.assertEquals("Default", mgr.getActiveProfileName(), "deleting active falls back to Default");
            });
        });

        TestSupport.test("AutoBuyConfigManager blocks path traversal and exports/imports OC_AB1 codes", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();

                TestSupport.assertFalse(AutoBuyConfigManager.isSafeProfileName("../outside"), "reject ../");
                TestSupport.assertFalse(AutoBuyConfigManager.isSafeProfileName("sub/dir"), "reject /");
                TestSupport.assertFalse(AutoBuyConfigManager.isSafeProfileName("sub\\dir"), "reject \\");
                TestSupport.assertFalse(mgr.createProfile("../outside", true), "create rejects traversal");
                TestSupport.assertFalse(mgr.loadProfile("../outside"), "load rejects traversal");
                TestSupport.assertFalse(mgr.deleteProfile("../outside"), "delete rejects traversal");
                TestSupport.assertFalse(Files.exists(gameDir.resolve("opticumeclient/autobuy/outside.json")),
                        "no file created outside configsDir");

                ItemEntry item = new ItemEntry("minecraft:netherite_ingot", "Netherite", 120_000L);
                item.userAdded = true;
                cfg.addOrUpdateUserEntry(item);
                String code = mgr.exportActiveProfileCode();
                TestSupport.assertTrue(code.startsWith(ClipboardCodec.AUTOBUY_PREFIX), "export uses OC_AB1: prefix");

                AutoBuyConfig.cfg().removeUserEntry(item.ensureEntryId());
                String importedName = mgr.importProfileCode(code, "SharedHW");
                TestSupport.assertEquals("SharedHW", importedName, "imported under preferred name");
                TestSupport.assertTrue(AutoBuyConfig.cfg().entries.stream().anyMatch(
                        e -> e.userAdded && "Netherite".equals(e.displayName) && e.maxUnitPrice == 120_000L),
                        "imported profile restores userAdded item and price");

                TestSupport.assertThrows(IllegalArgumentException.class,
                        () -> mgr.importProfileCode("OC_CFG1:invalid", null),
                        "rejects wrong clipboard prefix");
            });
        });

        TestSupport.test("AutoBuyPresets captures undo, avoids 40M fallback, and AutoBuyModule.pullFromConfig syncs", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();

                ItemEntry custom = new ItemEntry("minecraft:diamond_block", "KeepDiamondBlock", 222_000L);
                custom.userAdded = true;
                custom.enabled = true;
                cfg.addOrUpdateUserEntry(custom);

                // Verify WITHOUT_ANALYSIS preserves existing prices and sets 0 for unpriced items
                List<ItemEntry> applied = AutoBuyPresets.apply(AutoBuyPresets.Preset.HW_META, AutoBuyPresets.ApplyMode.WITHOUT_ANALYSIS);
                TestSupport.assertTrue(!applied.isEmpty(), "HW_META matches entries");
                TestSupport.assertTrue(mgr.hasUndoSnapshot(), "undo snapshot captured before preset");
                for (ItemEntry e : applied) {
                    TestSupport.assertTrue(e.maxUnitPrice == 0L, "WITHOUT_ANALYSIS does not inject hardcoded old wipe prices: " + e.displayName);
                }

                // Verify PriceAutoParser.applyParsedPrice with allowDefaultFallback=false never sets 40M$
                ItemEntry missing = applied.get(0);
                missing.maxUnitPrice = 0L;
                boolean updated = PriceAutoParser.applyParsedPrice(missing, -1L, cfg, false);
                TestSupport.assertFalse(updated, "missing lot returns false when allowDefaultFallback=false");
                TestSupport.assertEquals(0L, missing.maxUnitPrice, "missing lot stays at 0$ (no 40M fallback)");

                // Verify undo restores previous state including custom item enabled & price
                TestSupport.assertTrue(mgr.restoreUndoSnapshot(), "undo snapshot restored");
                ItemEntry restored = AutoBuyConfig.cfg().entries.stream()
                        .filter(e -> "KeepDiamondBlock".equals(e.displayName))
                        .findFirst().orElse(null);
                TestSupport.assertNotNull(restored, "custom item present after undo");
                TestSupport.assertTrue(restored.enabled && restored.maxUnitPrice == 222_000L, "custom item state restored");

                // Verify pullFromConfig syncs AutoBuyModule cleanly
                AutoBuyModule mod = new AutoBuyModule();
                cfg.minPrice = 77_000L;
                cfg.autoRefresh = false;
                mod.pullFromConfig(cfg);
                TestSupport.assertNear(77_000.0, mod.minPrice.getValue(), 1e-3, "pullFromConfig updates minPrice");
                TestSupport.assertFalse(mod.autoRefresh.getValue(), "pullFromConfig updates autoRefresh");
            });
        });

        TestSupport.test("AutoBuyConfig.resetForTests resets AutoBuyConfigManager without writing on saveIfLoaded", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                Path jsonPath = gameDir.resolve("opticumeclient").resolve("autobuy.json");
                Files.createDirectories(jsonPath.getParent());
                String sentinel = "{\"entries\":[]}";
                Files.writeString(jsonPath, sentinel, StandardCharsets.UTF_8);

                AutoBuyConfig.resetForTests();
                AutoBuyConfig.saveIfLoaded();
                TestSupport.assertEquals(sentinel, Files.readString(jsonPath, StandardCharsets.UTF_8),
                        "autobuy.json untouched after resetForTests");
                TestSupport.assertFalse(Files.exists(gameDir.resolve("opticumeclient/autobuy/configs/Default.json")),
                        "migration not triggered when unloaded");
            });
        });
    }
}
