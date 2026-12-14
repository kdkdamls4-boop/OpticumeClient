package dev.opticumeclient.client.autobuy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.config.ClipboardCodec;
import dev.opticumeclient.client.modules.other.AutoBuyModule;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Manages independent AutoBuy profiles under {@code <gameDir>/opticumeclient/autobuy/configs/<name>.json},
 * persistent undo/default backups under {@code autobuy/backups/}, and {@code OC_AB1:} clipboard sharing.
 * Global seller banList, purchase history, lifetime stats, and AutoPay settings remain shared across profiles.
 */
public final class AutoBuyConfigManager {
    public static final String DEFAULT_PROFILE = "Default";
    private static final int SCHEMA_VERSION = 2;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final AutoBuyConfigManager INSTANCE = new AutoBuyConfigManager();

    public record ProfileSummary(
            String name,
            String sourcePreset,
            long updatedAt,
            long lastMarketParseAt,
            int enabledCount,
            int totalCount,
            int customCount,
            boolean active,
            boolean autoLoad
    ) {
    }

    private static final class ProfilePayload {
        int schemaVersion = SCHEMA_VERSION;
        String name = DEFAULT_PROFILE;
        String sourcePreset = "";
        long updatedAt = 0L;
        long lastMarketParseAt = 0L;
        String reason = "";
        SettingsSnapshot settings = new SettingsSnapshot();
        List<ItemEntry> entries = new ArrayList<>();
    }

    private static final class SettingsSnapshot {
        int clickIntervalTicks = 1;
        boolean autoRefresh = true;
        int refreshIntervalTicks = -1;
        int refreshSlot = -1;
        boolean minPriceEnabled = true;
        long minPrice = 15000L;
        boolean safeMode = true;
        int armorDurabilityPercent = 50;
        boolean autoSell = false;
        int sellDiscountPercent = 5;
        int relistDiscountPercent = 8;
        boolean autoRelist = false;
        int relistIntervalSeconds = 180;
        boolean autoParse = true;
        int parseIntervalSeconds = 600;
        int parsePercent = 80;
        long defaultPriceIfMissing = 50_000_000L;
        float delayPoint0 = 0.1F;
        float delayPoint1 = 0.14F;
        float delayPoint2 = 0.3F;
        float delayPoint3 = 0.28F;
    }

    private static final class MetaState {
        String activeProfile = DEFAULT_PROFILE;
        String autoLoadProfile = DEFAULT_PROFILE;
    }

    private Path rootDir;
    private Path configsDir;
    private Path backupsDir;
    private Path metaFile;
    private Path undoFile;
    private Path userDefaultFile;
    private Path legacyFile;

    private boolean initialized = false;
    private boolean suppressingProfileSync = false;
    private String activeProfile = DEFAULT_PROFILE;
    private String autoLoadProfile = DEFAULT_PROFILE;
    private String cachedUndoLabel = "";
    private boolean cachedHasUndo = false;

    private AutoBuyConfigManager() {
    }

    public static AutoBuyConfigManager getInstance() {
        return INSTANCE;
    }

    public static synchronized void resetForTests() {
        INSTANCE.initialized = false;
        INSTANCE.suppressingProfileSync = false;
        INSTANCE.rootDir = null;
        INSTANCE.configsDir = null;
        INSTANCE.backupsDir = null;
        INSTANCE.metaFile = null;
        INSTANCE.undoFile = null;
        INSTANCE.userDefaultFile = null;
        INSTANCE.legacyFile = null;
        INSTANCE.activeProfile = DEFAULT_PROFILE;
        INSTANCE.autoLoadProfile = DEFAULT_PROFILE;
        INSTANCE.cachedUndoLabel = "";
        INSTANCE.cachedHasUndo = false;
    }

    private Path resolveGameRoot() {
        Minecraft mc = null;
        try {
            mc = Minecraft.getInstance();
        } catch (Throwable ignored) {
        }
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        return gameDir.toPath().toAbsolutePath().normalize().resolve("opticumeclient").normalize();
    }

