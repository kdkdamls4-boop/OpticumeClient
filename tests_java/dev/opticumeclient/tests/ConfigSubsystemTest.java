package dev.opticumeclient.tests;

import com.google.gson.JsonObject;
import dev.opticumeclient.client.config.ClipboardCodec;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigMigrator;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.movement.VelocityModule;
import dev.opticumeclient.client.modules.visuals.FullbrightModule;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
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
    }
}
