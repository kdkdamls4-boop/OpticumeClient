package dev.opticumeclient.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Persistent per-config and global policy store for Auto-Save, Protected (untouched),
 * Recovery, and Window minimize confirmation prompts.
 * <p>
 * Stored in {@code <gameDir>/opticumeclient/config_meta.json} (outside {@code configs/})
 * so {@link ConfigManager#listConfigs()} never lists it as a user preset.
 * <p>
 * Policy 4A defaults:
 * - {@code Default}: {@code autoSave=true, protected=false}
 * - Custom user configs: {@code autoSave=false, protected=false}
 * - Built-in presets (other than {@code Default}): always {@code autoSave=false, protected=true}
 */
public final class ConfigPolicyStore {
    public enum MinimizePromptMode {
        OFF("Off"),
        ON_RESTORE("On Restore"),
        NATIVE_WIN32("Native Win32");

        private final String displayName;

        MinimizePromptMode(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        public MinimizePromptMode next() {
            MinimizePromptMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public static MinimizePromptMode fromString(String raw) {
            if (raw == null || raw.isBlank()) {
                return ON_RESTORE;
            }
            String norm = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
            return switch (norm) {
                case "OFF", "NONE", "FALSE" -> OFF;
                case "NATIVE", "NATIVE_WIN32", "NATIVE_DIALOG", "WIN32" -> NATIVE_WIN32;
                default -> ON_RESTORE;
            };
        }
    }

    public record ConfigPolicy(boolean autoSave, boolean isProtected) {
    }

    private static final ConfigPolicyStore INSTANCE = new ConfigPolicyStore();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String META_FILE_NAME = "config_meta.json";
    private static final int SCHEMA_VERSION = 1;

    private boolean loaded = false;
    private File storeFile;
    private String cachedGameDirPath;

    private boolean globalAutoSaveEnabled = true;
    private int autoSaveIntervalSec = 60;
    private boolean recoveryEnabled = true;
    private int recoveryIntervalSec = 30;
    private MinimizePromptMode minimizePromptMode = MinimizePromptMode.ON_RESTORE;
    private boolean promptOnFocusLoss = false;
    private final Map<String, ConfigPolicy> configs = new LinkedHashMap<>();

    private ConfigPolicyStore() {
    }

    public static ConfigPolicyStore getInstance() {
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
        storeFile = new File(root, META_FILE_NAME);
        resetDefaultsInMemory();

        if (storeFile.isFile()) {
            try (Reader reader = Files.newBufferedReader(storeFile.toPath(), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (el != null && el.isJsonObject()) {
                    loadFromJson(el.getAsJsonObject());
                }
            } catch (Throwable t) {
                System.err.println("[OpticumeClient] Failed to load config_meta.json: " + t.getMessage());
            }
        } else {
            save();
        }
    }

    private void resetDefaultsInMemory() {
        globalAutoSaveEnabled = true;
        autoSaveIntervalSec = 60;
        recoveryEnabled = true;
        recoveryIntervalSec = 30;
        minimizePromptMode = MinimizePromptMode.ON_RESTORE;
        promptOnFocusLoss = false;
        configs.clear();
        configs.put("Default", new ConfigPolicy(true, false));
    }

    private void loadFromJson(JsonObject obj) {
        if (obj.has("globalAutoSaveEnabled") && obj.get("globalAutoSaveEnabled").isJsonPrimitive()) {
            globalAutoSaveEnabled = obj.get("globalAutoSaveEnabled").getAsBoolean();
        }
        if (obj.has("autoSaveIntervalSec") && obj.get("autoSaveIntervalSec").isJsonPrimitive()) {
            autoSaveIntervalSec = clampInterval(obj.get("autoSaveIntervalSec").getAsInt(), 60);
        }
        if (obj.has("recoveryEnabled") && obj.get("recoveryEnabled").isJsonPrimitive()) {
            recoveryEnabled = obj.get("recoveryEnabled").getAsBoolean();
        }
        if (obj.has("recoveryIntervalSec") && obj.get("recoveryIntervalSec").isJsonPrimitive()) {
            recoveryIntervalSec = clampInterval(obj.get("recoveryIntervalSec").getAsInt(), 30);
        }
        if (obj.has("minimizePromptMode") && obj.get("minimizePromptMode").isJsonPrimitive()) {
            minimizePromptMode = MinimizePromptMode.fromString(obj.get("minimizePromptMode").getAsString());
        }
        if (obj.has("promptOnFocusLoss") && obj.get("promptOnFocusLoss").isJsonPrimitive()) {
            promptOnFocusLoss = obj.get("promptOnFocusLoss").getAsBoolean();
        }
        if (obj.has("configs") && obj.get("configs").isJsonObject()) {
            JsonObject cfgs = obj.getAsJsonObject("configs");
            for (Map.Entry<String, JsonElement> entry : cfgs.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                String name = normalizeConfigKey(entry.getKey());
                if (isReadOnlyBuiltIn(name)) {
                    continue;
                }
                JsonObject cObj = entry.getValue().getAsJsonObject();
                boolean defAs = "Default".equalsIgnoreCase(name);
                boolean as = (cObj.has("autoSave") && cObj.get("autoSave").isJsonPrimitive())
                        ? cObj.get("autoSave").getAsBoolean() : defAs;
                boolean prot = cObj.has("protected") && cObj.get("protected").isJsonPrimitive()
                        && cObj.get("protected").getAsBoolean();
                if (prot) {
                    as = false;
                }
                configs.put(name, new ConfigPolicy(as, prot));
            }
        }
        if (findEntryKey("Default") == null) {
            configs.put("Default", new ConfigPolicy(true, false));
        }
    }

    public synchronized void save() {
        ensureLoaded();
        if (storeFile == null) return;
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("globalAutoSaveEnabled", globalAutoSaveEnabled);
        root.addProperty("autoSaveIntervalSec", autoSaveIntervalSec);
        root.addProperty("recoveryEnabled", recoveryEnabled);
        root.addProperty("recoveryIntervalSec", recoveryIntervalSec);
        root.addProperty("minimizePromptMode", minimizePromptMode.name());
        root.addProperty("promptOnFocusLoss", promptOnFocusLoss);

        JsonObject cfgs = new JsonObject();
        for (Map.Entry<String, ConfigPolicy> entry : configs.entrySet()) {
            if (isReadOnlyBuiltIn(entry.getKey())) continue;
            JsonObject cObj = new JsonObject();
            cObj.addProperty("autoSave", entry.getValue().autoSave());
            cObj.addProperty("protected", entry.getValue().isProtected());
            cfgs.add(entry.getKey(), cObj);
        }
        root.add("configs", cfgs);

        try {
            AtomicFileWriter.writeUtf8(storeFile, w -> GSON.toJson(root, w));
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to save config_meta.json: " + t.getMessage());
        }
    }

    private static boolean isReadOnlyBuiltIn(String name) {
        return BuiltInPresetFactory.isBuiltInPreset(name) && !"Default".equalsIgnoreCase(name);
    }

    private static String normalizeConfigKey(String name) {
        if (name == null || name.isBlank()) return "Custom";
        String trimmed = ConfigManager.getInstance().sanitizeName(name);
        return "Default".equalsIgnoreCase(trimmed) ? "Default" : trimmed;
    }

    private String findEntryKey(String name) {
        for (String key : configs.keySet()) {
            if (key.equalsIgnoreCase(name)) {
                return key;
            }
        }
        return null;
    }

    private static int clampInterval(int val, int fallback) {
        if (val <= 0) return fallback;
        return Math.max(5, Math.min(3600, val));
    }

    public synchronized ConfigPolicy getPolicy(String configName) {
        ensureLoaded();
        String key = normalizeConfigKey(configName);
        if (isReadOnlyBuiltIn(key)) {
            return new ConfigPolicy(false, true);
        }
        String existingKey = findEntryKey(key);
        if (existingKey != null) {
            ConfigPolicy p = configs.get(existingKey);
            return p.isProtected() ? new ConfigPolicy(false, true) : p;
        }
        return "Default".equalsIgnoreCase(key)
                ? new ConfigPolicy(true, false)
                : new ConfigPolicy(false, false);
    }

    public synchronized void ensureEntry(String configName) {
        ensureLoaded();
        String key = normalizeConfigKey(configName);
        if (isReadOnlyBuiltIn(key)) return;
        if (findEntryKey(key) == null) {
            configs.put(key, "Default".equalsIgnoreCase(key)
                    ? new ConfigPolicy(true, false)
                    : new ConfigPolicy(false, false));
            save();
        }
    }

    public synchronized boolean isProtected(String configName) {
        return getPolicy(configName).isProtected();
    }

    public synchronized boolean isAutoSaveEnabled(String configName) {
        ConfigPolicy p = getPolicy(configName);
        return !p.isProtected() && p.autoSave();
    }

    public synchronized boolean canAutoSave(String configName) {
        ensureLoaded();
        return globalAutoSaveEnabled && isAutoSaveEnabled(configName);
    }

    public synchronized boolean setProtected(String configName, boolean value) {
        ensureLoaded();
        String key = normalizeConfigKey(configName);
        if (isReadOnlyBuiltIn(key)) {
            return false;
        }
        String existingKey = findEntryKey(key);
        String storeKey = existingKey != null ? existingKey : key;
        ConfigPolicy current = getPolicy(storeKey);
        boolean nextAutoSave = value ? false : current.autoSave();
        configs.put(storeKey, new ConfigPolicy(nextAutoSave, value));
        save();
        return true;
    }

    public synchronized boolean setAutoSave(String configName, boolean value) {
        ensureLoaded();
        String key = normalizeConfigKey(configName);
        if (isReadOnlyBuiltIn(key)) {
            return false;
        }
        ConfigPolicy current = getPolicy(key);
        if (value && current.isProtected()) {
            return false;
        }
        String existingKey = findEntryKey(key);
        String storeKey = existingKey != null ? existingKey : key;
        configs.put(storeKey, new ConfigPolicy(value, current.isProtected()));
        save();
        return true;
    }

    public synchronized void removeConfigPolicy(String configName) {
        ensureLoaded();
        String key = normalizeConfigKey(configName);
        if ("Default".equalsIgnoreCase(key) || isReadOnlyBuiltIn(key)) {
            return;
        }
        String existingKey = findEntryKey(key);
        if (existingKey != null) {
            configs.remove(existingKey);
            save();
        }
    }

    public synchronized boolean isGlobalAutoSaveEnabled() {
        ensureLoaded();
        return globalAutoSaveEnabled;
    }

    public synchronized void setGlobalAutoSaveEnabled(boolean enabled) {
        ensureLoaded();
        if (this.globalAutoSaveEnabled != enabled) {
            this.globalAutoSaveEnabled = enabled;
            save();
        }
    }

    public synchronized int getAutoSaveIntervalSec() {
        ensureLoaded();
        return autoSaveIntervalSec;
    }

    public synchronized void setAutoSaveIntervalSec(int sec) {
        ensureLoaded();
        int clamped = clampInterval(sec, 60);
        if (this.autoSaveIntervalSec != clamped) {
            this.autoSaveIntervalSec = clamped;
            save();
        }
    }

    public synchronized boolean isRecoveryEnabled() {
        ensureLoaded();
        return recoveryEnabled;
    }

    public synchronized void setRecoveryEnabled(boolean enabled) {
        ensureLoaded();
        if (this.recoveryEnabled != enabled) {
            this.recoveryEnabled = enabled;
            save();
        }
    }

    public synchronized int getRecoveryIntervalSec() {
        ensureLoaded();
        return recoveryIntervalSec;
    }

    public synchronized void setRecoveryIntervalSec(int sec) {
        ensureLoaded();
        int clamped = clampInterval(sec, 30);
        if (this.recoveryIntervalSec != clamped) {
            this.recoveryIntervalSec = clamped;
            save();
        }
    }

    public synchronized MinimizePromptMode getMinimizePromptMode() {
        ensureLoaded();
        return minimizePromptMode;
    }

    public synchronized void setMinimizePromptMode(MinimizePromptMode mode) {
        ensureLoaded();
        MinimizePromptMode next = mode != null ? mode : MinimizePromptMode.ON_RESTORE;
        if (this.minimizePromptMode != next) {
            this.minimizePromptMode = next;
            save();
        }
    }

    public synchronized boolean isPromptOnFocusLoss() {
        ensureLoaded();
        return promptOnFocusLoss;
    }

    public synchronized void setPromptOnFocusLoss(boolean promptOnFocusLoss) {
        ensureLoaded();
        if (this.promptOnFocusLoss != promptOnFocusLoss) {
            this.promptOnFocusLoss = promptOnFocusLoss;
            save();
        }
    }

    public synchronized void resetForTests() {
        loaded = false;
        storeFile = null;
        cachedGameDirPath = null;
        resetDefaultsInMemory();
    }
}