    private void ensurePaths() {
        Path resolvedRoot = resolveGameRoot();
        if (this.rootDir != null && this.rootDir.equals(resolvedRoot)) {
            return;
        }
        this.rootDir = resolvedRoot;
        this.configsDir = resolvedRoot.resolve("autobuy").resolve("configs").normalize();
        this.backupsDir = resolvedRoot.resolve("autobuy").resolve("backups").normalize();
        this.metaFile = resolvedRoot.resolve("autobuy").resolve("meta.json").normalize();
        this.undoFile = this.backupsDir.resolve("last_before_preset.json").normalize();
        this.userDefaultFile = this.backupsDir.resolve("user_default.json").normalize();
        this.legacyFile = resolvedRoot.resolve("autobuy.json").normalize();
    }

    private void ensureDirectories() {
        ensurePaths();
        try {
            Files.createDirectories(this.configsDir);
            Files.createDirectories(this.backupsDir);
        } catch (Exception e) {
            System.err.println("[AutoBuy] Failed to create autobuy profile dirs: " + e.getMessage());
        }
    }

    public synchronized void ensureInitialized() {
        Path expectedRoot = resolveGameRoot();
        if (this.initialized && expectedRoot.equals(this.rootDir)) {
            return;
        }
        ensureDirectories();

        if (ItemDatabase.LIST.isEmpty()) {
            ItemDatabase.reload();
        }

        MetaState meta = readMeta();
        this.autoLoadProfile = isSafeProfileName(meta.autoLoadProfile)
                ? sanitizeProfileName(meta.autoLoadProfile) : DEFAULT_PROFILE;
        this.activeProfile = isSafeProfileName(meta.activeProfile)
                ? sanitizeProfileName(meta.activeProfile) : this.autoLoadProfile;

        Path defaultFile = resolveProfilePath(DEFAULT_PROFILE);
        boolean firstMigration = !Files.exists(defaultFile);

        AutoBuyConfig cfg = AutoBuyConfig.INSTANCE;
        if (firstMigration) {
            cfg.reconcileWithDatabase();
            ProfilePayload initial = captureFromConfig(DEFAULT_PROFILE, cfg, "");
            writePayload(defaultFile, initial);
            if (!Files.exists(this.userDefaultFile)) {
                writePayload(this.userDefaultFile, initial);
            }
        } else if (!Files.exists(this.userDefaultFile)) {
            ProfilePayload def = readPayload(defaultFile);
            if (def != null) {
                writePayload(this.userDefaultFile, def);
            }
        }

        String targetProfile = this.autoLoadProfile;
        Path targetPath = safeExistingProfilePath(targetProfile);
        if (targetPath == null) {
            targetProfile = DEFAULT_PROFILE;
            targetPath = defaultFile;
        }
        ProfilePayload loaded = readPayload(targetPath);
        if (loaded != null) {
            applyPayloadToConfig(loaded, cfg);
        }
        this.activeProfile = targetProfile;
        cfg.profileName = targetProfile;
        cfg.schemaVersion = SCHEMA_VERSION;
        refreshUndoCache();
        writeMeta();
        this.initialized = true;
    }

    synchronized void syncActiveProfileOnSave(AutoBuyConfig cfg) {
        if (!this.initialized || this.suppressingProfileSync || cfg == null) {
            return;
        }
        ensureDirectories();
        String name = isSafeProfileName(this.activeProfile) ? sanitizeProfileName(this.activeProfile) : DEFAULT_PROFILE;
        Path target = resolveProfilePath(name);
        ProfilePayload payload = captureFromConfig(name, cfg, "");
        writePayload(target, payload);
    }

    public synchronized String getActiveProfileName() {
        ensureInitialized();
        return this.activeProfile;
    }

    public synchronized String getAutoLoadProfileName() {
        ensureInitialized();
        return this.autoLoadProfile;
    }

