package dev.opticumeclient.tests;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.autobuy.AutoBuyReport;
import dev.opticumeclient.client.autobuy.PriceParser;
import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.BotSessionManager;
import dev.opticumeclient.client.command.CommandManager;
import dev.opticumeclient.client.modules.optimization.OptimizationCoordinator;
import dev.opticumeclient.client.services.auth.MicrosoftOAuthService;
import dev.opticumeclient.client.services.network.ProxyManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DoubleSwarmFixesRegressionTest {
    private DoubleSwarmFixesRegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("CommandManager preserves Russian arguments when translating command or prefix", () -> {
            CommandManager cm = CommandManager.getInstance();
            TestSupport.assertEquals(".way Дом", cm.normalizeIncomingCommand(".цфн Дом", "."),
                    "Russian args must not be transliterated for .цфн");
            TestSupport.assertEquals(".way Дом", cm.normalizeIncomingCommand("юцфн Дом", "."),
                    "Russian args must not be transliterated for юцфн");
            TestSupport.assertEquals(".help", cm.normalizeIncomingCommand(".рудз", "."),
                    "Single token Russian command must translate");
        });

        TestSupport.test("AutoBuyReport.parseMoneyString handles thousands commas and decimals", () -> {
            TestSupport.assertEquals(Long.valueOf(1_000_000L), AutoBuyReport.parseMoneyString("1,000", "k"),
                    "1,000k must parse as 1_000_000");
            TestSupport.assertEquals(Long.valueOf(1_234_567_000L), AutoBuyReport.parseMoneyString("1,234,567", "k"),
                    "1,234,567k must parse without NFE");
            TestSupport.assertEquals(Long.valueOf(100L), AutoBuyReport.parseMoneyString("100.5$", null),
                    "100.5$ must truncate decimal part instead of 1005");
            TestSupport.assertEquals(Long.valueOf(2_500_000L), AutoBuyReport.parseMoneyString("2.5", "m"),
                    "2.5m must parse as 2_500_000");
            TestSupport.assertEquals(Long.valueOf(100L), AutoBuyReport.parseMoneyString("100,50", null),
                    "100,50 must parse as 100");
        });

        TestSupport.test("PriceParser.parseTrailingPrice handles suffixes and decimals", () -> {
            TestSupport.assertEquals(500_000L, PriceParser.parseTrailingPrice("Цена: 500к"),
                    "500к must parse as 500_000");
            TestSupport.assertEquals(1_250L, PriceParser.parseTrailingPrice("Цена: 1 250.50$"),
                    "1 250.50$ must parse as 1250");
            TestSupport.assertEquals(100_000L, PriceParser.parseTrailingPrice("Цена: $100k"),
                    "$100k must parse as 100_000");
        });

        TestSupport.test("MicrosoftOAuthService.isAllowedAuthUrl enforces https Microsoft/Live allowlist", () -> {
            TestSupport.assertTrue(MicrosoftOAuthService.isAllowedAuthUrl("https://www.microsoft.com/link"),
                    "www.microsoft.com must be allowed");
            TestSupport.assertTrue(MicrosoftOAuthService.isAllowedAuthUrl("https://login.live.com/oauth20_authorize.srf"),
                    "login.live.com must be allowed");
            TestSupport.assertTrue(MicrosoftOAuthService.isAllowedAuthUrl("https://login.microsoftonline.com/consumers/oauth2/v2.0/token"),
                    "login.microsoftonline.com must be allowed");
            TestSupport.assertFalse(MicrosoftOAuthService.isAllowedAuthUrl("http://microsoft.com/link"),
                    "Plain http must be rejected");
            TestSupport.assertFalse(MicrosoftOAuthService.isAllowedAuthUrl("file:///etc/passwd"),
                    "file:// URI must be rejected");
            TestSupport.assertFalse(MicrosoftOAuthService.isAllowedAuthUrl("https://evil.com/?microsoft.com"),
                    "Foreign domain with microsoft.com in query must be rejected");
            TestSupport.assertFalse(MicrosoftOAuthService.isAllowedAuthUrl("https://microsoft.com.evil.com/"),
                    "Suffix spoofing domain must be rejected");
            TestSupport.assertFalse(MicrosoftOAuthService.isAllowedAuthUrl("cmd.exe & calc"),
                    "Command injection string must be rejected");
        });

        TestSupport.test("ProxyManager.load handles invalid ProxyType gracefully while preserving fail-closed on active row", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ProxyManager pm = ProxyManager.getInstance();
                try {
                    Path dir = gameDir.resolve("opticumeclient");
                    Files.createDirectories(dir);
                    Path proxiesFile = dir.resolve("proxies.json");

                    // Row 0 has unknown ProxyType, Row 1 is valid & active -> must load Row 1 without crashing
                    Files.writeString(proxiesFile,
                            "{\"enabled\": true, \"activeIndex\": 1, \"proxies\": [" +
                                    "{\"type\": \"BOGUS_TYPE\", \"host\": \"1.2.3.4\", \"port\": 1080}," +
                                    "{\"type\": \"SOCKS5\", \"host\": \"127.0.0.1\", \"port\": 1080}" +
                                    "]}",
                            StandardCharsets.UTF_8);
                    pm.resetForTests();
                    TestSupport.assertFalse(pm.hasLoadFailure(), "Valid active row must load when another row has unknown ProxyType");
                    TestSupport.assertEquals(1, pm.getProxies().size(), "Only valid proxy row should be loaded");

                    // Row 0 has unknown ProxyType AND is selected -> must fail closed
                    Files.writeString(proxiesFile,
                            "{\"enabled\": true, \"activeIndex\": 0, \"proxies\": [" +
                                    "{\"type\": \"BOGUS_TYPE\", \"host\": \"1.2.3.4\", \"port\": 1080}," +
                                    "{\"type\": \"SOCKS5\", \"host\": \"127.0.0.1\", \"port\": 1080}" +
                                    "]}",
                            StandardCharsets.UTF_8);
                    pm.resetForTests();
                    TestSupport.assertTrue(pm.hasLoadFailure(), "Selected row with unknown ProxyType must fail closed");

                    TestSupport.assertTrue(ProxyManager.isValidSocks5FieldLength(255), "Length 255 must be valid");
                    TestSupport.assertFalse(ProxyManager.isValidSocks5FieldLength(256), "Length 256 must be rejected");
                } finally {
                    pm.resetForTests();
                }
            });
        });

        TestSupport.test("BotSessionManager never writes plaintext password and migrates legacy bots.json", () -> {
            Path tempFile = null;
            String testNick = "RegTestBot01";
            BotSessionManager bsm = BotSessionManager.getInstance();
            try {
                tempFile = Files.createTempFile("opticume_bots_test_", ".json");
                // Legacy JSON with plaintext password
                Files.writeString(tempFile,
                        "[{\"name\":\"" + testNick + "\",\"ip\":\"localhost:25565\",\"password\":\"SecretPass123!\",\"autoReconnect\":false}]",
                        StandardCharsets.UTF_8);
                bsm.loadFromPath(tempFile, true);
                BotSession loaded = bsm.getBot(testNick);
                TestSupport.assertTrue(loaded != null, "Bot profile should be loaded");
                TestSupport.assertEquals("SecretPass123!", loaded.getPassword(),
                        "Password should be kept in memory after migration");

                String migratedJson = Files.readString(tempFile, StandardCharsets.UTF_8);
                TestSupport.assertFalse(migratedJson.contains("SecretPass123!"),
                        "Migrated bots.json must never contain plaintext password");
                JsonArray arr = JsonParser.parseString(migratedJson).getAsJsonArray();
                JsonObject obj = arr.get(0).getAsJsonObject();
                TestSupport.assertFalse(obj.has("password"), "Migrated bots.json must not have plaintext 'password' field");
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                bsm.removeBot(testNick, false);
                if (tempFile != null) {
                    try {
                        Files.deleteIfExists(tempFile);
                    } catch (Exception ignored) {
                    }
                }
            }
        });

        TestSupport.test("Depth shaders guard RENDERPEARL_DEPTH_IS_ZERO_TO_ONE", () -> {
            try {
                String handsMask = Files.readString(
                        Path.of("src/main/resources/assets/opticumeclient/shaders/core/hands/hands_mask.fsh"),
                        StandardCharsets.UTF_8);
                TestSupport.assertTrue(handsMask.contains("#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE"),
                        "hands_mask.fsh must guard Reverse-Z depth check");
                TestSupport.assertTrue(handsMask.contains("0.999999"),
                        "hands_mask.fsh must handle Standard-Z depth clear value");

                String surfaceLight = Files.readString(
                        Path.of("src/main/resources/assets/opticumeclient/shaders/core/targetesp/target_surface_light.fsh"),
                        StandardCharsets.UTF_8);
                TestSupport.assertTrue(surfaceLight.contains("#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE"),
                        "target_surface_light.fsh must guard Reverse-Z depth check");
                TestSupport.assertTrue(surfaceLight.contains("0.999999"),
                        "target_surface_light.fsh must handle Standard-Z depth clear value");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        TestSupport.test("OptimizationCoordinator tracks BlockEntity extract depth and resets cleanly", () -> {
            OptimizationCoordinator.resetExtractDepths();
            TestSupport.assertFalse(OptimizationCoordinator.isWorldBlockEntityExtractActive(),
                    "BlockEntity extract depth must start at 0");
            OptimizationCoordinator.setWorldBlockEntityExtract(true);
            TestSupport.assertTrue(OptimizationCoordinator.isWorldBlockEntityExtractActive(),
                    "BlockEntity extract depth must become active");
            OptimizationCoordinator.setWorldBlockEntityExtract(false);
            TestSupport.assertFalse(OptimizationCoordinator.isWorldBlockEntityExtractActive(),
                    "BlockEntity extract depth must return to inactive");
            OptimizationCoordinator.setWorldBlockEntityExtract(true);
            OptimizationCoordinator.resetExtractDepths();
            TestSupport.assertFalse(OptimizationCoordinator.isWorldBlockEntityExtractActive(),
                    "resetExtractDepths must reset BlockEntity extract depth to 0");
        });
    }
}
