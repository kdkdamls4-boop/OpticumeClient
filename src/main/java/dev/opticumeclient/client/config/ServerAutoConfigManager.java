package dev.opticumeclient.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Automatically switches active configuration profile based on the joined server's IP/domain
 * (e.g. ReallyWorld, HolyWorld, FunTime, Dexland) with optional restore-on-disconnect and
 * Bungee/Velocity subserver switch deduplication.
 */
public final class ServerAutoConfigManager {
    public record ServerMapping(String pattern, String configName, boolean builtin) {
    }

    private static final ServerAutoConfigManager INSTANCE = new ServerAutoConfigManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String STORE_FILE_NAME = "server_configs.json";

    private boolean loaded = false;
    private File storeFile;
    private String cachedGameDirPath;

    private boolean enabled = true;
    private boolean restoreOnDisconnect = true;
    private final List<ServerMapping> mappings = new ArrayList<>();

    // Transient runtime state for active connection (never persisted)
    private String lastAppliedAddress = null;
    private String configBeforeAutoSwitch = null;
    private String lastMatchedConfig = null;
    private String lastMatchedPattern = null;

    private ServerAutoConfigManager() {
    }

    public static ServerAutoConfigManager getInstance() {
        return INSTANCE;
    }

    public synchronized void ensureLoaded() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (loaded && resolvedPath.equals(cachedGameDirPath)) {
            return;
        }
        cachedGameDirPath = resolvedPath;
        loaded = true;

        File root = new File(gameDir, "opticumeclient");
        if (!root.exists()) {
            root.mkdirs();
        }
        storeFile = new File(root, STORE_FILE_NAME);
        mappings.clear();
        enabled = true;
        restoreOnDisconnect = true;