    public synchronized boolean setAutoLoadProfile(String name) {
        ensureInitialized();
        if (!isSafeProfileName(name)) {
            return false;
        }
        String clean = sanitizeProfileName(name);
        if (!Files.exists(resolveProfilePath(clean))) {
            return false;
        }
        this.autoLoadProfile = clean;
        writeMeta();
        return true;
    }

    public synchronized List<String> listProfileNames() {
        ensureInitialized();
        List<String> names = new ArrayList<>();
        File[] files = this.configsDir.toFile().listFiles((dir, f) -> f.toLowerCase(Locale.ROOT).endsWith(".json"));
        if (files != null) {
            for (File f : files) {
                String n = f.getName();
                String base = n.substring(0, n.length() - 5);
                if (!base.isBlank() && !DEFAULT_PROFILE.equalsIgnoreCase(base)) {
                    names.add(base);
                }
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        if (Files.exists(resolveProfilePath(DEFAULT_PROFILE))) {
            names.add(0, DEFAULT_PROFILE);
        } else if (names.isEmpty()) {
            names.add(DEFAULT_PROFILE);
        }
        return names;
    }

    public synchronized List<ProfileSummary> listProfiles() {
        ensureInitialized();
        List<ProfileSummary> result = new ArrayList<>();
        for (String name : listProfileNames()) {
            Path p = resolveProfilePath(name);
            ProfilePayload payload = readPayload(p);
            int total = 0;
            int enabled = 0;
            int custom = 0;
            String preset = "";
            long updated = 0L;
            long lastParse = 0L;
            if (payload != null) {
                preset = payload.sourcePreset != null ? payload.sourcePreset : "";
                updated = payload.updatedAt;
                lastParse = payload.lastMarketParseAt;
                if (payload.entries != null) {
                    for (ItemEntry e : payload.entries) {
                        if (e == null) continue;
                        total++;
                        if (e.enabled) enabled++;
                        if (e.userAdded) custom++;
                    }
                }
            }
            result.add(new ProfileSummary(
                    name,
                    preset,
                    updated,
                    lastParse,
                    enabled,
                    total,
                    custom,
                    name.equalsIgnoreCase(this.activeProfile),
                    name.equalsIgnoreCase(this.autoLoadProfile)
            ));
        }
        return result;
    }

    public synchronized boolean profileExists(String name) {
        ensureInitialized();
        if (!isSafeProfileName(name)) return false;
        return Files.exists(resolveProfilePath(sanitizeProfileName(name)));
    }

    public synchronized boolean createProfile(String name, boolean copyCurrent) {
        ensureInitialized();
        if (!isSafeProfileName(name)) {
            return false;
        }
        String clean = sanitizeProfileName(name);
        Path target = resolveProfilePath(clean);
        if (Files.exists(target)) {
            return false;
        }

        captureUndoSnapshot("До создания «" + clean + "»");
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (!copyCurrent) {
            resetConfigProfileToBlank(cfg);
        }
        cfg.profileName = clean;
        this.activeProfile = clean;
        writePayload(target, captureFromConfig(clean, cfg, ""));
        writeMeta();
        saveWithoutProfileRecursion();
        pullModuleFromConfig(cfg);
        return true;
    }

    public synchronized boolean saveProfile(String name) {
        ensureInitialized();
        if (!isSafeProfileName(name)) {
            return false;
        }
        String clean = sanitizeProfileName(name);
        Path target = resolveProfilePath(clean);
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        cfg.profileName = clean;
        this.activeProfile = clean;
        writePayload(target, captureFromConfig(clean, cfg, ""));
        writeMeta();
        saveWithoutProfileRecursion();
        return true;
    }

    public synchronized boolean loadProfile(String name) {
        ensureInitialized();
        if (!isSafeProfileName(name)) {
            return false;
        }
        String clean = sanitizeProfileName(name);
        Path target = resolveProfilePath(clean);
        if (!Files.exists(target)) {
            return false;
        }
        ProfilePayload payload = readPayload(target);
        if (payload == null) {
            return false;
        }

        if (!clean.equalsIgnoreCase(this.activeProfile)) {
            captureUndoSnapshot("До загрузки «" + clean + "»");
        }
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        applyPayloadToConfig(payload, cfg);
        this.activeProfile = clean;
        cfg.profileName = clean;
        writeMeta();
        saveWithoutProfileRecursion();
        pullModuleFromConfig(cfg);
        return true;
    }

    public synchronized boolean renameProfile(String oldName, String newName) {
        ensureInitialized();
        if (!isSafeProfileName(oldName) || !isSafeProfileName(newName)) {
            return false;
        }
        String cleanOld = sanitizeProfileName(oldName);
        String cleanNew = sanitizeProfileName(newName);
        if (DEFAULT_PROFILE.equalsIgnoreCase(cleanOld) || cleanOld.equalsIgnoreCase(cleanNew)) {
            return false;
        }
        Path oldPath = resolveProfilePath(cleanOld);
        Path newPath = resolveProfilePath(cleanNew);
        if (!Files.exists(oldPath) || Files.exists(newPath)) {
            return false;
        }
        ProfilePayload payload = readPayload(oldPath);
        if (payload == null) {
            return false;
        }
        payload.name = cleanNew;
        payload.updatedAt = System.currentTimeMillis();
        writePayload(newPath, payload);
        try {
            Files.deleteIfExists(oldPath);
        } catch (Exception e) {
            return false;
        }
        if (this.activeProfile.equalsIgnoreCase(cleanOld)) {
            this.activeProfile = cleanNew;
            AutoBuyConfig.cfg().profileName = cleanNew;
        }
        if (this.autoLoadProfile.equalsIgnoreCase(cleanOld)) {
            this.autoLoadProfile = cleanNew;
        }
        writeMeta();
        saveWithoutProfileRecursion();
        return true;
    }

    public synchronized boolean deleteProfile(String name) {
        ensureInitialized();
        if (!isSafeProfileName(name)) {
            return false;
        }
        String clean = sanitizeProfileName(name);
        if (DEFAULT_PROFILE.equalsIgnoreCase(clean)) {
            return false;
        }
        Path target = resolveProfilePath(clean);
        if (!Files.exists(target)) {
            return false;
        }
        try {
            Files.deleteIfExists(target);
        } catch (Exception e) {
            return false;
        }
        if (this.autoLoadProfile.equalsIgnoreCase(clean)) {
            this.autoLoadProfile = DEFAULT_PROFILE;
        }
        if (this.activeProfile.equalsIgnoreCase(clean)) {
            this.activeProfile = DEFAULT_PROFILE;
            Path defPath = resolveProfilePath(DEFAULT_PROFILE);
            ProfilePayload defPayload = readPayload(defPath);
            if (defPayload != null) {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                applyPayloadToConfig(defPayload, cfg);
                cfg.profileName = DEFAULT_PROFILE;
                pullModuleFromConfig(cfg);
            }
        }
        writeMeta();
        saveWithoutProfileRecursion();
        return true;
    }

    public synchronized String exportActiveProfileCode() {
        ensureInitialized();
        return exportProfileCode(this.activeProfile);
    }

    public synchronized String exportProfileCode(String name) {
        ensureInitialized();
        String clean = isSafeProfileName(name) ? sanitizeProfileName(name) : this.activeProfile;
        ProfilePayload payload;
        if (clean.equalsIgnoreCase(this.activeProfile)) {
            payload = captureFromConfig(clean, AutoBuyConfig.cfg(), "");
        } else {
            Path p = resolveProfilePath(clean);
            payload = Files.exists(p) ? readPayload(p) : null;
            if (payload == null) {
                throw new IllegalArgumentException("Profile not found: " + clean);
            }
        }
        JsonObject obj = GSON.toJsonTree(payload).getAsJsonObject();
        obj.remove("reason");
        return ClipboardCodec.encode(ClipboardCodec.AUTOBUY_PREFIX, obj);
    }

    public synchronized String importProfileCode(String code, String preferredName) {
        ensureInitialized();
        JsonObject root = ClipboardCodec.decode(
                code,
                ClipboardCodec.AUTOBUY_PREFIX,
                ClipboardCodec.MAX_AUTOBUY_CHARS,
                ClipboardCodec.MAX_AUTOBUY_BYTES
        );
        if (!root.has("entries") || !root.get("entries").isJsonArray()) {
            throw new IllegalArgumentException("AutoBuy profile code missing 'entries' array");
        }
        ProfilePayload payload = GSON.fromJson(root, ProfilePayload.class);
        if (payload == null || payload.entries == null) {
            throw new IllegalArgumentException("Failed to parse AutoBuy profile payload");
        }

        String rawName = null;
        if (preferredName != null && !preferredName.isBlank()) {
            rawName = preferredName.trim();
        } else if (root.has("name") && root.get("name").isJsonPrimitive()) {
            rawName = root.get("name").getAsString().trim();
        }
        String baseName = sanitizeProfileName(rawName == null || rawName.isBlank() ? "Imported" : rawName);
        if (DEFAULT_PROFILE.equalsIgnoreCase(baseName)) {
            baseName = "Imported";
        }
        String uniqueName = baseName;
        int idx = 2;
        while (DEFAULT_PROFILE.equalsIgnoreCase(uniqueName) || Files.exists(resolveProfilePath(uniqueName))) {
            String suffix = " " + idx++;
            int maxBase = Math.max(1, 32 - suffix.length());
            String head = baseName.length() > maxBase ? baseName.substring(0, maxBase).trim() : baseName;
            uniqueName = (head.isEmpty() ? "Imported" : head) + suffix;
        }

        captureUndoSnapshot("До импорта «" + uniqueName + "»");
        payload.name = uniqueName;
        payload.schemaVersion = SCHEMA_VERSION;
        payload.updatedAt = System.currentTimeMillis();

        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        applyPayloadToConfig(payload, cfg);
        this.activeProfile = uniqueName;
        cfg.profileName = uniqueName;
        writePayload(resolveProfilePath(uniqueName), captureFromConfig(uniqueName, cfg, ""));
        writeMeta();
        saveWithoutProfileRecursion();
        pullModuleFromConfig(cfg);
        return uniqueName;
    }

    public synchronized void captureUndoSnapshot(String reason) {
        ensureInitialized();
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        ProfilePayload snapshot = captureFromConfig(this.activeProfile, cfg, reason == null ? "" : reason);
        writePayload(this.undoFile, snapshot);
        this.cachedHasUndo = true;
        this.cachedUndoLabel = snapshot.reason;
    }

    public synchronized boolean hasUndoSnapshot() {
        ensureInitialized();
        return this.cachedHasUndo && Files.exists(this.undoFile);
    }

    public synchronized String getUndoLabel() {
        ensureInitialized();
        return this.cachedUndoLabel == null ? "" : this.cachedUndoLabel;
    }

    public synchronized boolean restoreUndoSnapshot() {
        ensureInitialized();
        if (!Files.exists(this.undoFile)) {
            this.cachedHasUndo = false;
            this.cachedUndoLabel = "";
            return false;
        }
        ProfilePayload snapshot = readPayload(this.undoFile);
        if (snapshot == null) {
            return false;
        }
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        applyPayloadToConfig(snapshot, cfg);
        if (isSafeProfileName(snapshot.name)) {
            String targetName = sanitizeProfileName(snapshot.name);
            if (Files.exists(resolveProfilePath(targetName))) {
                this.activeProfile = targetName;
            }
        }
        cfg.profileName = this.activeProfile;
        writePayload(resolveProfilePath(this.activeProfile), captureFromConfig(this.activeProfile, cfg, ""));
        writeMeta();
        saveWithoutProfileRecursion();
        pullModuleFromConfig(cfg);
        return true;
    }

    public synchronized boolean saveUserDefault() {
        ensureInitialized();
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        ProfilePayload payload = captureFromConfig(DEFAULT_PROFILE, cfg, "Мой Default");
        writePayload(this.userDefaultFile, payload);
        return true;
    }

    public synchronized boolean hasUserDefault() {
        ensureInitialized();
        return Files.exists(this.userDefaultFile);
    }

    public synchronized boolean restoreUserDefault() {
        ensureInitialized();
        if (!Files.exists(this.userDefaultFile)) {
            return false;
        }
        ProfilePayload snapshot = readPayload(this.userDefaultFile);
        if (snapshot == null) {
            return false;
        }
        captureUndoSnapshot("До «Мой Default»");
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        applyPayloadToConfig(snapshot, cfg);
        cfg.profileName = this.activeProfile;
        writePayload(resolveProfilePath(this.activeProfile), captureFromConfig(this.activeProfile, cfg, ""));
        writeMeta();
        saveWithoutProfileRecursion();
        pullModuleFromConfig(cfg);
        return true;
    }

    public synchronized void resetToEmptyDefault() {
        ensureInitialized();
        captureUndoSnapshot("До пустого сброса");
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        resetConfigProfileToBlank(cfg);
        cfg.profileName = this.activeProfile;
        writePayload(resolveProfilePath(this.activeProfile), captureFromConfig(this.activeProfile, cfg, ""));
        saveWithoutProfileRecursion();
        pullModuleFromConfig(cfg);
    }

    public static boolean isSafeProfileName(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        if (raw.indexOf('/') >= 0 || raw.indexOf('\\') >= 0 || raw.contains("..") || raw.indexOf('\0') >= 0) {
            return false;
        }
        String trimmed = raw.trim();
        if (".".equals(trimmed) || trimmed.startsWith(".")) {
            return false;
        }
        return !sanitizeProfileNameRaw(trimmed).isEmpty();
    }

    public static String sanitizeProfileName(String raw) {
        String cleaned = sanitizeProfileNameRaw(raw);
        return cleaned.isEmpty() ? "Custom" : cleaned;
    }

    private static String sanitizeProfileNameRaw(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim()
                .replaceAll("[^a-zA-Z0-9а-яА-ЯёЁ_\\- ]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.length() > 32) {
            cleaned = cleaned.substring(0, 32).trim();
        }
        return cleaned;
    }

    private Path resolveProfilePath(String cleanOrRawName) {
        ensureDirectories();
        if (!isSafeProfileName(cleanOrRawName)) {
            throw new IllegalArgumentException("Unsafe AutoBuy profile name: " + cleanOrRawName);
        }
        String clean = sanitizeProfileName(cleanOrRawName);
        Path base = this.configsDir.toAbsolutePath().normalize();
        Path resolved = base.resolve(clean + ".json").normalize();
        if (!resolved.startsWith(base) || !resolved.getParent().equals(base)) {
            throw new IllegalArgumentException("Path traversal detected for AutoBuy profile: " + cleanOrRawName);
        }
        return resolved;
    }

    private Path safeExistingProfilePath(String name) {
        if (!isSafeProfileName(name)) {
            return null;
        }
        Path p = resolveProfilePath(name);
        return Files.exists(p) ? p : null;
    }

    private void saveWithoutProfileRecursion() {
        boolean prev = this.suppressingProfileSync;
        this.suppressingProfileSync = true;
        try {
            AutoBuyConfig.save();
        } finally {
            this.suppressingProfileSync = prev;
        }
    }

    private static void pullModuleFromConfig(AutoBuyConfig cfg) {
        try {
            AutoBuyModule mod = AutoBuyModule.getInstance();
            if (mod != null) {
                mod.pullFromConfig(cfg);
            }
        } catch (Throwable ignored) {
        }
    }

    private void refreshUndoCache() {
        if (Files.exists(this.undoFile)) {
            ProfilePayload undo = readPayload(this.undoFile);
            if (undo != null) {
                this.cachedHasUndo = true;
                this.cachedUndoLabel = undo.reason != null ? undo.reason : "";
                return;
            }
        }
        this.cachedHasUndo = false;
        this.cachedUndoLabel = "";
    }

    private static void resetConfigProfileToBlank(AutoBuyConfig cfg) {
        synchronized (AutoBuyConfig.class) {
            AutoBuyConfig defaults = new AutoBuyConfig();
            cfg.clickIntervalTicks = defaults.clickIntervalTicks;
            cfg.autoRefresh = defaults.autoRefresh;
            cfg.refreshIntervalTicks = defaults.refreshIntervalTicks;
            cfg.refreshSlot = defaults.refreshSlot;
            cfg.minPriceEnabled = defaults.minPriceEnabled;
            cfg.minPrice = defaults.minPrice;
            cfg.safeMode = defaults.safeMode;
            cfg.armorDurabilityPercent = defaults.armorDurabilityPercent;
            cfg.autoSell = false;
            cfg.sellDiscountPercent = defaults.sellDiscountPercent;
            cfg.relistDiscountPercent = defaults.relistDiscountPercent;
            cfg.autoRelist = false;
            cfg.relistIntervalSeconds = defaults.relistIntervalSeconds;
            cfg.autoParse = defaults.autoParse;
            cfg.parseIntervalSeconds = defaults.parseIntervalSeconds;
            cfg.parsePercent = defaults.parsePercent;
            cfg.defaultPriceIfMissing = defaults.defaultPriceIfMissing;
            cfg.delayPoint0 = defaults.delayPoint0;
            cfg.delayPoint1 = defaults.delayPoint1;
            cfg.delayPoint2 = defaults.delayPoint2;
            cfg.delayPoint3 = defaults.delayPoint3;
            cfg.sourcePreset = "";
            cfg.lastMarketParseAt = 0L;

            if (cfg.entries == null) {
                cfg.entries = new ArrayList<>();
            }
            for (ItemEntry e : cfg.entries) {
                if (e != null) {
                    e.enabled = false;
                    e.maxUnitPrice = 0L;
                    e.marketPrice = 0L;
                }
            }
            cfg.reconcileWithDatabase();
            AutoBuyConfig.markDirty();
        }
    }

    private static ProfilePayload captureFromConfig(String profileName, AutoBuyConfig cfg, String reason) {
        synchronized (AutoBuyConfig.class) {
            ProfilePayload payload = new ProfilePayload();
            payload.schemaVersion = SCHEMA_VERSION;
            payload.name = profileName;
            payload.sourcePreset = cfg.sourcePreset != null ? cfg.sourcePreset : "";
            payload.updatedAt = System.currentTimeMillis();
            payload.lastMarketParseAt = cfg.lastMarketParseAt;
            payload.reason = reason != null ? reason : "";

            SettingsSnapshot s = payload.settings;
            s.clickIntervalTicks = cfg.clickIntervalTicks;
            s.autoRefresh = cfg.autoRefresh;
            s.refreshIntervalTicks = cfg.refreshIntervalTicks;
            s.refreshSlot = cfg.refreshSlot;
            s.minPriceEnabled = cfg.minPriceEnabled;
            s.minPrice = cfg.minPrice;
            s.safeMode = cfg.safeMode;
            s.armorDurabilityPercent = cfg.armorDurabilityPercent;
            s.autoSell = cfg.autoSell;
            s.sellDiscountPercent = cfg.sellDiscountPercent;
            s.relistDiscountPercent = cfg.relistDiscountPercent;
            s.autoRelist = cfg.autoRelist;
            s.relistIntervalSeconds = cfg.relistIntervalSeconds;
            s.autoParse = cfg.autoParse;
            s.parseIntervalSeconds = cfg.parseIntervalSeconds;
            s.parsePercent = cfg.parsePercent;
            s.defaultPriceIfMissing = cfg.defaultPriceIfMissing;
            s.delayPoint0 = cfg.delayPoint0;
            s.delayPoint1 = cfg.delayPoint1;
            s.delayPoint2 = cfg.delayPoint2;
            s.delayPoint3 = cfg.delayPoint3;

            payload.entries = new ArrayList<>();
            if (cfg.entries != null) {
                for (ItemEntry e : cfg.entries) {
                    if (e != null) {
                        payload.entries.add(e.copy());
                    }
                }
            }
            return payload;
        }
    }

    private static void applyPayloadToConfig(ProfilePayload payload, AutoBuyConfig cfg) {
        synchronized (AutoBuyConfig.class) {
            if (payload.settings != null) {
                SettingsSnapshot s = payload.settings;
                cfg.clickIntervalTicks = s.clickIntervalTicks;
                cfg.autoRefresh = s.autoRefresh;
                cfg.refreshIntervalTicks = s.refreshIntervalTicks;
                cfg.refreshSlot = s.refreshSlot;
                cfg.minPriceEnabled = s.minPriceEnabled;
                cfg.minPrice = Math.max(0L, s.minPrice);
                cfg.safeMode = s.safeMode;
                cfg.armorDurabilityPercent = Math.max(0, Math.min(100, s.armorDurabilityPercent));
                cfg.autoSell = s.autoSell;
                cfg.sellDiscountPercent = Math.max(0, Math.min(90, s.sellDiscountPercent));
                cfg.relistDiscountPercent = Math.max(0, Math.min(90, s.relistDiscountPercent));
                cfg.autoRelist = s.autoRelist;
                cfg.relistIntervalSeconds = Math.max(10, s.relistIntervalSeconds);
                cfg.autoParse = s.autoParse;
                cfg.parseIntervalSeconds = Math.max(30, s.parseIntervalSeconds);
                cfg.parsePercent = Math.max(1, Math.min(100, s.parsePercent));
                cfg.defaultPriceIfMissing = Math.max(0L, s.defaultPriceIfMissing);
                cfg.delayPoint0 = s.delayPoint0;
                cfg.delayPoint1 = s.delayPoint1;
                cfg.delayPoint2 = s.delayPoint2;
                cfg.delayPoint3 = s.delayPoint3;
                cfg.clampDelayCurve();
            }
            cfg.sourcePreset = payload.sourcePreset != null ? payload.sourcePreset : "";
            cfg.lastMarketParseAt = payload.lastMarketParseAt;

            List<ItemEntry> copied = new ArrayList<>();
            if (payload.entries != null) {
                for (ItemEntry e : payload.entries) {
                    if (e != null) {
                        copied.add(e.copy());
                    }
                }
            }
            cfg.entries = copied;
            cfg.reconcileWithDatabase();
            AutoBuyConfig.markDirty();
        }
    }

    private MetaState readMeta() {
        try {
            if (Files.exists(this.metaFile)) {
                String json = Files.readString(this.metaFile, StandardCharsets.UTF_8);
                MetaState m = GSON.fromJson(json, MetaState.class);
                if (m != null) return m;
            }
        } catch (Exception ignored) {
        }
        return new MetaState();
    }

    private void writeMeta() {
        MetaState meta = new MetaState();
        meta.activeProfile = this.activeProfile;
        meta.autoLoadProfile = this.autoLoadProfile;
        try {
            String json = GSON.toJson(meta);
            AtomicFileWriter.writeUtf8(this.metaFile.toFile(), w -> w.write(json));
        } catch (Exception e) {
            System.err.println("[AutoBuy] Failed to write meta.json: " + e.getMessage());
        }
    }

    private ProfilePayload readPayload(Path path) {
        try {
            if (!Files.exists(path)) return null;
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            JsonElement el = JsonParser.parseString(raw);
            if (el == null || !el.isJsonObject()) return null;
            ProfilePayload payload = GSON.fromJson(el, ProfilePayload.class);
            if (payload == null) return null;
            if (payload.entries == null) payload.entries = new ArrayList<>();
            return payload;
        } catch (Exception e) {
            System.err.println("[AutoBuy] Failed to read profile " + path.getFileName() + ": " + e.getMessage());
            return null;
        }
    }

    private void writePayload(Path path, ProfilePayload payload) {
        try {
            String json = GSON.toJson(payload);
            AtomicFileWriter.writeUtf8(path.toFile(), w -> w.write(json));
        } catch (Exception e) {
            System.err.println("[AutoBuy] Failed to write profile " + path.getFileName() + ": " + e.getMessage());
        }
    }
}
