package dev.opticumeclient.tests;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.services.network.ProxyManager;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ProxyManagerTest {
    private ProxyManagerTest() {
    }

    public static void runAll() {
        TestSupport.test("ProxyManager auto-heals legacy empty proxies.json and allows direct connect", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ProxyManager pm = ProxyManager.getInstance();
                try {
                    Path dir = gameDir.resolve("opticumeclient");
                    Files.createDirectories(dir);
                    Path proxiesFile = dir.resolve("proxies.json");
                    Files.writeString(proxiesFile, "{\n  \"enabled\": true,\n  \"activeIndex\": -1,\n  \"proxies\": []\n}\n", StandardCharsets.UTF_8);

                    pm.resetForTests();
                    TestSupport.assertFalse(pm.hasLoadFailure(), "empty proxies.json should not trigger loadFailure");
                    TestSupport.assertFalse(pm.isEnabled(), "auto-healed proxy should be disabled");
                    TestSupport.assertNull(pm.prepareTunnel(new InetSocketAddress("127.0.0.1", 25565)),
                            "prepareTunnel should return null for direct connect after auto-heal");

                    String saved = Files.readString(proxiesFile, StandardCharsets.UTF_8);
                    JsonObject obj = JsonParser.parseString(saved).getAsJsonObject();
                    TestSupport.assertFalse(obj.get("enabled").getAsBoolean(), "persisted proxies.json has enabled=false");
                } finally {
                    pm.resetForTests();
                }
            });
        });

        TestSupport.test("ProxyManager fails closed when non-empty proxies.json has only invalid entries", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ProxyManager pm = ProxyManager.getInstance();
                try {
                    Path dir = gameDir.resolve("opticumeclient");
                    Files.createDirectories(dir);
                    Path proxiesFile = dir.resolve("proxies.json");
                    Files.writeString(proxiesFile,
                            "{\"enabled\": true, \"activeIndex\": -1, \"proxies\": [{\"type\": \"SOCKS5\", \"host\": \"\", \"port\": 0}]}",
                            StandardCharsets.UTF_8);

                    pm.resetForTests();
                    TestSupport.assertTrue(pm.hasLoadFailure(), "invalid non-empty proxies.json must fail closed");
                    TestSupport.assertThrows(IllegalStateException.class,
                            () -> pm.prepareTunnel(new InetSocketAddress("127.0.0.1", 25565)),
                            "prepareTunnel must refuse direct connection on broken non-empty config");
                } finally {
                    pm.resetForTests();
                }
            });
        });

        TestSupport.test("ProxyManager fails closed on malformed JSON proxies.json", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ProxyManager pm = ProxyManager.getInstance();
                try {
                    Path dir = gameDir.resolve("opticumeclient");
                    Files.createDirectories(dir);
                    Path proxiesFile = dir.resolve("proxies.json");
                    Files.writeString(proxiesFile, "{not-valid-json", StandardCharsets.UTF_8);

                    pm.resetForTests();
                    TestSupport.assertTrue(pm.hasLoadFailure(), "malformed proxies.json must fail closed");
                    TestSupport.assertThrows(IllegalStateException.class,
                            () -> pm.prepareTunnel(new InetSocketAddress("127.0.0.1", 25565)),
                            "prepareTunnel must refuse direct connection on malformed JSON");
                } finally {
                    pm.resetForTests();
                }
            });
        });
    }
}
