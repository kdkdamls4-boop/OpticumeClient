package dev.opticumeclient.client.ui.menu;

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
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Persistent JSON store for OpticumeClient menu/UI preferences inside
 * {@code <gameDir>/opticumeclient/menu.json}.
 */
public final class MenuConfigStore {
    public static final String KEY_THEME_AUTO_SWITCH = "themeAutoSwitchMode";
    public static final String KEY_AUTO_DARK_THEME = "autoDarkTheme";
    public static final String KEY_AUTO_LIGHT_THEME = "autoLightTheme";
    public static final String KEY_GLOBAL_MC_THEME = "globalMcTheme";
    public static final String KEY_BUTTON_MODE = "buttonMode";
    public static final String KEY_BUTTON_HOVER_FX = "buttonHoverFx";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Object LOCK = new Object();
    private static JsonObject cache;
    private static File storeFile;
    private static String cachedGameDirPath;

    private MenuConfigStore() {
    }

    private static File resolveFile() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (storeFile != null && resolvedPath.equals(cachedGameDirPath)) {
            return storeFile;
        }
        cachedGameDirPath = resolvedPath;
        cache = null;
        File root = new File(gameDir, "opticumeclient");
        if (!root.exists()) {
            root.mkdirs();
        }
        storeFile = new File(root, "menu.json");
        return storeFile;
    }

    public static void resetForTests() {
        synchronized (LOCK) {
            cache = null;
            storeFile = null;
            cachedGameDirPath = null;
        }
        dev.opticumeclient.client.modules.hud.InterfaceModule.invalidateCacheIfLoaded();
        dev.opticumeclient.client.gui.SystemTheme.resetForTests();
        dev.opticumeclient.client.render.font.FontPreferences.resetForTests();
    }

    private static JsonObject loadInternal() {
        if (cache != null) return cache;
        File file = resolveFile();
        if (file.exists()) {
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (el != null && el.isJsonObject()) {
                    cache = el.getAsJsonObject();
                    return cache;
                }
            } catch (Throwable ignored) {
            }
        }
        cache = new JsonObject();
        return cache;
    }

    public static String getString(String key, String def) {
        synchronized (LOCK) {
            JsonObject obj = loadInternal();
            if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
                return obj.get(key).getAsString();
            }
            return def;
        }
    }

    public static boolean getBoolean(String key, boolean def) {
        synchronized (LOCK) {
            JsonObject obj = loadInternal();
            if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
                try {
                    return obj.get(key).getAsBoolean();
                } catch (Throwable ignored) {
                }
            }
            return def;
        }
    }

    public static float getFloat(String key, float def) {
        synchronized (LOCK) {
            JsonObject obj = loadInternal();
            if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
                try {
                    var prim = obj.getAsJsonPrimitive(key);
                    float val = prim.isNumber() ? prim.getAsFloat() : Float.parseFloat(prim.getAsString().trim());
                    if (Float.isFinite(val)) {
                        return val;
                    }
                } catch (Throwable ignored) {
                }
            }
            return def;
        }
    }

    public static JsonArray getArray(String key) {
        synchronized (LOCK) {
            JsonObject obj = loadInternal();
            if (obj.has(key) && obj.get(key).isJsonArray()) {
                return obj.getAsJsonArray(key).deepCopy();
            }
            return null;
        }
    }

    public static JsonObject getObject(String key) {
        synchronized (LOCK) {
            JsonObject obj = loadInternal();
            if (obj.has(key) && obj.get(key).isJsonObject()) {
                return obj.getAsJsonObject(key).deepCopy();
            }
            return null;
        }
    }

    public static Set<String> getStringSet(String key) {
        Set<String> result = new HashSet<>();
        JsonArray arr = getArray(key);
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el != null && el.isJsonPrimitive()) {
                    result.add(el.getAsString());
                }
            }
        }
        return result;
    }

    public static void save(Consumer<JsonObject> mutator) {
        synchronized (LOCK) {
            JsonObject obj = loadInternal();
            mutator.accept(obj);
            File file = resolveFile();
            try {
                AtomicFileWriter.writeUtf8(file, writer -> GSON.toJson(obj, writer));
            } catch (Throwable t) {
                System.err.println("[OpticumeClient] Failed to save menu.json: " + t.getMessage());
            }
        }
    }

    public static boolean isGlobalMcTheme() {
        return getBoolean(KEY_GLOBAL_MC_THEME, true);
    }

    public static void setGlobalMcTheme(boolean enabled) {
        save(obj -> obj.addProperty(KEY_GLOBAL_MC_THEME, enabled));
        dev.opticumeclient.client.modules.hud.InterfaceModule.syncFromMenuStoreIfLoaded();
    }

    public static String getButtonMode() {
        return normalizeButtonMode(getString(KEY_BUTTON_MODE, "Auto"));
    }

    public static void setButtonMode(String mode) {
        String norm = normalizeButtonMode(mode);
        save(obj -> obj.addProperty(KEY_BUTTON_MODE, norm));
        dev.opticumeclient.client.modules.hud.InterfaceModule.syncFromMenuStoreIfLoaded();
    }

    public static String getButtonHoverFx() {
        return normalizeButtonHoverFx(getString(KEY_BUTTON_HOVER_FX, "Fill Sweep"));
    }

    public static void setButtonHoverFx(String hoverFx) {
        String norm = normalizeButtonHoverFx(hoverFx);
        save(obj -> obj.addProperty(KEY_BUTTON_HOVER_FX, norm));
        dev.opticumeclient.client.modules.hud.InterfaceModule.syncFromMenuStoreIfLoaded();
    }

    public static String normalizeButtonMode(String raw) {
        if (raw == null) return "Auto";
        String s = raw.trim();
        if ("Dark".equalsIgnoreCase(s)) return "Dark";
        if ("Light".equalsIgnoreCase(s)) return "Light";
        return "Auto";
    }

    public static String normalizeButtonHoverFx(String raw) {
        if (raw == null) return "Fill Sweep";
        String s = raw.trim();
        if ("Center Fill".equalsIgnoreCase(s)) return "Center Fill";
        if ("Liquid Sheen".equalsIgnoreCase(s)) return "Liquid Sheen";
        if ("Glow Lift".equalsIgnoreCase(s)) return "Glow Lift";
        return "Fill Sweep";
    }
}
