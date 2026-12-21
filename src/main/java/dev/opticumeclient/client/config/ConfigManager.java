package dev.opticumeclient.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.modules.visuals.ToggleSoundsModule;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Full Configuration & Auto-Load Manager for OpticumeClient (Minecraft 26.3).
 * Saves and loads all modules, setting types, HUD widget coordinates, and themes
 * inside <gameDir>/opticumeclient/configs/<name>.json with startup auto-load via <gameDir>/opticumeclient/autoload.txt.
 */
public class ConfigManager {
    private static final ConfigManager INSTANCE = new ConfigManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static final String CONFIG_FORMAT_VERSION = "1.6.0-26.3";
    static final List<String> SUPPORTED_LEGACY_VERSIONS = Arrays.asList(
            "1.0.0-26.3", "1.1.0-26.3", "1.2.0-26.3", "1.2.1-26.3",
            "1.3.0-26.3", "1.4.0-26.3", "1.5.0-26.3", "1.5.1-26.3",
            "1.5.2-26.3", "1.5.3-26.3", "1.5.4-26.3", "1.5.5-26.3",
            "1.0.0", "1.1.0"
    );

    private static final int MAX_CONFIG_NAME_LENGTH = 64;
    private static final Pattern WINDOWS_RESERVED_NAME =
            Pattern.compile("^(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$");

    private volatile File rootDir;
    private volatile File configsDir;
    private volatile File autoLoadFile;
    private volatile JsonObject baselineSnapshot;
    private volatile String activeConfigName = "Default";
    private volatile String autoLoadConfigName = "Default";
    private volatile boolean initialized = false;
    private volatile boolean activeConfigWritable = false;

    private ConfigManager() {
    }

    public static ConfigManager getInstance() {
        return INSTANCE;
    }