        if (storeFile.isFile()) {
            try (Reader reader = Files.newBufferedReader(storeFile.toPath(), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (el != null && el.isJsonObject()) {
                    JsonObject obj = el.getAsJsonObject();
                    if (obj.has("enabled") && obj.get("enabled").isJsonPrimitive()) {
                        enabled = obj.get("enabled").getAsBoolean();
                    }
                    if (obj.has("restoreOnDisconnect") && obj.get("restoreOnDisconnect").isJsonPrimitive()) {
                        restoreOnDisconnect = obj.get("restoreOnDisconnect").getAsBoolean();
                    }
                    if (obj.has("mappings") && obj.get("mappings").isJsonArray()) {
                        for (JsonElement item : obj.getAsJsonArray("mappings")) {
                            if (!item.isJsonObject()) continue;
                            JsonObject mObj = item.getAsJsonObject();
                            String pat = mObj.has("pattern") && mObj.get("pattern").isJsonPrimitive()
                                    ? mObj.get("pattern").getAsString().trim() : "";
                            String cfg = mObj.has("configName") && mObj.get("configName").isJsonPrimitive()
                                    ? mObj.get("configName").getAsString().trim() : "";
                            boolean builtin = mObj.has("builtin") && mObj.get("builtin").isJsonPrimitive()
                                    && mObj.get("builtin").getAsBoolean();
                            if (!pat.isEmpty() && !cfg.isEmpty()) {
                                mappings.add(new ServerMapping(pat, cfg, builtin));
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                System.err.println("[OpticumeClient] Failed to load server_configs.json: " + t.getMessage());
            }
        } else {
            initDefaults();
            save();
        }
    }

    private void initDefaults() {
        mappings.clear();
        mappings.add(new ServerMapping("*reallyworld*", "ReallyWorld", true));
        mappings.add(new ServerMapping("*playrw*", "ReallyWorld", true));
        mappings.add(new ServerMapping("*holyworld*", "HolyWorld", true));
        mappings.add(new ServerMapping("*holly*", "HolyWorld", true));
        mappings.add(new ServerMapping("*playhw*", "HolyWorld", true));
        mappings.add(new ServerMapping("*holytime*", "HolyWorld", true));
        mappings.add(new ServerMapping("*funtime*", "FunTime", true));
        mappings.add(new ServerMapping("*playft*", "FunTime", true));
        mappings.add(new ServerMapping("*dexland*", "Dexland", true));
        mappings.add(new ServerMapping("*spookytime*", "SpookyTime", true));
        mappings.add(new ServerMapping("*playst*", "SpookyTime", true));
        mappings.add(new ServerMapping("*hypixel*", "Hypixel", true));
        mappings.add(new ServerMapping("*jartex*", "Polar", true));
        mappings.add(new ServerMapping("*pika-network*", "Polar", true));
        mappings.add(new ServerMapping("*pika.*", "Polar", true));
    }

    public synchronized void resetDefaultRules() {
        ensureLoaded();
        List<ServerMapping> customOnly = new ArrayList<>();
        for (ServerMapping m : mappings) {
            if (!m.builtin()) {
                customOnly.add(m);
            }
        }
        initDefaults();
        mappings.addAll(0, customOnly);
        save();
    }

    public synchronized void resetForTests() {
        loaded = false;
        storeFile = null;
        cachedGameDirPath = null;
        enabled = true;
        restoreOnDisconnect = true;
        mappings.clear();
        lastAppliedAddress = null;
        configBeforeAutoSwitch = null;
        lastMatchedConfig = null;
        lastMatchedPattern = null;
    }

    public synchronized void save() {
        if (storeFile == null) return;
        JsonObject root = new JsonObject();
        root.addProperty("enabled", enabled);
        root.addProperty("restoreOnDisconnect", restoreOnDisconnect);
        JsonArray arr = new JsonArray();
        for (ServerMapping m : mappings) {
            JsonObject obj = new JsonObject();
            obj.addProperty("pattern", m.pattern());
            obj.addProperty("configName", m.configName());
            obj.addProperty("builtin", m.builtin());
            arr.add(obj);
        }
        root.add("mappings", arr);
        try {
            AtomicFileWriter.writeUtf8(storeFile, w -> GSON.toJson(root, w));
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to save server_configs.json: " + t.getMessage());
        }
    }

    public synchronized boolean isEnabled() {
        ensureLoaded();
        return enabled;
    }

    public synchronized void setEnabled(boolean enabled) {
        ensureLoaded();
        this.enabled = enabled;
        save();
    }

    public synchronized boolean isRestoreOnDisconnect() {
        ensureLoaded();
        return restoreOnDisconnect;
    }

    public synchronized void setRestoreOnDisconnect(boolean restoreOnDisconnect) {
        ensureLoaded();
        this.restoreOnDisconnect = restoreOnDisconnect;
        save();
    }

    public synchronized List<ServerMapping> getMappings() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(mappings));
    }

    public synchronized boolean setRule(String rawPattern, String configName) {
        ensureLoaded();
        if (rawPattern == null || rawPattern.isBlank() || configName == null || configName.isBlank()) {
            return false;
        }
        String pat = rawPattern.trim().toLowerCase(Locale.ROOT);
        String cfg = ConfigManager.getInstance().sanitizeConfigName(configName.trim());
        for (int i = 0; i < mappings.size(); i++) {
            if (mappings.get(i).pattern().equalsIgnoreCase(pat)) {
                mappings.set(i, new ServerMapping(pat, cfg, false));
                save();
                return true;
            }
        }
        // Prepend custom rules so specific host rules take precedence over broad wildcards
        mappings.add(0, new ServerMapping(pat, cfg, false));
        save();
        return true;
    }

    public synchronized boolean removeRule(String rawPattern) {
        ensureLoaded();
        if (rawPattern == null || rawPattern.isBlank()) return false;
        String pat = rawPattern.trim();
        boolean removed = mappings.removeIf(m -> m.pattern().equalsIgnoreCase(pat));
        if (removed) {
            save();
        }
        return removed;
    }

    public synchronized ServerMapping findMatchingRule(String address) {
        ensureLoaded();
        if (address == null || address.isBlank()) return null;
        for (ServerMapping m : mappings) {
            if (matchesPattern(m.pattern(), address)) {
                return m;
            }
        }
        return null;
    }

    public static String normalizeHost(String address) {
        if (address == null) return "";
        String norm = address.trim().toLowerCase(Locale.ROOT);
        if (norm.isEmpty()) return "";
        if (norm.startsWith("[")) {
            int close = norm.indexOf(']');
            if (close > 0) {
                return norm.substring(1, close);
            }
        }
        int colon = norm.indexOf(':');
        if (colon > 0 && norm.indexOf(':', colon + 1) < 0) {
            return norm.substring(0, colon);
        }
        return norm;
    }

    public static boolean matchesPattern(String pattern, String address) {
        if (pattern == null || address == null) return false;
        String pat = pattern.trim().toLowerCase(Locale.ROOT);
        String full = address.trim().toLowerCase(Locale.ROOT);
        String host = normalizeHost(full);
        if (pat.isEmpty() || full.isEmpty()) return false;

        if (!pat.contains("*") && !pat.contains("?")) {
            return host.contains(pat) || full.contains(pat);
        }
        Pattern compiled = compileWildcard(pat);
        return compiled.matcher(host).matches() || compiled.matcher(full).matches();
    }

    private static Pattern compileWildcard(String wildcard) {
        StringBuilder sb = new StringBuilder("^");
        StringBuilder literal = new StringBuilder();
        for (int i = 0; i < wildcard.length(); i++) {
            char c = wildcard.charAt(i);
            if (c == '*' || c == '?') {
                if (!literal.isEmpty()) {
                    sb.append(Pattern.quote(literal.toString()));
                    literal.setLength(0);
                }
                sb.append(c == '*' ? ".*" : ".");
            } else {
                literal.append(c);
            }
        }
        if (!literal.isEmpty()) {
            sb.append(Pattern.quote(literal.toString()));
        }
        sb.append("$");
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
    }

    /**
     * Evaluates server address on JOIN. Returns the applied config name if an auto-switch occurred, else {@code null}.
     */
    public synchronized String onServerJoin(String address) {
        ensureLoaded();
        if (!enabled) return null;
        String full = address == null ? "" : address.trim().toLowerCase(Locale.ROOT);
        String host = normalizeHost(full);
        if (host.isEmpty()) return null;

        // Guard against duplicate JOIN events on Bungee/Velocity subserver/world transitions
        if (host.equals(lastAppliedAddress)) {
            return null;
        }

        ServerMapping match = findMatchingRule(full);
        if (match == null) {
            return null;
        }

        ConfigManager cm = ConfigManager.getInstance();
        if (!cm.configExists(match.configName())) {
            return null;
        }

        if (configBeforeAutoSwitch == null) {
            configBeforeAutoSwitch = cm.getActiveConfigName();
        }
        lastAppliedAddress = host;
        lastMatchedConfig = match.configName();
        lastMatchedPattern = match.pattern();

        if (!match.configName().equalsIgnoreCase(cm.getActiveConfigName())) {
            cm.loadConfig(match.configName());
        }
        return match.configName();
    }

    /**
     * Handles DISCONNECT, clearing transient address state and restoring the previous config if enabled.
     * Returns the restored config name, or {@code null} if nothing was restored.
     */
    public synchronized String onServerDisconnect() {
        ensureLoaded();
        lastAppliedAddress = null;
        lastMatchedConfig = null;
        lastMatchedPattern = null;

        String prev = configBeforeAutoSwitch;
        configBeforeAutoSwitch = null;

        if (restoreOnDisconnect && prev != null && !prev.isBlank()) {
            ConfigManager cm = ConfigManager.getInstance();
            if (!prev.equalsIgnoreCase(cm.getActiveConfigName()) && cm.configExists(prev)) {
                if (cm.loadConfig(prev)) {
                    return cm.getActiveConfigName();
                }
            }
        }
        return null;
    }

    public synchronized boolean isAutoSwitchedActive() {
        return configBeforeAutoSwitch != null && lastMatchedConfig != null;
    }

    public synchronized String getLastAppliedAddress() {
        return lastAppliedAddress;
    }

    public synchronized String getLastMatchedConfig() {
        return lastMatchedConfig;
    }

    public synchronized String getLastMatchedPattern() {
        return lastMatchedPattern;
    }

    public synchronized String getConfigBeforeAutoSwitch() {
        return configBeforeAutoSwitch;
    }
}
