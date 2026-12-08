package dev.opticumeclient.tests;

import dev.opticumeclient.client.autobuy.AutoBuyReport;
import dev.opticumeclient.client.autobuy.AutoPay;
import dev.opticumeclient.client.autobuy.PriceParser;
import dev.opticumeclient.client.command.CommandDataStore;
import dev.opticumeclient.client.command.CommandManager;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class FivePartAuditRegressionTest {
    private FivePartAuditRegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("AutoPay.parseBalance rejects word prefixes like монет/коинов/money and supports thousands", () -> {
            TestSupport.assertEquals(Long.valueOf(50_000L), AutoPay.parseBalance("Ваш баланс: 50000 монет"), "50000 монет != 50B");
            TestSupport.assertEquals(Long.valueOf(5_000L), AutoPay.parseBalance("Баланс: 5000 коинов"), "5000 коинов != 5B");
            TestSupport.assertEquals(Long.valueOf(5_000L), AutoPay.parseBalance("Balance: 5000 money"), "5000 money != 5B");
            TestSupport.assertEquals(Long.valueOf(1_500_000L), AutoPay.parseBalance("Баланс: 1.5кк"), "1.5кк");
            TestSupport.assertEquals(Long.valueOf(2_500L), AutoPay.parseBalance("Баланс: 2.5k"), "2.5k");
            TestSupport.assertEquals(Long.valueOf(1_500_000_000L), AutoPay.parseBalance("Баланс: 1.500.000 к"), "1.500.000 к");
            TestSupport.assertNull(AutoPay.parseBalance("100 баланс: нет цифр"), "ignores number before keyword");
        });

        TestSupport.test("AutoBuyReport.parseBuyPrice/SalePrice ignores suffix chars inside trailing player names", () -> {
            TestSupport.assertEquals(
                    Long.valueOf(15_000L),
                    AutoBuyReport.parseBuyPrice("Вы купили Тотем за 15 000$ у игрока Darkk"),
                    "Darkk must not trigger kk multiplier"
            );
            TestSupport.assertEquals(
                    Long.valueOf(2_500_000L),
                    AutoBuyReport.parseBuyPrice("Вы купили Тотем за 2.5кк у игрока Alex"),
                    "explicit кк suffix applies 1M multiplier"
            );
            TestSupport.assertEquals(
                    Long.valueOf(45_000L),
                    AutoBuyReport.parseSalePrice("У вас купили Сферу за 45 000$ игрок MrMilk"),
                    "MrMilk must not trigger M multiplier"
            );
        });

        TestSupport.test("PriceParser.parseTrailingPrice stops before secondary colons like expiry time", () -> {
            TestSupport.assertEquals(
                    50_000L,
                    PriceParser.parseTrailingPrice("Цена: 50 000$ | Истекает: 12:30"),
                    "must parse 50 000 instead of 30"
            );
            TestSupport.assertEquals(
                    1_250_000L,
                    PriceParser.parseTrailingPrice("Цена за 1 шт.: $1 250 000 | Продавец: Player"),
                    "parses grouped number after first colon"
            );
        });

        TestSupport.test("ModeSetting, MultiBoxSetting, and ColorSetting keep index/defaults consistent on setValue and reset", () -> {
            ModeSetting mode = new ModeSetting("Mode", "desc", "Alpha", "Alpha", "Beta", "Gamma");
            mode.setValue("Gamma");
            TestSupport.assertEquals(2, mode.getIndex(), "setValue syncs index");
            TestSupport.assertEquals("Gamma", mode.getMode(), "setValue updates mode");
            mode.reset();
            TestSupport.assertEquals(0, mode.getIndex(), "reset syncs index to default");
            TestSupport.assertEquals("Alpha", mode.getMode(), "reset restores default mode");

            MultiBoxSetting multi = new MultiBoxSetting("Opts", "desc", new String[]{"A", "B", "C"}, "A");
            multi.toggle("A");
            multi.toggle("C");
            TestSupport.assertFalse(multi.isEnabled("A"), "A toggled off");
            TestSupport.assertTrue(multi.isEnabled("C"), "C toggled on");
            multi.reset();
            TestSupport.assertTrue(multi.isEnabled("A"), "reset restores A");
            TestSupport.assertFalse(multi.isEnabled("C"), "reset clears C");

            ColorSetting color = new ColorSetting("Color", "desc", 0xFF336699, true);
            color.setFromHsb(0.15f, 0.9f, 0.8f, 180);
            color.setRainbow(true);
            color.reset();
            TestSupport.assertTrue(color.isThemeSync(), "reset restores defaultThemeSync");
            TestSupport.assertFalse(color.isRainbow(), "reset clears rainbow");
            TestSupport.assertEquals(0xFF336699, color.getStaticValue(), "reset restores static RGBA");
        });

        TestSupport.test("CommandManager translates RU-layout aliases like .е / .а / юе", () -> {
            CommandManager cm = CommandManager.getInstance();
            cm.load();
            TestSupport.assertTrue(cm.matchesCommandOrAlias("t"), "toggle alias 't' registered");
            TestSupport.assertTrue(cm.matchesCommandOrAlias("f"), "friend alias 'f' registered");
            TestSupport.assertTrue(cm.matchesCommandOrAlias("ab"), "autobuy alias 'ab' registered");
            TestSupport.assertEquals(".t aura", cm.fixPrefixLayoutForTest(".е фгкф", "."), "RU prefix+alias translated");
            TestSupport.assertEquals(".t aura", cm.fixPrefixLayoutForTest("юе фгкф", "."), "RU dot+alias translated");
            TestSupport.assertEquals("t aura", cm.maybeTranslateCommandKeywordForTest("е aura"), "RU alias keyword translated");
        });

        TestSupport.test("CommandDataStore handles JsonNull fields gracefully without poisoning loadFailed", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                Path storeFile = gameDir.resolve("opticumeclient").resolve("commands.json");
                Files.createDirectories(storeFile.getParent());
                Files.writeString(storeFile, """
                        {
                          "prefix": ".",
                          "macros": [
                            { "keyCode": 72, "keyName": null, "message": "/hub" },
                            { "keyCode": null, "keyName": "X", "message": null }
                          ],
                          "waypoints": [
                            { "name": "Base", "x": 100, "y": null, "z": -50, "color": null },
                            { "name": null, "x": 1, "y": 2, "z": 3 }
                          ]
                        }
                        """, StandardCharsets.UTF_8);
                CommandDataStore store = CommandDataStore.getInstance();
                store.ensureLoaded();
                TestSupport.assertEquals(1, store.getMacros().size(), "valid macro loaded despite JsonNull sibling");
                TestSupport.assertEquals(1, store.getWaypoints().size(), "valid waypoint loaded with fallback y/color");
                TestSupport.assertEquals(64, store.getWaypoint("Base").y(), "null y falls back to 64");
                store.setPrefix(",");
                TestSupport.assertEquals(",", store.getPrefix(), "prefix updated cleanly because loadFailed is false");
                TestSupport.assertTrue(Files.readString(storeFile, StandardCharsets.UTF_8).contains("\"prefix\": \",\""),
                        "prefix saved to commands.json");
            });
        });

        TestSupport.test("ConfigManager.deleteConfig reloads Default and prevents overwriting Default.json on save", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cfg = ConfigManager.getInstance();
                cfg.init();
                ModeSetting fovMode = new ModeSetting("TestMode", "desc", "A", "A", "B");
                TestSupport.assertTrue(cfg.saveConfig("CustomDel"), "save custom config");
                TestSupport.assertTrue(cfg.loadConfig("CustomDel"), "load custom config");
                TestSupport.assertTrue(cfg.deleteConfig("CustomDel"), "delete active custom config");
                TestSupport.assertEquals("Default", cfg.getActiveConfigName(), "active config switches back to Default");
                fovMode.setMode("B");
                cfg.saveActiveConfigQuietly();
                TestSupport.assertTrue(Files.exists(gameDir.resolve("opticumeclient").resolve("configs").resolve("Default.json")),
                        "Default.json remains intact");
            });
        });
    }
}