    private void ensureDirectories() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        File resolvedRoot = new File(gameDir, "opticumeclient");
        if (rootDir != null && configsDir != null && resolvedRoot.getAbsolutePath().equals(rootDir.getAbsolutePath())) {
            return;
        }
        rootDir = resolvedRoot;
        boolean needsLegacyMigration = !rootDir.exists();
        configsDir = new File(rootDir, "configs");
        autoLoadFile = new File(rootDir, "autoload.txt");
        if (!configsDir.exists()) {
            configsDir.mkdirs();
        }
        if (needsLegacyMigration) {
            BuiltInPresetFactory.migrateLegacyDirectory(new File(gameDir, "opticume"), configsDir, autoLoadFile);
        }
    }

    public synchronized void resetForTests() {
        initialized = false;
        rootDir = null;
        configsDir = null;
        autoLoadFile = null;
        baselineSnapshot = null;
        activeConfigName = "Default";
        autoLoadConfigName = "Default";
        activeConfigWritable = false;
        ConfigDirtyTracker.getInstance().resetForTests();
        ConfigPolicyStore.getInstance().resetForTests();
        ConfigRecoveryManager.getInstance().resetForTests();
        WindowLifecycleController.getInstance().resetForTests();
        ConfigAutoSaveService.getInstance().resetForTests();
    }

    public boolean isInitialized() {
        return initialized;
    }

    public boolean isReadOnlyBuiltIn(String name) {
        return isBuiltInPreset(name) && !"Default".equalsIgnoreCase(name);
    }

    public boolean isProtectedConfig(String name) {
        return ConfigPolicyStore.getInstance().isProtected(sanitizeName(name));
    }

    public boolean canAutoSaveConfig(String name) {
        if (ServerAutoConfigManager.getInstance().isAutoSwitchedActive()) {
            return false;
        }
        if (PanicModule.isPanicActive()) {
            return false;
        }
        return ConfigPolicyStore.getInstance().canAutoSave(sanitizeName(name));
    }

    public boolean canAutoSaveActive() {
        if (!initialized || activeConfigName == null || activeConfigName.isBlank()) {
            return false;
        }
        return canAutoSaveConfig(activeConfigName);
    }

    public synchronized void init() {
        if (initialized) return;
        try {
            ensureDirectories();
            ConfigPolicyStore.getInstance().ensureLoaded();

            JsonObject baseline = ConfigSerializer.serializeCurrentState(CONFIG_FORMAT_VERSION);
            this.baselineSnapshot = baseline.deepCopy();

            File defaultFile = getConfigFile("Default");
            if (!defaultFile.exists()) {
                writeJsonFile(defaultFile, baseline);
            }

            try (var ignored = ConfigDirtyTracker.suppressScope()) {
                BuiltInPresetFactory.initAllPresets(this, baseline);
                deserializeState(baseline);
            }

            if (autoLoadFile.exists()) {
                String savedAuto = Files.readString(autoLoadFile.toPath(), StandardCharsets.UTF_8).trim();
                if (!savedAuto.isEmpty()) {
                    autoLoadConfigName = sanitizeName(savedAuto);
                }
            } else {
                setAutoLoadConfig("Default");
            }

            boolean loaded = false;
            if (getConfigFile(autoLoadConfigName).exists()) {
                loaded = loadConfigInternal(autoLoadConfigName, false);
            }
            if (!loaded && !"Default".equalsIgnoreCase(autoLoadConfigName) && getConfigFile("Default").exists()) {
                loaded = loadConfigInternal("Default", false);
            }
            if (!loaded) {
                activeConfigWritable = false;
                ConfigDirtyTracker.getInstance().markCleanCurrentState();
            }
            ConfigRecoveryManager.getInstance().onStartupScan();
            initialized = true;
            System.out.println("[OpticumeClient] ConfigManager initialized. Auto-loaded config: " + activeConfigName);
        } catch (Exception t) {
            System.err.println("[OpticumeClient] ConfigManager init warning: " + t.getMessage());
        }
    }

    public String sanitizeName(String raw) {
        if (raw == null) return "Custom";
        String cleaned = raw.replaceAll("[^a-zA-Z0-9_\\- ]", "").trim();
        if (cleaned.length() > MAX_CONFIG_NAME_LENGTH) {
            cleaned = cleaned.substring(0, MAX_CONFIG_NAME_LENGTH).trim();
        }
        if (cleaned.isEmpty() || WINDOWS_RESERVED_NAME.matcher(cleaned).matches()) {
            return "Custom";
        }
        return cleaned;
    }

    private File getConfigFile(String name) {
        ensureDirectories();
        return new File(configsDir, sanitizeName(name) + ".json");
    }

    File getConfigFileInternal(String name) {
        return getConfigFile(name);
    }

    boolean writeJsonFileInternal(File file, JsonObject obj) {
        return writeJsonFile(file, obj);
    }

    boolean deserializeStateInternal(JsonObject root) {
        return deserializeState(root);
    }

    public List<String> listConfigs() {
        ensureDirectories();
        List<String> result = new ArrayList<>();
        File[] files = configsDir.listFiles((dir, fname) -> fname.toLowerCase().endsWith(".json"));
        List<String> custom = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                String n = f.getName();
                String base = n.substring(0, n.length() - 5);
                if (!BuiltInPresetFactory.isBuiltInPreset(base)) {
                    custom.add(base);
                }
            }
        }
        for (String b : BuiltInPresetFactory.BUILTIN_ORDER) {
            if (getConfigFile(b).exists()) {
                result.add(b);
            }
        }
        Collections.sort(custom, String.CASE_INSENSITIVE_ORDER);
        result.addAll(custom);
        if (result.isEmpty()) {
            result.add("Default");
        }
        return result;
    }

    public String sanitizeConfigName(String name) {
        return sanitizeName(name);
    }

    public boolean configExists(String name) {
        if (name == null || name.isBlank()) return false;
        return getConfigFile(name).exists();
    }

    public String exportActiveConfigCode() {
        ensureDirectories();
        JsonObject obj = ConfigSerializer.serializeCurrentState(CONFIG_FORMAT_VERSION);
        String name = (activeConfigName != null && !activeConfigName.isBlank()) ? activeConfigName : "Custom";
        obj.addProperty("name", name);
        return ClipboardCodec.encode(ClipboardCodec.CONFIG_PREFIX, obj);
    }

    public String importConfigCode(String code, String preferredName) {
        ensureDirectories();
        JsonObject root = ClipboardCodec.decode(
                code,
                ClipboardCodec.CONFIG_PREFIX,
                ClipboardCodec.MAX_CONFIG_CHARS,
                ClipboardCodec.MAX_CONFIG_BYTES
        );
        if (!root.has("version") || !root.get("version").isJsonPrimitive()) {
            throw new IllegalArgumentException("Config code missing format version");
        }
        String cfgVersion = root.get("version").getAsString().trim();
        if (!CONFIG_FORMAT_VERSION.equals(cfgVersion) && !SUPPORTED_LEGACY_VERSIONS.contains(cfgVersion)) {
            throw new IllegalArgumentException("Unsupported config version: " + cfgVersion);
        }
        if (!root.has("modules") || !root.get("modules").isJsonObject()) {
            throw new IllegalArgumentException("Config code missing 'modules' object");
        }

        String rawName = null;
        if (preferredName != null && !preferredName.isBlank()) {
            rawName = preferredName.trim();
        } else if (root.has("name") && root.get("name").isJsonPrimitive()) {
            rawName = root.get("name").getAsString().trim();
        }
        if (rawName == null || rawName.isBlank()) {
            rawName = "Imported";
        }

        String baseName = sanitizeName(rawName);
        if (isBuiltInPreset(baseName)) {
            baseName = baseName + " Imported";
        }
        String uniqueName = baseName;
        int idx = 2;
        while ((isBuiltInPreset(uniqueName) || getConfigFile(uniqueName).exists()) && idx <= 10000) {
            String numSuffix = " " + idx++;
            int maxBase = Math.max(1, MAX_CONFIG_NAME_LENGTH - numSuffix.length());
            String trimmedBase = baseName.length() > maxBase ? baseName.substring(0, maxBase).trim() : baseName;
            uniqueName = trimmedBase + numSuffix;
        }

        if (!deserializeState(root)) {
            throw new IllegalArgumentException("Failed to deserialize imported config");
        }
        JsonObject normalized = ConfigSerializer.serializeCurrentState(CONFIG_FORMAT_VERSION);
        File targetFile = getConfigFile(uniqueName);
        if (!writeJsonFile(targetFile, normalized)) {
            throw new IllegalStateException("Failed to save imported config file");
        }
        activeConfigName = uniqueName;
        activeConfigWritable = true;
        ConfigPolicyStore.getInstance().ensureEntry(uniqueName);
        ConfigDirtyTracker.getInstance().markCleanCurrentState();
        ConfigRecoveryManager.getInstance().clearRecoveryFor(uniqueName);
        WindowLifecycleController.getInstance().clearPendingPrompt();
        return uniqueName;
    }

    public boolean saveConfig(String name) {
        String clean = sanitizeName(name);
        String originalSource = clean;
        if (isReadOnlyBuiltIn(clean) || ConfigPolicyStore.getInstance().isProtected(clean)) {
            clean = allocateUniqueDerivedName(clean + " Custom");
        }
        File file = getConfigFile(clean);
        boolean ok = writeJsonFile(file, ConfigSerializer.serializeCurrentState(CONFIG_FORMAT_VERSION));
        if (ok) {
            activeConfigName = clean;
            activeConfigWritable = !isReadOnlyBuiltIn(clean);
            ConfigPolicyStore.getInstance().ensureEntry(clean);
            ConfigDirtyTracker.getInstance().markCleanCurrentState();
            ConfigRecoveryManager.getInstance().clearRecoveryFor(originalSource);
            ConfigRecoveryManager.getInstance().clearRecoveryFor(clean);
            WindowLifecycleController.getInstance().clearPendingPrompt();
            ConfigAutoSaveService.getInstance().markAutoSavedNow(System.currentTimeMillis());
        }
        return ok;
    }

    public String saveAsCopy(String baseName) {
        String clean = sanitizeName(baseName);
        String suffix = (isReadOnlyBuiltIn(clean) || ConfigPolicyStore.getInstance().isProtected(clean))
                ? " Custom" : " Copy";
        String candidate = allocateUniqueDerivedName(clean + suffix);
        if (saveConfig(candidate)) {
            ConfigRecoveryManager.getInstance().clearRecoveryFor(clean);
            return activeConfigName;
        }
        return null;
    }

    private String allocateUniqueDerivedName(String base) {
        String candidate = sanitizeName(base);
        int idx = 2;
        while ((isBuiltInPreset(candidate) || getConfigFile(candidate).exists()) && idx <= 10000) {
            String numSuffix = " " + idx++;
            int maxBase = Math.max(1, MAX_CONFIG_NAME_LENGTH - numSuffix.length());
            String trimmedBase = base.length() > maxBase ? base.substring(0, maxBase).trim() : base;
            candidate = sanitizeName(trimmedBase + numSuffix);
        }
        return candidate;
    }

    public boolean loadConfig(String name) {
        return loadConfigInternal(name, true);
    }

    private boolean loadConfigInternal(String name, boolean saveDirtyBeforeSwitch) {
        String clean = sanitizeName(name);
        File file = getConfigFile(clean);
        if (!file.exists()) return false;
        try {
            JsonObject root;
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                root = JsonParser.parseReader(reader).getAsJsonObject();
            }
            boolean wasLegacy = root.has("version") && root.get("version").isJsonPrimitive()
                    && !CONFIG_FORMAT_VERSION.equals(root.get("version").getAsString().trim());
            if (saveDirtyBeforeSwitch && initialized && ConfigDirtyTracker.getInstance().isDirty()) {
                if (canAutoSaveActive()) {
                    performAutoSaveIfDirty();
                } else {
                    ConfigRecoveryManager.getInstance().captureIfDirty("config_switch");
                }
            }
            if (!deserializeState(root)) {
                System.err.println("[OpticumeClient] Rejected config '" + clean + "': missing or unsupported format version");
                return false;
            }
            activeConfigName = clean;
            activeConfigWritable = !isReadOnlyBuiltIn(clean);
            ConfigPolicyStore.getInstance().ensureEntry(clean);
            if (wasLegacy && (activeConfigWritable || isBuiltInPreset(clean))) {
                writeJsonFile(file, ConfigSerializer.serializeCurrentState(CONFIG_FORMAT_VERSION));
            }
            ConfigDirtyTracker.getInstance().markCleanCurrentState();
            WindowLifecycleController.getInstance().clearPendingPrompt();
            return true;
        } catch (Exception t) {
            System.err.println("[OpticumeClient] Failed to load config '" + clean + "': " + t.getMessage());
            return false;
        }
    }

    public boolean discardUnsavedChanges() {
        if (!initialized || activeConfigName == null || activeConfigName.isBlank()) {
            return false;
        }
        String target = sanitizeName(activeConfigName);
        boolean ok = loadConfigInternal(target, false);
        if (ok) {
            ConfigRecoveryManager.getInstance().clearRecoveryFor(target);
        }
        return ok;
    }

    boolean restoreFromRecovery(String sourceConfig, JsonObject payload) {
        if (!initialized || payload == null) {
            return false;
        }
        String target = (sourceConfig != null && !sourceConfig.isBlank() && configExists(sourceConfig))
                ? sanitizeName(sourceConfig)
                : (configExists("Default") ? "Default" : sanitizeName(activeConfigName));
        try (var ignored = ConfigDirtyTracker.suppressScope()) {
            boolean baselineLoaded = false;
            File diskFile = getConfigFile(target);
            if (diskFile.isFile()) {
                try (Reader reader = Files.newBufferedReader(diskFile.toPath(), StandardCharsets.UTF_8)) {
                    JsonObject diskRoot = JsonParser.parseReader(reader).getAsJsonObject();
                    baselineLoaded = deserializeState(diskRoot);
                } catch (Exception e) {
                    System.err.println("[OpticumeClient] Failed to read disk baseline for recovery '" + target + "': " + e.getMessage());
                }
            }
            if (!baselineLoaded && baselineSnapshot != null) {
                deserializeState(baselineSnapshot);
            }
            ConfigDirtyTracker.getInstance().markCleanCurrentState();

            if (!deserializeState(payload)) {
                return false;
            }
            activeConfigName = target;
            activeConfigWritable = !isReadOnlyBuiltIn(target);
            ConfigPolicyStore.getInstance().ensureEntry(target);
            ConfigDirtyTracker.getInstance().forceDirtyCheckBump();
            return true;
        } catch (Exception t) {
            System.err.println("[OpticumeClient] Failed to restore recovery: " + t.getMessage());
            return false;
        }
    }

    public record PartialLoadResult(boolean configFound, String configName, List<String> loadedModules, List<String> missingModules) {
    }

    public PartialLoadResult loadConfigModules(String name, Collection<String> moduleNames) {
        String clean = sanitizeName(name);
        File file = getConfigFile(clean);
        if (!file.exists()) {
            return new PartialLoadResult(false, clean, Collections.emptyList(),
                    moduleNames != null ? new ArrayList<>(moduleNames) : Collections.emptyList());
        }
        try {
            JsonObject root;
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                root = JsonParser.parseReader(reader).getAsJsonObject();
            }
            if (root == null || !root.has("version") || !root.get("version").isJsonPrimitive()) {
                return new PartialLoadResult(false, clean, Collections.emptyList(),
                        moduleNames != null ? new ArrayList<>(moduleNames) : Collections.emptyList());
            }
            String cfgVersion = root.get("version").getAsString().trim();
            if (!CONFIG_FORMAT_VERSION.equals(cfgVersion) && !SUPPORTED_LEGACY_VERSIONS.contains(cfgVersion)) {
                return new PartialLoadResult(false, clean, Collections.emptyList(),
                        moduleNames != null ? new ArrayList<>(moduleNames) : Collections.emptyList());
            }

            List<String> loaded;
            ToggleSoundsModule.setSuppressSounds(true);
            HudAlertBus.setSuppressAlerts(true);
            try {
                loaded = ConfigSerializer.deserializeSelectedModules(root, moduleNames);
            } finally {
                HudAlertBus.setSuppressAlerts(false);
                ToggleSoundsModule.setSuppressSounds(false);
            }

            List<String> missing = new ArrayList<>();
            if (moduleNames != null) {
                for (String req : moduleNames) {
                    if (req == null || req.isBlank()) continue;
                    String trimmed = req.trim();
                    boolean matched = false;
                    for (String hit : loaded) {
                        if (hit.equalsIgnoreCase(trimmed)) {
                            matched = true;
                            break;
                        }
                    }
                    if (!matched) {
                        missing.add(trimmed);
                    }
                }
            }
            return new PartialLoadResult(true, clean, Collections.unmodifiableList(loaded), Collections.unmodifiableList(missing));
        } catch (Exception t) {
            System.err.println("[OpticumeClient] Failed to partially load config '" + clean + "': " + t.getMessage());
            return new PartialLoadResult(false, clean, Collections.emptyList(),
                    moduleNames != null ? new ArrayList<>(moduleNames) : Collections.emptyList());
        }
    }

    public boolean deleteConfig(String name) {
        String clean = sanitizeName(name);
        if (isBuiltInPreset(clean) || ConfigPolicyStore.getInstance().isProtected(clean)) {
            return false;
        }
        File file = getConfigFile(clean);
        if (file.exists() && file.delete()) {
            ConfigPolicyStore.getInstance().removeConfigPolicy(clean);
            ConfigRecoveryManager.getInstance().clearRecoveryFor(clean);
            if (activeConfigName.equalsIgnoreCase(clean)) {
                if (!loadConfigInternal("Default", false)) {
                    activeConfigName = "Default";
                    activeConfigWritable = false;
                    ConfigDirtyTracker.getInstance().markCleanCurrentState();
                }
            }
            if (autoLoadConfigName.equalsIgnoreCase(clean)) {
                setAutoLoadConfig("Default");
            }
            return true;
        }
        return false;
    }

    public void setAutoLoadConfig(String name) {
        ensureDirectories();
        String clean = sanitizeName(name);
        try {
            AtomicFileWriter.writeUtf8(autoLoadFile, writer -> writer.write(clean));
            this.autoLoadConfigName = clean;
        } catch (Exception e) {
            System.err.println("[OpticumeClient] Failed to persist autoload config '" + clean + "': " + e.getMessage());
        }
    }

    public String getAutoLoadConfigName() {
        return autoLoadConfigName;
    }

    public String getActiveConfigName() {
        return activeConfigName;
    }

    public boolean performAutoSaveIfDirty() {
        if (!initialized || activeConfigName == null || activeConfigName.isBlank()) {
            return false;
        }
        if (PanicModule.isPanicActive() || !canAutoSaveActive()) {
            return false;
        }
        if (!ConfigDirtyTracker.getInstance().isDirty()) {
            return false;
        }
        String clean = sanitizeName(activeConfigName);
        if (isReadOnlyBuiltIn(clean)) {
            return false;
        }
        try {
            String target = "Default".equalsIgnoreCase(clean) ? "Default" : clean;
            boolean ok = writeJsonFile(getConfigFile(target), ConfigSerializer.serializeCurrentState(CONFIG_FORMAT_VERSION));
            if (ok) {
                ConfigDirtyTracker.getInstance().markCleanCurrentState();
                ConfigRecoveryManager.getInstance().clearRecoveryFor(target);
                WindowLifecycleController.getInstance().clearPendingPrompt();
            }
            return ok;
        } catch (Exception e) {
            System.err.println("[OpticumeClient] Auto-save failed for '" + clean + "': " + e.getMessage());
            return false;
        }
    }

    public void saveActiveConfigQuietly() {
        if (!initialized || activeConfigName == null || activeConfigName.isBlank()) {
            return;
        }
        if (PanicModule.isPanicActive()) {
            return;
        }
        if (!ConfigDirtyTracker.getInstance().isDirty()) {
            return;
        }
        if (canAutoSaveActive()) {
            if (performAutoSaveIfDirty()) {
                ConfigAutoSaveService.getInstance().markAutoSavedNow(System.currentTimeMillis());
            }
            return;
        }
        if (ConfigPolicyStore.getInstance().isRecoveryEnabled()) {
            ConfigRecoveryManager.getInstance().captureIfDirty("quiet_save");
        }
    }

    public void saveHudChangeQuietly() {
        saveActiveConfigQuietly();
    }

    public void onClientStopping() {
        if (!initialized || PanicModule.isPanicActive()) {
            return;
        }
        saveActiveConfigQuietly();
    }

    public boolean isBuiltInPreset(String name) {
        return BuiltInPresetFactory.isBuiltInPreset(name);
    }

    public static int compareFormatVersion(String v1, String v2) {
        return ConfigMigrator.compareFormatVersion(v1, v2);
    }

    private boolean writeJsonFile(File file, JsonObject obj) {
        try {
            AtomicFileWriter.writeUtf8(file, writer -> GSON.toJson(obj, writer));
            return true;
        } catch (Exception t) {
            System.err.println("[OpticumeClient] Failed to write config file: " + t.getMessage());
            return false;
        }
    }

    private boolean deserializeState(JsonObject root) {
        if (root == null) return false;
        if (!root.has("version") || !root.get("version").isJsonPrimitive()) {
            return false;
        }
        String cfgVersion = root.get("version").getAsString().trim();
        boolean isCurrent = CONFIG_FORMAT_VERSION.equals(cfgVersion);
        boolean isSupportedLegacy = !isCurrent && SUPPORTED_LEGACY_VERSIONS.contains(cfgVersion);
        if (!isCurrent && !isSupportedLegacy) {
            return false;
        }

        ToggleSoundsModule.setSuppressSounds(true);
        HudAlertBus.setSuppressAlerts(true);
        try (var ignored = ConfigDirtyTracker.suppressScope()) {
            boolean isPre120 = isSupportedLegacy && compareFormatVersion(cfgVersion, "1.2.0-26.3") < 0;
            boolean isPre121 = isSupportedLegacy && compareFormatVersion(cfgVersion, "1.2.1-26.3") < 0;
            boolean isPre153 = isSupportedLegacy && compareFormatVersion(cfgVersion, "1.5.3-26.3") < 0;
            boolean isPre154 = isSupportedLegacy && compareFormatVersion(cfgVersion, "1.5.4-26.3") < 0;
            boolean isPre155 = isSupportedLegacy && compareFormatVersion(cfgVersion, "1.5.5-26.3") < 0;
            ConfigSerializer.deserializeStateInner(root, baselineSnapshot, isPre120, isPre121, isPre153, isPre154, isPre155);
            return true;
        } finally {
            HudAlertBus.setSuppressAlerts(false);
            ToggleSoundsModule.setSuppressSounds(false);
        }
    }
}
