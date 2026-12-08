package dev.opticumeclient.tests;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.PurchaseRecord;
import dev.opticumeclient.client.config.ClipboardCodec;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigMigrator;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.hud.CustomHotbarHud;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.CriticalsModule;
import dev.opticumeclient.client.modules.combat.FakeLagModule;
import dev.opticumeclient.client.modules.combat.MaceHelperModule;
import dev.opticumeclient.client.modules.combat.OpticumeAuraModule;
import dev.opticumeclient.client.modules.combat.SpearKillModule;
import dev.opticumeclient.client.modules.combat.TickBaseModule;
import dev.opticumeclient.client.modules.movement.BlinkModule;
import dev.opticumeclient.client.modules.movement.ScaffoldModule;
import dev.opticumeclient.client.modules.movement.SnapTapModule;
import dev.opticumeclient.client.modules.movement.SprintModule;
import dev.opticumeclient.client.modules.movement.StrafeModule;
import dev.opticumeclient.client.modules.movement.TargetStrafeModule;
import dev.opticumeclient.client.modules.movement.VelocityModule;
import dev.opticumeclient.client.modules.other.AntiCheatDetectModule;
import dev.opticumeclient.client.modules.other.AntiStaffModule;
import dev.opticumeclient.client.modules.other.AutoDisableModule;
import dev.opticumeclient.client.modules.other.AutoRespawnModule;
import dev.opticumeclient.client.modules.other.FastUseModule;
import dev.opticumeclient.client.modules.other.FlagCheckModule;
import dev.opticumeclient.client.modules.other.NoRotateSetModule;
import dev.opticumeclient.client.modules.other.PacketLoggerModule;
import dev.opticumeclient.client.modules.other.PingSpoofModule;
import dev.opticumeclient.client.modules.visuals.AmbienceModule;
import dev.opticumeclient.client.modules.visuals.BetterChatModule;
import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.modules.visuals.FullbrightModule;
import dev.opticumeclient.client.modules.visuals.HitFXModule;
import dev.opticumeclient.client.modules.visuals.InterpolateF5Module;
import dev.opticumeclient.client.modules.visuals.NoBobModule;
import dev.opticumeclient.client.modules.visuals.NoFovModule;
import dev.opticumeclient.client.modules.visuals.PotionFXModule;
import dev.opticumeclient.client.modules.visuals.TargetEspModule;
import dev.opticumeclient.client.modules.visuals.TotemEffectModule;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.GroupSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.Setting;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

public final class ConfigSubsystemTest {
    private ConfigSubsystemTest() {
    }

