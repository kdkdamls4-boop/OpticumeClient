package dev.opticumeclient.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Crash-safe configuration recovery manager.
 * <p>
 * Writes snapshots into {@code <gameDir>/opticumeclient/recovery/_recovery.json} (rotating previous
 * snapshots to {@code _recovery.prev.json}), completely isolated from {@code configs/} so
 * {@link ConfigManager#listConfigs()} never picks them up and original config files are never
 * overwritten automatically.
 */
public final class ConfigRecoveryManager {
    private static final ConfigRecoveryManager INSTANCE = new ConfigRecoveryManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String RECOVERY_DIR_NAME = "recovery";
    private static final String RECOVERY_FILE_NAME = "_recovery.json";
    private static final String PREV_RECOVERY_FILE_NAME = "_recovery.prev.json";

    private File recoveryDir;
    private File recoveryFile;
    private File prevRecoveryFile;
    private String cachedGameDirPath;

    private boolean hasPendingRecovery = false;
    private String pendingSourceConfig = null;
    private long pendingSavedAtEpochMs = 0L;
    private String pendingReason = "";
    private long pendingDirtyRevision = 0L;
    private JsonObject pendingPayload = null;

    private long lastWrittenRevision = -1L;
    private long lastWriteTimeMs = 0L;

    private ConfigRecoveryManager() {
    }

    public static ConfigRecoveryManager getInstance() {
        return INSTANCE;
    }

    private synchronized void ensureDirectories() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (recoveryDir != null && resolvedPath.equals(cachedGameDirPath)) {
            return;
        }
        cachedGameDirPath = resolvedPath;
        File root = new File(gameDir, "opticumeclient");
        recoveryDir = new File(root, RECOVERY_DIR_NAME);
        if (!recoveryDir.exists()) {
            recoveryDir.mkdirs();
        }
        recoveryFile = new File(recoveryDir, RECOVERY_FILE_NAME);
        prevRecoveryFile = new File(recoveryDir, PREV_RECOVERY_FILE_NAME);
    }

    public synchronized void onStartupScan() {
        ensureDirectories();
        hasPendingRecovery = false;
        pendingSourceConfig = null;
        pendingSavedAtEpochMs = 0L;
        pendingReason = "";
        pendingDirtyRevision = 0L;
        pendingPayload = null;

        if (recoveryFile == null || !recoveryFile.isFile()) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(recoveryFile.toPath(), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(reader);
            if (el == null || !el.isJsonObject()) {
                return;
            }
            JsonObject root = el.getAsJsonObject();
            if (!isValidRecoveryPayload(root)) {
                return;
            }
            parseRecoveryMeta(root);
            pendingPayload = root;
            hasPendingRecovery = true;
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to inspect _recovery.json: " + t.getMessage());
        }
    }

    private static boolean isValidRecoveryPayload(JsonObject root) {
        return root != null
                && root.has("version") && root.get("version").isJsonPrimitive()
                && root.has("modules") && root.get("modules").isJsonObject();
    }

    private void parseRecoveryMeta(JsonObject root) {
        if (root.has("recoveryMeta") && root.get("recoveryMeta").isJsonObject()) {
            JsonObject meta = root.getAsJsonObject("recoveryMeta");
            pendingSourceConfig = (meta.has("sourceConfig") && meta.get("sourceConfig").isJsonPrimitive())
                    ? meta.get("sourceConfig").getAsString().trim()
                    : "Default";
            pendingSavedAtEpochMs = (meta.has("savedAtEpochMs") && meta.get("savedAtEpochMs").isJsonPrimitive())
                    ? meta.get("savedAtEpochMs").getAsLong()
                    : recoveryFile.lastModified();
            pendingReason = (meta.has("reason") && meta.get("reason").isJsonPrimitive())
                    ? meta.get("reason").getAsString().trim()
                    : "auto";
            pendingDirtyRevision = (meta.has("dirtyRevision") && meta.get("dirtyRevision").isJsonPrimitive())
                    ? meta.get("dirtyRevision").getAsLong()
                    : 0L;
        } else {
            pendingSourceConfig = "Default";
            pendingSavedAtEpochMs = recoveryFile != null ? recoveryFile.lastModified() : 0L;
            pendingReason = "unknown";
            pendingDirtyRevision = 0L;
        }
    }

    public synchronized boolean captureIfDirty(String reason) {
        ConfigManager cm = ConfigManager.getInstance();
        if (!cm.isInitialized()) {
            return false;
        }
        if (!ConfigPolicyStore.getInstance().isRecoveryEnabled()) {
            return false;
        }
        if (PanicModule.isPanicActive()) {
            return false;
        }
        ConfigDirtyTracker tracker = ConfigDirtyTracker.getInstance();
        if (!tracker.isDirty()) {
            return false;
        }
        long rev = tracker.getMutationRevision();
        ensureDirectories();
        if (rev == lastWrittenRevision && recoveryFile != null && recoveryFile.isFile()) {
            return false;
        }

        try {
            if (recoveryFile.isFile()) {
                Files.copy(recoveryFile.toPath(), prevRecoveryFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Throwable ignored) {
        }

        JsonObject snapshot = ConfigSerializer.serializeCurrentState(ConfigManager.CONFIG_FORMAT_VERSION);
        long now = System.currentTimeMillis();
        JsonObject meta = new JsonObject();
        String source = cm.getActiveConfigName();
        meta.addProperty("sourceConfig", source != null ? source : "Default");
        meta.addProperty("savedAtEpochMs", now);
        meta.addProperty("reason", reason != null && !reason.isBlank() ? reason : "periodic");
        meta.addProperty("dirtyRevision", rev);
        snapshot.add("recoveryMeta", meta);

        try {
            AtomicFileWriter.writeUtf8(recoveryFile, writer -> GSON.toJson(snapshot, writer));
            lastWrittenRevision = rev;
            lastWriteTimeMs = now;
            hasPendingRecovery = false;
            pendingPayload = null;
            pendingSourceConfig = source;
            return true;
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to write _recovery.json: " + t.getMessage());
            return false;
        }
    }

    public synchronized boolean restoreRecovery() {
        ensureDirectories();
        JsonObject payload = pendingPayload;
        String source = pendingSourceConfig;
        if (payload == null && recoveryFile != null && recoveryFile.isFile()) {
            try (Reader reader = Files.newBufferedReader(recoveryFile.toPath(), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (el != null && el.isJsonObject() && isValidRecoveryPayload(el.getAsJsonObject())) {
                    payload = el.getAsJsonObject();
                    parseRecoveryMeta(payload);
                    source = pendingSourceConfig;
                }
            } catch (Throwable ignored) {
            }
        }
        if (payload == null) {
            hasPendingRecovery = false;
            return false;
        }
        boolean ok = ConfigManager.getInstance().restoreFromRecovery(source, payload);
        if (ok) {
            hasPendingRecovery = false;
            pendingPayload = null;
            WindowLifecycleController.getInstance().clearPendingPrompt();
        }
        return ok;
    }

    public synchronized String saveRecoveryAs(String targetName) {
        boolean prevHasPending = hasPendingRecovery;
        JsonObject prevPayload = pendingPayload;
        String prevSource = pendingSourceConfig;
        if (!restoreRecovery()) {
            return null;
        }
        ConfigManager cm = ConfigManager.getInstance();
        String candidate = (targetName != null && !targetName.isBlank())
                ? targetName.trim()
                : ((pendingSourceConfig != null && !pendingSourceConfig.isBlank()) ? pendingSourceConfig + " Recovered" : "Recovered");
        if (cm.saveConfig(candidate)) {
            clearRecovery();
            return cm.getActiveConfigName();
        }
        hasPendingRecovery = prevHasPending;
        pendingPayload = prevPayload;
        pendingSourceConfig = prevSource;
        return null;
    }

    public synchronized void dismissPendingRecovery() {
        clearRecovery();
    }

    public synchronized void clearRecovery() {
        ensureDirectories();
        hasPendingRecovery = false;
        pendingSourceConfig = null;
        pendingSavedAtEpochMs = 0L;
        pendingReason = "";
        pendingDirtyRevision = 0L;
        pendingPayload = null;
        lastWrittenRevision = -1L;
        try {
            if (recoveryFile != null) {
                Files.deleteIfExists(recoveryFile.toPath());
            }
        } catch (Throwable ignored) {
        }
    }

    public synchronized void clearRecoveryFor(String sourceConfig) {
        if (sourceConfig == null || sourceConfig.isBlank()) {
            clearRecovery();
            return;
        }
        ensureDirectories();
        String onDiskSource = pendingSourceConfig;
        if (onDiskSource == null && recoveryFile != null && recoveryFile.isFile()) {
            try (Reader reader = Files.newBufferedReader(recoveryFile.toPath(), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (el != null && el.isJsonObject()) {
                    JsonObject root = el.getAsJsonObject();
                    if (root.has("recoveryMeta") && root.get("recoveryMeta").isJsonObject()) {
                        JsonObject meta = root.getAsJsonObject("recoveryMeta");
                        if (meta.has("sourceConfig") && meta.get("sourceConfig").isJsonPrimitive()) {
                            onDiskSource = meta.get("sourceConfig").getAsString().trim();
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (onDiskSource == null || onDiskSource.equalsIgnoreCase(sourceConfig.trim())) {
            clearRecovery();
        }
    }

    public synchronized boolean hasPendingRecovery() {
        return hasPendingRecovery;
    }

    public synchronized String getPendingSourceConfig() {
        return pendingSourceConfig != null ? pendingSourceConfig : "Default";
    }

    public synchronized long getPendingSavedAtEpochMs() {
        return pendingSavedAtEpochMs;
    }

    public synchronized String getPendingReason() {
        return pendingReason != null ? pendingReason : "";
    }

    public synchronized long getPendingDirtyRevision() {
        return pendingDirtyRevision;
    }

    public synchronized long getLastWriteTimeMs() {
        return lastWriteTimeMs;
    }

    public synchronized String formatPendingTimestamp() {
        if (pendingSavedAtEpochMs <= 0L) {
            return "--:--";
        }
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(pendingSavedAtEpochMs));
    }

    public File getRecoveryFile() {
        ensureDirectories();
        return recoveryFile;
    }

    public File getPrevRecoveryFile() {
        ensureDirectories();
        return prevRecoveryFile;
    }

    public synchronized void resetForTests() {
        recoveryDir = null;
        recoveryFile = null;
        prevRecoveryFile = null;
        cachedGameDirPath = null;
        hasPendingRecovery = false;
        pendingSourceConfig = null;
        pendingSavedAtEpochMs = 0L;
        pendingReason = "";
        pendingDirtyRevision = 0L;
        pendingPayload = null;
        lastWrittenRevision = -1L;
        lastWriteTimeMs = 0L;
    }
}
