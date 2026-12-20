package dev.opticumeclient.client.modules.optimization;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Crash-safe persistent store for original vanilla {@link Options} values overridden by
 * {@link VideoOptimizerModule} or {@link FrameSyncModule}.
 * <p>
 * Values are written to {@code <gameDir>/opticumeclient/options_backup.json} only when a key is not
 * already backed up, preventing restarts with optimization modules enabled from overwriting the
 * player's true originals. On {@code CLIENT_STOPPING}, {@link #restoreAllOnShutdown(Options)} restores
 * all originals and explicitly calls {@link Options#save()}.
 */
public final class OptionsBackupStore {
    private static final OptionsBackupStore INSTANCE = new OptionsBackupStore();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private File backupFile;
    private String cachedGameDirPath;
    private JsonObject entries;

    private OptionsBackupStore() {
    }

    public static OptionsBackupStore getInstance() {
        return INSTANCE;
    }

    private synchronized void ensureLoaded() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolved = gameDir.getAbsolutePath();
        if (backupFile != null && entries != null && resolved.equals(cachedGameDirPath)) {
            return;
        }
        cachedGameDirPath = resolved;
        File dir = new File(gameDir, "opticumeclient");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        backupFile = new File(dir, "options_backup.json");
        entries = new JsonObject();
        if (backupFile.isFile()) {
            try (Reader reader = Files.newBufferedReader(backupFile.toPath(), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (el != null && el.isJsonObject()) {
                    entries = el.getAsJsonObject();
                }
            } catch (Throwable ignored) {
                entries = new JsonObject();
            }
        }
    }

    private synchronized void persist() {
        if (backupFile == null) return;
        try {
            if (entries == null || entries.size() == 0) {
                Files.deleteIfExists(backupFile.toPath());
            } else {
                AtomicFileWriter.writeUtf8(backupFile, w -> GSON.toJson(entries, w));
            }
        } catch (Throwable ignored) {
        }
    }

    public synchronized boolean hasBackup(String key) {
        if (key == null || key.isBlank()) return false;
        ensureLoaded();
        return entries.has(key);
    }

    public synchronized void backupIfAbsent(String key, Object originalValue) {
        if (key == null || key.isBlank() || originalValue == null) return;
        ensureLoaded();
        if (entries.has(key)) {
            return;
        }
        JsonElement encoded = encodeValue(originalValue);
        if (encoded == null) return;
        entries.add(key, encoded);
        persist();
    }

    @SuppressWarnings("unchecked")
    public synchronized <T> boolean restoreKey(String key, OptionInstance<T> option) {
        if (key == null || key.isBlank() || option == null) return false;
        ensureLoaded();
        if (!entries.has(key)) {
            return false;
        }
        JsonElement raw = entries.remove(key);
        persist();
        Object decoded = decodeValue(key, raw);
        if (decoded == null) {
            return false;
        }
        try {
            option.set((T) decoded);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public synchronized boolean restoreAll(Options options) {
        if (options == null) return false;
        ensureLoaded();
        if (entries.size() == 0) return false;
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : entries.entrySet()) {
            keys.add(e.getKey());
        }
        boolean anyRestored = false;
        for (String key : keys) {
            JsonElement raw = entries.get(key);
            if (applyKey(options, key, raw)) {
                anyRestored = true;
            }
        }
        entries = new JsonObject();
        persist();
        return anyRestored;
    }

    public synchronized void restoreAllOnShutdown(Options options) {
        if (options == null) return;
        if (restoreAll(options)) {
            try {
                options.save();
            } catch (Throwable ignored) {
            }
        }
    }

    public synchronized void resetForTests() {
        backupFile = null;
        cachedGameDirPath = null;
        entries = null;
    }

    private static JsonElement encodeValue(Object value) {
        if (value instanceof Boolean b) return new JsonPrimitive(b);
        if (value instanceof Integer i) return new JsonPrimitive(i);
        if (value instanceof Double d) return Double.isFinite(d) ? new JsonPrimitive(d) : null;
        if (value instanceof Enum<?> e) return new JsonPrimitive(e.name());
        return null;
    }

    private static Object decodeValue(String key, JsonElement el) {
        if (el == null || !el.isJsonPrimitive()) return null;
        JsonPrimitive p = el.getAsJsonPrimitive();
        try {
            return switch (key) {
                case "cloudStatus" -> CloudStatus.valueOf(p.getAsString());
                case "particles" -> ParticleStatus.valueOf(p.getAsString());
                case "entityShadows", "ambientOcclusion", "vignette", "improvedTransparency",
                     "cutoutLeaves", "enableVsync" -> p.getAsBoolean();
                case "biomeBlendRadius", "weatherRadius", "menuBackgroundBlurriness",
                     "renderDistance", "simulationDistance", "framerateLimit" -> p.getAsInt();
                case "chunkSectionFadeInTime", "entityDistanceScaling" -> p.getAsDouble();
                default -> null;
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean applyKey(Options options, String key, JsonElement raw) {
        Object val = decodeValue(key, raw);
        if (val == null) return false;
        try {
            OptionInstance<?> opt = switch (key) {
                case "cloudStatus" -> options.cloudStatus();
                case "particles" -> options.particles();
                case "entityShadows" -> options.entityShadows();
                case "ambientOcclusion" -> options.ambientOcclusion();
                case "biomeBlendRadius" -> options.biomeBlendRadius();
                case "vignette" -> options.vignette();
                case "weatherRadius" -> options.weatherRadius();
                case "menuBackgroundBlurriness" -> options.menuBackgroundBlurriness();
                case "improvedTransparency" -> options.improvedTransparency();
                case "chunkSectionFadeInTime" -> options.chunkSectionFadeInTime();
                case "cutoutLeaves" -> options.cutoutLeaves();
                case "renderDistance" -> options.renderDistance();
                case "simulationDistance" -> options.simulationDistance();
                case "entityDistanceScaling" -> options.entityDistanceScaling();
                case "enableVsync" -> options.enableVsync();
                case "framerateLimit" -> options.framerateLimit();
                default -> null;
            };
            if (opt == null) return false;
            ((OptionInstance<Object>) opt).set(val);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