    public static void runAll() {
        TestSupport.test("ConfigMigrator.compareFormatVersion compares semantic versions accurately", () -> {
            TestSupport.assertTrue(ConfigMigrator.compareFormatVersion("1.2.0-26.3", "1.5.5-26.3") < 0, "1.2.0 < 1.5.5");
            TestSupport.assertTrue(ConfigMigrator.compareFormatVersion("1.6.0-26.3", "1.5.5-26.3") > 0, "1.6.0 > 1.5.5");
            TestSupport.assertEquals(0, ConfigMigrator.compareFormatVersion("1.6.0-26.3", "1.6.0+mc26.3"), "ignores suffixes");
            TestSupport.assertTrue(ConfigMigrator.compareFormatVersion("1.10.0", "1.2.1") > 0, "1.10.0 > 1.2.1 numeric");
            TestSupport.assertTrue(ConfigMigrator.compareFormatVersion(null, "1.0.0") < 0, "null treated as 0.0.0");
        });

        TestSupport.test("ClipboardCodec roundtrip and rejection of malformed or oversized payloads", () -> {
            JsonObject src = new JsonObject();
            src.addProperty("name", "TestCfg");
            src.addProperty("count", 42);
            String encoded = ClipboardCodec.encode(ClipboardCodec.CONFIG_PREFIX, src);
            TestSupport.assertTrue(encoded.startsWith(ClipboardCodec.CONFIG_PREFIX), "has OC_CFG1: prefix");

            JsonObject decoded = ClipboardCodec.decode(
                    encoded, ClipboardCodec.CONFIG_PREFIX, ClipboardCodec.MAX_CONFIG_CHARS, ClipboardCodec.MAX_CONFIG_BYTES);
            TestSupport.assertEquals("TestCfg", decoded.get("name").getAsString(), "roundtrip string");
            TestSupport.assertEquals(42, decoded.get("count").getAsInt(), "roundtrip int");

            TestSupport.assertThrows(IllegalArgumentException.class,
                    () -> ClipboardCodec.decode("", ClipboardCodec.CONFIG_PREFIX, 1024, 1024),
                    "empty clipboard rejected");
            TestSupport.assertThrows(IllegalArgumentException.class,
                    () -> ClipboardCodec.decode("WRONG:abc", ClipboardCodec.CONFIG_PREFIX, 1024, 1024),
                    "wrong prefix rejected");
            TestSupport.assertThrows(IllegalArgumentException.class,
                    () -> ClipboardCodec.decode(ClipboardCodec.CONFIG_PREFIX + "!!!not_base64!!!",
                            ClipboardCodec.CONFIG_PREFIX, 1024, 1024),
                    "invalid base64 rejected");
            TestSupport.assertThrows(IllegalArgumentException.class,
                    () -> ClipboardCodec.decode(
                            ClipboardCodec.CONFIG_PREFIX + Base64.getUrlEncoder().withoutPadding()
                                    .encodeToString("[1,2,3]".getBytes(StandardCharsets.UTF_8)),
                            ClipboardCodec.CONFIG_PREFIX, 1024, 1024),
                    "JSON array instead of object rejected");

            // Zip-bomb test: highly compressible payload exceeding maxDecompressedBytes
            byte[] huge = "{\"a\":\"".concat("X".repeat(40000)).concat("\"}").getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(baos)) {
                gz.write(huge);
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            String zipBomb = ClipboardCodec.THEME_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray());
            TestSupport.assertTrue(zipBomb.length() < ClipboardCodec.MAX_THEME_CHARS, "compressed bomb fits char limit");
            TestSupport.assertThrows(IllegalArgumentException.class,
                    () -> ClipboardCodec.decode(zipBomb, ClipboardCodec.THEME_PREFIX,
                            ClipboardCodec.MAX_THEME_CHARS, ClipboardCodec.MAX_THEME_BYTES),
                    "bounded gunzip rejects zip-bomb exceeding 32 KB");
        });

        TestSupport.test("ConfigManager saves, restores baseline on switch, exports/imports Base64, and protects presets", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ModuleManager mm = ModuleManager.getInstance();
                Module fullbright = mm.getModule(FullbrightModule.class);
                Module velocity = mm.getModule(VelocityModule.class);
                TestSupport.assertNotNull(fullbright, "Fullbright present");
                TestSupport.assertNotNull(velocity, "Velocity present");

                boolean origFb = fullbright.isEnabled();
                boolean origVel = velocity.isEnabled();
                try {
                    ConfigManager cm = ConfigManager.getInstance();
                    cm.init();

                    List<String> configs = cm.listConfigs();
                    TestSupport.assertTrue(configs.contains("Default"), "Default preset created");
                    TestSupport.assertTrue(configs.contains("FunTime"), "FunTime preset created");
                    TestSupport.assertTrue(configs.contains("ReallyWorld"), "ReallyWorld preset created");

                    fullbright.setEnabled(false);
                    velocity.setEnabled(true);
                    TestSupport.assertTrue(cm.saveConfig("NightProfile"), "custom config saved");
                    TestSupport.assertEquals("NightProfile", cm.getActiveConfigName(), "active config updated");

                    // Switching back to Default must reset modified modules to baseline
                    TestSupport.assertTrue(cm.loadConfig("Default"), "loaded Default");
                    TestSupport.assertTrue(fullbright.isEnabled(), "baseline restored Fullbright=true");
                    TestSupport.assertFalse(velocity.isEnabled(), "baseline reset Velocity=false");

                    // Reload NightProfile restores custom module state
                    TestSupport.assertTrue(cm.loadConfig("NightProfile"), "reloaded NightProfile");
                    TestSupport.assertFalse(fullbright.isEnabled(), "NightProfile restored Fullbright=false");
                    TestSupport.assertTrue(velocity.isEnabled(), "NightProfile restored Velocity=true");

                    // Export & import Base64 code with collision-free naming
                    String code = cm.exportActiveConfigCode();
                    cm.loadConfig("Default");
                    String imp1 = cm.importConfigCode(code, "SharedCfg");
                    TestSupport.assertEquals("SharedCfg", imp1, "imported under preferred name");
                    TestSupport.assertTrue(velocity.isEnabled(), "imported state applied");

                    String imp2 = cm.importConfigCode(code, "SharedCfg");
                    TestSupport.assertEquals("SharedCfg 2", imp2, "duplicate import auto-suffixes");

                    TestSupport.assertFalse(cm.deleteConfig("FunTime"), "built-in preset cannot be deleted");
                    TestSupport.assertTrue(cm.deleteConfig("NightProfile"), "custom config deleted");
                } finally {
                    fullbright.setEnabled(origFb);
                    velocity.setEnabled(origVel);
                }
            });
        });

        TestSupport.test("ThemeManager Base64 export/import preserves colors and validates required fields", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ThemeManager tm = ThemeManager.getInstance();
                Theme custom = tm.createCustomTheme("MidnightOcean");
                TestSupport.assertNotNull(custom, "custom theme created");
                custom.setElementColor(Theme.KEY_PRIMARY, 0xFF112233);
                custom.setElementColor(Theme.KEY_SECONDARY, 0xFF445566);

                String code = tm.exportThemeCode(custom);
                TestSupport.assertTrue(code.startsWith(ClipboardCodec.THEME_PREFIX), "theme code prefix");

                Theme imported = tm.importThemeCode(code);
                TestSupport.assertNotNull(imported, "imported theme non-null");
                TestSupport.assertFalse("MidnightOcean".equals(imported.getName()), "unique imported theme name");
                TestSupport.assertEquals(0xFF112233, imported.getPrimaryColor(), "Primary color preserved");
                TestSupport.assertEquals(0xFF445566, imported.getSecondaryColor(), "Secondary color preserved");

                JsonObject missingPrimary = new JsonObject();
                missingPrimary.addProperty("name", "Bad");
                missingPrimary.addProperty(Theme.KEY_SECONDARY, "#FF00FF00");
                String badCode = ClipboardCodec.encode(ClipboardCodec.THEME_PREFIX, missingPrimary);
                TestSupport.assertThrows(IllegalArgumentException.class,
                        () -> tm.importThemeCode(badCode),
                        "missing Primary color rejected");
            });
        });

        TestSupport.test("ServerAutoConfigManager matches wildcards, auto-switches, dedupes subservers, and restores on disconnect", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                cm.loadConfig("Default");

                TestSupport.assertEquals("mc.funtime.su", ServerAutoConfigManager.normalizeHost("MC.FunTime.SU:25565"), "strip port");
                TestSupport.assertEquals("::1", ServerAutoConfigManager.normalizeHost("[::1]:25565"), "IPv6 bracket host");
                TestSupport.assertTrue(ServerAutoConfigManager.matchesPattern("*funtime*", "play.funtime.su:25565"), "wildcard match");
                TestSupport.assertTrue(ServerAutoConfigManager.matchesPattern("127.0.0.?", "127.0.0.1:25565"), "? wildcard match");

                ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
                String switched = sac.onServerJoin("play.funtime.su:25565");
                TestSupport.assertEquals("FunTime", switched, "auto-switched to FunTime");
                TestSupport.assertEquals("FunTime", cm.getActiveConfigName(), "active config changed to FunTime");
                TestSupport.assertTrue(sac.isAutoSwitchedActive(), "auto-switch flag active");

                // Repeat JOIN on same normalized host (Bungee/Velocity subserver switch) must be ignored
                TestSupport.assertNull(sac.onServerJoin("PLAY.FUNTIME.SU"), "duplicate JOIN ignored");

                // Disconnect restores previous Default config
                String restored = sac.onServerDisconnect();
                TestSupport.assertEquals("Default", restored, "restored Default on disconnect");
                TestSupport.assertEquals("Default", cm.getActiveConfigName(), "active config reverted to Default");
                TestSupport.assertFalse(sac.isAutoSwitchedActive(), "auto-switch flag cleared");

                // Custom mapping takes precedence and persists across reload
                TestSupport.assertTrue(sac.setRule("arena.example.net", "MaxFPS"), "custom rule saved");
                sac.resetForTests();
                ServerAutoConfigManager.ServerMapping found = sac.findMatchingRule("arena.example.net:25565");
                TestSupport.assertNotNull(found, "custom rule reloaded from disk");
                TestSupport.assertEquals("MaxFPS", found.configName(), "custom rule points to MaxFPS");
                TestSupport.assertTrue(sac.removeRule("arena.example.net"), "custom rule removed");
            });
        });

        TestSupport.test("ConfigManager upgrades legacy-version config file in place without file-lock failure", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();

                Path cfgFile = gameDir.resolve("opticumeclient").resolve("configs").resolve("LegacyProfile.json");
                Files.createDirectories(cfgFile.getParent());
                Files.writeString(cfgFile, "{\"version\":\"1.5.5-26.3\",\"modules\":{}}", StandardCharsets.UTF_8);

                TestSupport.assertTrue(cm.loadConfig("LegacyProfile"), "loadConfig succeeds for legacy version");
                String updatedJson = Files.readString(cfgFile, StandardCharsets.UTF_8);
                JsonObject updatedObj = JsonParser.parseString(updatedJson).getAsJsonObject();
                TestSupport.assertEquals("1.6.0-26.3", updatedObj.get("version").getAsString(),
                        "legacy config file rewritten to 1.6.0-26.3 on disk");
            });
        });

        TestSupport.test("CustomHotbar Slot Numbers migrates legacy boolean settings and supports Full Slot mode", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();

                CustomHotbarHud hotbar = ModuleManager.getInstance().getModule(CustomHotbarHud.class);
                TestSupport.assertNotNull(hotbar, "CustomHotbarHud registered");
                ModeSetting slotSetting = hotbar.getSettings().stream()
                        .filter(s -> s instanceof ModeSetting && "Slot Numbers".equals(s.getName()))
                        .map(s -> (ModeSetting) s)
                        .findFirst()
                        .orElse(null);
                TestSupport.assertNotNull(slotSetting, "Slot Numbers ModeSetting present");

                Path legacyTrue = gameDir.resolve("opticumeclient").resolve("configs").resolve("SlotTrue.json");
                Files.createDirectories(legacyTrue.getParent());
                Files.writeString(legacyTrue,
                        "{\"version\":\"1.6.0-26.3\",\"modules\":{\"CustomHotbar\":{\"enabled\":true,\"settings\":{\"Slot Numbers\":true}}}}",
                        StandardCharsets.UTF_8);
                TestSupport.assertTrue(cm.loadConfig("SlotTrue"), "SlotTrue loads cleanly");
                TestSupport.assertEquals("Corner", slotSetting.getMode(), "legacy boolean true maps to Corner");

                Path fullSlotCfg = gameDir.resolve("opticumeclient").resolve("configs").resolve("SlotFull.json");
                Files.writeString(fullSlotCfg,
                        "{\"version\":\"1.6.0-26.3\",\"modules\":{\"CustomHotbar\":{\"enabled\":true,\"settings\":{\"Slot Numbers\":\"Full Slot\"}}}}",
                        StandardCharsets.UTF_8);
                TestSupport.assertTrue(cm.loadConfig("SlotFull"), "SlotFull loads cleanly");
                TestSupport.assertEquals("Full Slot", slotSetting.getMode(), "Full Slot mode preserved");
            });
        });

        TestSupport.test("Built-in LiquidCloud-inspired presets, auto-config rules, and partial module loading work cleanly", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ModuleManager mm = ModuleManager.getInstance();
                Module fullbright = mm.getModule(FullbrightModule.class);
                Module velocity = mm.getModule(VelocityModule.class);
                TestSupport.assertNotNull(fullbright, "Fullbright present");
                TestSupport.assertNotNull(velocity, "Velocity present");
                boolean origFb = fullbright.isEnabled();
                boolean origVel = velocity.isEnabled();
                try {
                    ConfigManager cm = ConfigManager.getInstance();
                    cm.init();

                    List<String> configs = cm.listConfigs();
                    for (String expected : List.of("SpookyTime", "Grim", "Polar", "Matrix", "Hypixel")) {
                        TestSupport.assertTrue(configs.contains(expected), expected + " built-in preset created");
                        TestSupport.assertFalse(cm.deleteConfig(expected), expected + " preset protected from deletion");
                    }

                    ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
                    TestSupport.assertEquals("SpookyTime", sac.onServerJoin("play.spookytime.net:25565"),
                            "spookytime auto-switches to SpookyTime");
                    sac.onServerDisconnect();
                    TestSupport.assertEquals("Hypixel", sac.onServerJoin("mc.hypixel.net"),
                            "hypixel auto-switches to Hypixel");
                    sac.onServerDisconnect();

                    // Partial module loading must only touch requested modules and keep current theme/active config intact
                    cm.loadConfig("Default");
                    fullbright.setEnabled(false);
                    velocity.setEnabled(true);
                    TestSupport.assertTrue(cm.saveConfig("PartialSrc"), "saved PartialSrc");

                    cm.loadConfig("Default");
                    ThemeManager.getInstance().setThemeByName("Wexside Ice");
                    fullbright.setEnabled(true);
                    velocity.setEnabled(false);

                    ConfigManager.PartialLoadResult res = cm.loadConfigModules("PartialSrc", List.of("Velocity", "NonExistentMod"));
                    TestSupport.assertTrue(res.configFound(), "PartialSrc found");
                    TestSupport.assertEquals(List.of("Velocity"), res.loadedModules(), "Velocity loaded selectively");
                    TestSupport.assertEquals(List.of("NonExistentMod"), res.missingModules(), "missing module reported");
                    TestSupport.assertTrue(velocity.isEnabled(), "Velocity enabled by partial load");
                    TestSupport.assertTrue(fullbright.isEnabled(), "Fullbright left untouched");
                    TestSupport.assertEquals("Default", cm.getActiveConfigName(), "active config stays Default");
                    TestSupport.assertEquals("Wexside Ice", ThemeManager.getInstance().getCurrentTheme().getName(),
                            "theme stays untouched");
                } finally {
                    fullbright.setEnabled(origFb);
                    velocity.setEnabled(origVel);
                }
            });
        });

        TestSupport.test("All 25 new modules and 3 upgraded modules register and serialize settings cleanly", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ModuleManager mm = ModuleManager.getInstance();
                List<Class<? extends Module>> newClasses = List.of(
                        CriticalsModule.class, FakeLagModule.class, TickBaseModule.class, SpearKillModule.class,
                        TargetStrafeModule.class, StrafeModule.class, SnapTapModule.class, ScaffoldModule.class, BlinkModule.class,
                        AutoRespawnModule.class, FastUseModule.class, NoRotateSetModule.class,
                        AntiCheatDetectModule.class, FlagCheckModule.class, AutoDisableModule.class,
                        AntiStaffModule.class, PingSpoofModule.class, PacketLoggerModule.class,
                        BetterInventoryModule.class, NoFovModule.class, NoBobModule.class,
                        PotionFXModule.class, TotemEffectModule.class, HitFXModule.class, BetterChatModule.class
                );
                for (Class<? extends Module> cls : newClasses) {
                    Module m = mm.getModule(cls);
                    TestSupport.assertNotNull(m, cls.getSimpleName() + " registered");
                    TestSupport.assertFalse(m.getSettings().isEmpty(), cls.getSimpleName() + " has settings");
                }

                MaceHelperModule mace = mm.getModule(MaceHelperModule.class);
                TestSupport.assertNotNull(mace, "MaceHelper registered");
                ModeSetting maceMode = mace.getSettings().stream()
                        .filter(s -> s instanceof ModeSetting && "Mode".equals(s.getName()))
                        .map(s -> (ModeSetting) s).findFirst().orElse(null);
                TestSupport.assertNotNull(maceMode, "MaceHelper Mode present");
                TestSupport.assertTrue(maceMode.getModes().contains("MaceKill"), "MaceHelper includes MaceKill mode");

                SprintModule sprint = mm.getModule(SprintModule.class);
                TestSupport.assertNotNull(sprint, "Sprint registered");
                TestSupport.assertTrue(sprint.getSettings().stream().anyMatch(s -> "KeepSprintMotion".equals(s.getName())),
                        "Sprint includes KeepSprintMotion");

                InterpolateF5Module f5 = mm.getModule(InterpolateF5Module.class);
                TestSupport.assertNotNull(f5, "InterpolateF5 registered");
                ModeSetting camMode = f5.getSettings().stream()
                        .filter(s -> s instanceof ModeSetting && "Mode".equals(s.getName()))
                        .map(s -> (ModeSetting) s).findFirst().orElse(null);
                TestSupport.assertNotNull(camMode, "InterpolateF5 Mode present");
                TestSupport.assertTrue(camMode.getModes().contains("Spring 3D"), "InterpolateF5 includes Spring 3D mode");

                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                TestSupport.assertTrue(cm.saveConfig("NewModulesRoundTrip"), "config save with all 142 modules succeeds");
                TestSupport.assertTrue(cm.loadConfig("NewModulesRoundTrip"), "config load with all 142 modules succeeds");
            });
        });

        TestSupport.test("AutoBuyConfig concurrent addBan, addHistory, addSpent, and save never throws CME or corrupts JSON", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                int threads = 4;
                int iterations = 60;
                CountDownLatch startGate = new CountDownLatch(1);
                CountDownLatch doneGate = new CountDownLatch(threads);
                AtomicReference<Throwable> firstError = new AtomicReference<>();
                List<Thread> workers = new ArrayList<>();

                for (int t = 0; t < threads; t++) {
                    final int tid = t;
                    Thread worker = new Thread(() -> {
                        try {
                            startGate.await();
                            for (int i = 0; i < iterations; i++) {
                                String nick = "Griefer_" + tid + "_" + i;
                                cfg.addBan(nick);
                                cfg.ignored(nick);
                                cfg.addHistory(new PurchaseRecord(
                                        System.currentTimeMillis(), "minecraft:diamond", "Diamond", nick, 1000L, 1000L, 1));
                                cfg.addSpent(1000L);
                                AutoBuyConfig.save();
                            }
                        } catch (Throwable err) {
                            firstError.compareAndSet(null, err);
                        } finally {
                            doneGate.countDown();
                        }
                    }, "AutoBuyStress-" + tid);
                    workers.add(worker);
                    worker.start();
                }

                startGate.countDown();
                TestSupport.assertTrue(doneGate.await(30, TimeUnit.SECONDS), "concurrent AutoBuyConfig workers finished in time");
                if (firstError.get() != null) {
                    throw new AssertionError("Concurrent AutoBuyConfig operation failed", firstError.get());
                }

                Path jsonPath = gameDir.resolve("opticumeclient").resolve("autobuy.json");
                TestSupport.assertTrue(Files.exists(jsonPath), "autobuy.json written atomically");
                String raw = Files.readString(jsonPath, StandardCharsets.UTF_8);
                JsonObject parsed = JsonParser.parseString(raw).getAsJsonObject();
                TestSupport.assertTrue(parsed.has("banList") && parsed.getAsJsonArray("banList").size() > 0,
                        "banList persisted cleanly");
                TestSupport.assertTrue(parsed.has("history") && parsed.getAsJsonArray("history").size() > 0,
                        "history persisted cleanly");
            });
        });

        TestSupport.test("AutoBuyConfig.saveIfLoaded does not overwrite autobuy.json when unloaded or after resetForTests", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                Path jsonPath = gameDir.resolve("opticumeclient").resolve("autobuy.json");
                Files.createDirectories(jsonPath.getParent());
                String sentinel = "{\"entries\":[{\"itemId\":\"minecraft:diamond\",\"displayName\":\"KeepMe\",\"enabled\":true,\"maxUnitPrice\":9999}],\"banList\":[\"ExistingBan\"]}";
                Files.writeString(jsonPath, sentinel, StandardCharsets.UTF_8);

                AutoBuyConfig.resetForTests();
                AutoBuyConfig.saveIfLoaded();
                TestSupport.assertEquals(sentinel, Files.readString(jsonPath, StandardCharsets.UTF_8),
                        "saveIfLoaded after resetForTests must not overwrite existing autobuy.json");

                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                cfg.addBan("LoadedBan");
                AutoBuyConfig.saveIfLoaded();
                String afterLoadedSave = Files.readString(jsonPath, StandardCharsets.UTF_8);
                TestSupport.assertTrue(afterLoadedSave.contains("LoadedBan"),
                        "saveIfLoaded persists changes when loadedOnce is true");

                Files.writeString(jsonPath, sentinel, StandardCharsets.UTF_8);
                AutoBuyConfig.resetForTests();
                AutoBuyConfig.saveIfLoaded();
                TestSupport.assertEquals(sentinel, Files.readString(jsonPath, StandardCharsets.UTF_8),
                        "saveIfLoaded after second resetForTests must remain a no-op");
            });
        });

        TestSupport.test("GroupSetting visibility/reset and 100% legacy flat JSON compatibility for grouped modules", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                // 1. Unit checks for GroupSetting visibility & recursive reset
                BooleanSetting gate = new BooleanSetting("Gate", "gate", false);
                BooleanSetting childA = new BooleanSetting("ChildA", "a", false).visibleWhen(gate::isEnabled);
                NumberSetting childNum = new NumberSetting("ChildNum", "n", 10.0, 0.0, 50.0, 1.0).visibleWhen(gate::isEnabled);
                GroupSetting grp = new GroupSetting("TestGroup", "desc", false, childA, childNum);

                TestSupport.assertFalse(grp.isVisible(), "GroupSetting hidden when all children are invisible");
                gate.setValue(true);
                TestSupport.assertTrue(grp.isVisible(), "GroupSetting visible once a child becomes visible");
                childA.setValue(true);
                childNum.setValueClamped(42.0);
                grp.reset();
                TestSupport.assertFalse(childA.isEnabled(), "GroupSetting.reset resets child boolean");
                TestSupport.assertNear(10.0, childNum.getValue(), 1e-6, "GroupSetting.reset resets child number");

                // 2. Verify grouped modules expose flat settings for serialization & search
                ModuleManager mm = ModuleManager.getInstance();
                OpticumeAuraModule aura = mm.getModule(OpticumeAuraModule.class);
                TargetEspModule targetEsp = mm.getModule(TargetEspModule.class);
                AmbienceModule ambience = mm.getModule(AmbienceModule.class);
                TestSupport.assertNotNull(aura, "OpticumeAura present");
                TestSupport.assertNotNull(targetEsp, "TargetESP present");
                TestSupport.assertNotNull(ambience, "Ambience present");
                TestSupport.assertEquals(26, aura.getFlatSettings().size(), "OpticumeAura has 26 flat settings");
                TestSupport.assertEquals(26, targetEsp.getFlatSettings().size(), "TargetESP has 26 flat settings");
                TestSupport.assertEquals(67, ambience.getFlatSettings().size(), "Ambience has 67 flat settings");
                TestSupport.assertTrue(aura.getFlatSettings() == aura.getFlatSettings(), "getFlatSettings returns cached list");

                // 3. Load legacy flat JSON (without group wrappers) into grouped modules
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();

                Path legacyFlat = gameDir.resolve("opticumeclient").resolve("configs").resolve("LegacyFlatGrouped.json");
                Files.createDirectories(legacyFlat.getParent());
                String flatJson = """
                        {
                          "client": "OpticumeClient",
                          "version": "1.6.0-26.3",
                          "modules": {
                            "OpticumeAura": {
                              "enabled": true,
                              "settings": {
                                "Preset": "Custom",
                                "FOV": 115.0,
                                "AttackRange": 4.25,
                                "ThroughWalls": true
                              }
                            },
                            "TargetESP": {
                              "enabled": false,
                              "settings": {
                                "Отображение цели": "Карты",
                                "Кол-во карт": 7.0,
                                "Красный при ударе": false
                              }
                            },
                            "Ambience": {
                              "enabled": true,
                              "settings": {
                                "Custom Time": true,
                                "Time Ticks": 6000.0,
                                "Atmosphere": true,
                                "Fog Density": 0.025
                              }
                            }
                          }
                        }
                        """;
                Files.writeString(legacyFlat, flatJson, StandardCharsets.UTF_8);

                TestSupport.assertTrue(cm.loadConfig("LegacyFlatGrouped"), "legacy flat config loads into grouped modules");
                TestSupport.assertTrue(aura.isEnabled(), "OpticumeAura enabled from flat JSON");
                TestSupport.assertTrue(findBool(aura, "ThroughWalls"), "nested ThroughWalls restored from flat JSON");
                TestSupport.assertNear(115.0, findNum(aura, "FOV"), 1e-4, "nested FOV restored from flat JSON");
                TestSupport.assertNear(4.25, findNum(aura, "AttackRange"), 1e-4, "nested AttackRange restored from flat JSON");
                TestSupport.assertNear(7.0, findNum(targetEsp, "Кол-во карт"), 1e-4, "nested TargetESP setting restored");
                TestSupport.assertTrue(ambience.isEnabled(), "Ambience enabled from flat JSON");
                TestSupport.assertNear(0.025, findNum(ambience, "Fog Density"), 1e-4, "nested Atmosphere Fog Density restored");

                // 4. Save back and verify saved JSON keeps flat settings structure & round-trips cleanly
                TestSupport.assertTrue(cm.saveConfig("SavedFromGrouped"), "saveConfig from grouped modules succeeds");
                Path savedPath = gameDir.resolve("opticumeclient").resolve("configs").resolve("SavedFromGrouped.json");
                JsonObject savedObj = JsonParser.parseString(Files.readString(savedPath, StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject auraSettings = savedObj.getAsJsonObject("modules").getAsJsonObject("OpticumeAura").getAsJsonObject("settings");
                TestSupport.assertTrue(auraSettings.has("FOV") && auraSettings.has("ThroughWalls"),
                        "serialized JSON keeps flat setting keys");
                TestSupport.assertFalse(auraSettings.has("Aim & Rotation"),
                        "GroupSetting wrapper is NOT written as a JSON setting key");

                // Switch to Default -> baseline resets grouped settings, then reload SavedFromGrouped
                TestSupport.assertTrue(cm.loadConfig("Default"), "switch back to Default");
                TestSupport.assertFalse(findBool(aura, "ThroughWalls"), "Default resets nested ThroughWalls");
                TestSupport.assertTrue(cm.loadConfig("SavedFromGrouped"), "reload SavedFromGrouped");
                TestSupport.assertTrue(findBool(aura, "ThroughWalls"), "round-trip restores nested ThroughWalls");
                TestSupport.assertNear(115.0, findNum(aura, "FOV"), 1e-4, "round-trip restores nested FOV");

                // 5. Verify HudManager widget-to-module mapping for mismatched widget names
                HudManager hm = HudManager.getInstance();
                Module tabOwner = hm.resolveOwnerModule(hm.getWidget("TabList"));
                Module bpsOwner = hm.resolveOwnerModule(hm.getWidget("BPS Graph"));
                Module radarOwner = hm.resolveOwnerModule(hm.getWidget("2D Radar"));
                TestSupport.assertNotNull(tabOwner, "TabList resolves to BetterTab");
                TestSupport.assertEquals("BetterTab", tabOwner.getName(), "TabList owner name");
                TestSupport.assertNotNull(bpsOwner, "BPS Graph resolves to BPSGraph");
                TestSupport.assertEquals("BPSGraph", bpsOwner.getName(), "BPS Graph owner name");
                TestSupport.assertNotNull(radarOwner, "2D Radar resolves to Radar");
                TestSupport.assertEquals("Radar", radarOwner.getName(), "2D Radar owner name");
            });
        });
    }

    private static double findNum(Module m, String settingName) {
        for (Setting<?> s : m.getFlatSettings()) {
            if (s instanceof NumberSetting ns && settingName.equals(s.getName())) {
                return ns.getValue();
            }
        }
        throw new AssertionError("Missing NumberSetting '" + settingName + "' in " + m.getName());
    }

    private static boolean findBool(Module m, String settingName) {
        for (Setting<?> s : m.getFlatSettings()) {
            if (s instanceof BooleanSetting bs && settingName.equals(s.getName())) {
                return bs.isEnabled();
            }
        }
        throw new AssertionError("Missing BooleanSetting '" + settingName + "' in " + m.getName());
    }
}
