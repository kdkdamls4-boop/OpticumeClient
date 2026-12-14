package dev.opticumeclient.client.render;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.config.ClipboardCodec;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Manages built-in Dark &amp; Light preset themes, non-destructive preset overrides,
 * user-created custom themes, per-scope shimmer accents, and Light/Dark auto-switching.
 */
public class ThemeManager {
    private static final ThemeManager INSTANCE = new ThemeManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DELETED_PRESETS_FILE = "deleted_presets.json";
    private static final String PRESET_OVERRIDES_FILE = "preset_overrides.json";

    public static final String DEFAULT_AUTO_DARK = "Nursultan Alpha";
    public static final String DEFAULT_AUTO_LIGHT = "Opticume Daylight";

    private final List<Theme> builtinPresets = new ArrayList<>();
    private final List<Theme> themes = new ArrayList<>();
    private final Set<String> deletedPresets = new LinkedHashSet<>();
    private volatile Theme currentTheme;
    private boolean customLoaded = false;
    private String pendingThemeName = null;

    private ThemeManager() {
        // OpticumeClient signature Dark presets (27 total Dark)
        addPreset(new Theme("Nursultan Alpha", 0xFF7B61FF, 0xFF00E5FF, 0xEC0B0C12, 0xD8131520, 0xFFF4F6FF, 0xFF8C92AC));
        addPreset(new Theme("Catlavan Acid", 0xFFFF2A85, 0xFF00F0FF, 0xF00A0A0F, 0xE012121A, 0xFFFFFFFF, 0xFF8E90A6));
        addPreset(new Theme("Expensive Purple", 0xFF8A5CF6, 0xFFD946EF, 0xEC0D0D14, 0xD8151622, 0xFFF3F4F6, 0xFF9CA3AF));
        addPreset(new Theme("Rockstar Crimson", 0xFFFF2E54, 0xFFFF8A00, 0xEC0E0B0E, 0xD8191218, 0xFFFFF5F7, 0xFFA68B93));
        addPreset(new Theme("Wexside Ice", 0xFF38BDF8, 0xFF6366F1, 0xEC0B0F17, 0xD8131B28, 0xFFF0F9FF, 0xFF8496B0));
        addPreset(new Theme("Delta Cyber", 0xFF00F5A0, 0xFF00D9F5, 0xEC091012, 0xD8111C20, 0xFFECFEFF, 0xFF7FA6B0));
        addPreset(new Theme("Celestial Neon", 0xFFFF007F, 0xFF7928CA, 0xEC0E0A14, 0xD8181224, 0xFFFDF2F8, 0xFFA288B8));
        addPreset(new Theme("ThunderHack", 0xFFA855F7, 0xFFEC4899, 0xEC0C0A12, 0xD8161322, 0xFFFAF5FF, 0xFF988BAE));
        addPreset(new Theme("Astolfo Sunset", 0xFFFF6B9D, 0xFF4ECDC4, 0xEC100E16, 0xD81A1724, 0xFFFFF7FB, 0xFF9B92AC));
        addPreset(new Theme("Rise Ocean", 0xFF2563EB, 0xFF06B6D4, 0xEC090D16, 0xD8111827, 0xFFEFF6FF, 0xFF8295B8));
        addPreset(new Theme("DeadCode Matrix", 0xFF22C55E, 0xFFA3E635, 0xEC09110C, 0xD8111E16, 0xFFF0FDF4, 0xFF7EA38C));
        addPreset(new Theme("Vape Ghost", 0xFF3B82F6, 0xFF60A5FA, 0xF0101114, 0xE018191E, 0xFFE5E7EB, 0xFF7B8190));

        // Desire Dark presets
        addDesirePreset("Desire", 0xFF2DD4BF, 0xFF0EA5E9);
        addDesirePreset("Aurora", 0xFF43E97B, 0xFF38F9D7);
        addDesirePreset("Lime Soda", 0xFFA8FF78, 0xFF78FFD6);
        addDesirePreset("Lagoon", 0xFF4FACFE, 0xFF00F2FE);
        addDesirePreset("Royal", 0xFF667EEA, 0xFF764BA2);
        addDesirePreset("Ultraviolet", 0xFF8E2DE2, 0xFF4A00E0);
        addDesirePreset("Lavender", 0xFFC3A6FF, 0xFFF5B8E8);
        addDesirePreset("Cosmic", 0xFFFF3CAC, 0xFF784BA0);
        addDesirePreset("Flamingo", 0xFFF093FB, 0xFFF5576C);
        addDesirePreset("Sakura", 0xFFFF9A9E, 0xFFFAD0C4);
        addDesirePreset("Blood Orange", 0xFFFF512F, 0xFFDD2476);
        addDesirePreset("Crimson", 0xFFED213A, 0xFF93291E);
        addDesirePreset("Sunset", 0xFFFF7E5F, 0xFFFEB47B);
        addDesirePreset("Golden Hour", 0xFFF7971E, 0xFFFFD200);
        addDesirePreset("Moonlight", 0xFFDDE6F5, 0xFF8A9BB8);

        // 8 Built-in Light presets (primary wcagLuma <= 0.15 for guaranteed WCAG >= 4.5)
        addPreset(new Theme("Opticume Daylight", Theme.ThemeTone.LIGHT, false,
                0xFF4F46E5, 0xFF0284C7, 0xF2F4F7FC, 0xE8FFFFFF, 0xFF0F172A, 0xFF5B657A));
        addPreset(new Theme("Frost Mint", Theme.ThemeTone.LIGHT, false,
                0xFF0F766E, 0xFF0369A1, 0xF2EFF7F6, 0xE8F9FDFC, 0xFF0D1F1D, 0xFF4B6B67));
        addPreset(new Theme("Sakura Blossom", Theme.ThemeTone.LIGHT, false,
                0xFFBE185D, 0xFF9333EA, 0xF2FDF2F6, 0xE8FFF9FB, 0xFF28101B, 0xFF7D5266));
        addPreset(new Theme("Lavender Cloud", Theme.ThemeTone.LIGHT, false,
                0xFF6D28D9, 0xFFDB2777, 0xF2F5F3FF, 0xE8FCFAFF, 0xFF19132E, 0xFF655B82));
        addPreset(new Theme("Amber Cream", Theme.ThemeTone.LIGHT, false,
                0xFFA14507, 0xFFDC2626, 0xF2FBF6EE, 0xE8FFFDF9, 0xFF26180B, 0xFF78624D));
        addPreset(new Theme("Emerald Mist", Theme.ThemeTone.LIGHT, false,
                0xFF137338, 0xFF0D9488, 0xF2F0F9F3, 0xE8F9FDFA, 0xFF0E2116, 0xFF4F6F5D));
        addPreset(new Theme("Nord Snow", Theme.ThemeTone.LIGHT, false,
                0xFF2E5A88, 0xFF4C76A6, 0xF2ECEFF4, 0xE8F7F9FC, 0xFF1E2430, 0xFF5D677A));
        addPreset(new Theme("Monochrome Paper", Theme.ThemeTone.LIGHT, true,
                0xFF18181B, 0xFF3F3F46, 0xF2F4F4F6, 0xE8FFFFFF, 0xFF09090B, 0xFF63636E));

        this.currentTheme = themes.get(0);
    }

    private void addPreset(Theme preset) {
        builtinPresets.add(preset);
        themes.add(preset);
    }

    private void addDesirePreset(String name, int primary, int secondary) {
        addPreset(new Theme(name, Theme.ThemeTone.DARK, false, primary, secondary, 0xEC101012, 0xD818181D, 0xFFFFFFFF, 0xFFBBBBBB));
    }

    public static ThemeManager getInstance() {
        return INSTANCE;
    }

    public synchronized void ensureCustomThemesLoaded() {
        if (customLoaded) return;
        customLoaded = true;
        File dir = getThemesDirectory();
        loadDeletedPresets(dir);
        loadPresetOverrides(dir);

        if (!deletedPresets.isEmpty()) {
            themes.removeIf(t -> t.isPreset() && isPresetDeleted(t.getName()));
        }

        File[] files = dir.listFiles((d, name) -> name.endsWith(".json")
                && !name.equalsIgnoreCase(DELETED_PRESETS_FILE)
                && !name.equalsIgnoreCase(PRESET_OVERRIDES_FILE));
        if (files != null) {
            for (File f : files) {
                loadCustomFile(f);
            }
        }

        if (themes.isEmpty() && !builtinPresets.isEmpty()) {
            Theme fallback = builtinPresets.get(0);
            themes.add(fallback);
            deletedPresets.removeIf(n -> n.equalsIgnoreCase(fallback.getName()));
            saveDeletedPresets();
        }
        if (currentTheme == null || !themes.contains(currentTheme)) {
            currentTheme = themes.get(0);
        }

        if (pendingThemeName != null) {
            String p = pendingThemeName;
            pendingThemeName = null;
            setThemeByName(p);
        } else {
            String savedTheme = MenuConfigStore.getString("selectedTheme", null);
            if (savedTheme != null && !savedTheme.isBlank()) {
                Theme found = findTheme(savedTheme);
                if (found != null) {
                    this.currentTheme = found;
                }
            }
        }
    }

    private boolean isPresetDeleted(String name) {
        for (String s : deletedPresets) {
            if (s.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private void loadDeletedPresets(File dir) {
        File file = new File(dir, DELETED_PRESETS_FILE);
        if (!file.isFile()) return;
        try (Reader r = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(r);
            if (el != null && el.isJsonArray()) {
                for (JsonElement item : el.getAsJsonArray()) {
                    if (item.isJsonPrimitive()) {
                        String name = item.getAsString().trim();
                        if (!name.isEmpty()) {
                            deletedPresets.add(name);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void saveDeletedPresets() {
        File file = new File(getThemesDirectory(), DELETED_PRESETS_FILE);
        if (deletedPresets.isEmpty()) {
            try {
                Files.deleteIfExists(file.toPath());
            } catch (Throwable ignored) {
            }
            return;
        }
        JsonArray arr = new JsonArray();
        for (String name : deletedPresets) {
            arr.add(name);
        }
        try {
            AtomicFileWriter.writeUtf8(file, w -> GSON.toJson(arr, w));
        } catch (Throwable ignored) {
        }
    }

    private void loadPresetOverrides(File dir) {
        File file = new File(dir, PRESET_OVERRIDES_FILE);
        if (!file.isFile()) return;
        try (Reader r = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(r);
            if (el == null || !el.isJsonObject()) return;
            JsonObject root = el.getAsJsonObject();
            for (Theme preset : builtinPresets) {
                if (!root.has(preset.getName()) || !root.get(preset.getName()).isJsonObject()) {
                    continue;
                }
                applyThemeJsonFields(preset, root.getAsJsonObject(preset.getName()));
            }
        } catch (Throwable ignored) {
        }
    }

    private synchronized void savePresetOverrides() {
        File file = new File(getThemesDirectory(), PRESET_OVERRIDES_FILE);
        JsonObject root = new JsonObject();
        for (Theme preset : builtinPresets) {
            if (preset.isModifiedPreset()) {
                root.add(preset.getName(), serializeThemeBody(preset, false));
            }
        }
        if (root.size() == 0) {
            try {
                Files.deleteIfExists(file.toPath());
            } catch (Throwable ignored) {
            }
            return;
        }
        try {
            AtomicFileWriter.writeUtf8(file, w -> GSON.toJson(root, w));
        } catch (Throwable ignored) {
        }
    }

    private File getThemesDirectory() {
        Minecraft mc = Minecraft.getInstance();
        File base = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        File dir = new File(new File(base, "opticumeclient"), "themes");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public synchronized void resetForTests() {
        customLoaded = false;
        pendingThemeName = null;
        deletedPresets.clear();
        for (Theme preset : builtinPresets) {
            preset.resetToDefault();
        }
        themes.clear();
        themes.addAll(builtinPresets);
        currentTheme = themes.get(0);
    }

    public synchronized String exportThemeCode(Theme theme) {
        ensureCustomThemesLoaded();
        Theme target = theme != null ? theme : getCurrentTheme();
        JsonObject obj = serializeThemeBody(target, true);
        return ClipboardCodec.encode(ClipboardCodec.THEME_PREFIX, obj);
    }

    public synchronized Theme importThemeCode(String code) {
        ensureCustomThemesLoaded();
        JsonObject obj = ClipboardCodec.decode(
                code,
                ClipboardCodec.THEME_PREFIX,
                ClipboardCodec.MAX_THEME_CHARS,
                ClipboardCodec.MAX_THEME_BYTES
        );
        boolean singleColor = obj.has("singleColor") && obj.get("singleColor").isJsonPrimitive()
                && obj.get("singleColor").getAsBoolean();
        Integer primary = readColorStrict(obj, Theme.KEY_PRIMARY);
        Integer secondary = readColorStrict(obj, Theme.KEY_SECONDARY);
        if (primary == null) {
            throw new IllegalArgumentException("Theme code missing valid 'Primary' color");
        }
        if (secondary == null) {
            if (singleColor) {
                secondary = primary;
            } else {
                throw new IllegalArgumentException("Theme code missing valid 'Secondary' color");
            }
        }
        int bg = readColor(obj, Theme.KEY_BACKGROUND, 0xEC101012);
        int card = readColor(obj, Theme.KEY_CARD, 0xD818181D);
        int knob = readColor(obj, Theme.KEY_KNOB, primary);
        int text = readColor(obj, Theme.KEY_TEXT, 0xFFFFFFFF);
        int muted = readColor(obj, Theme.KEY_MUTED, 0xFFBBBBBB);

        Theme.ThemeTone tone = readTone(obj, bg);

        String rawName = (obj.has("name") && obj.get("name").isJsonPrimitive())
                ? obj.get("name").getAsString().trim()
                : "Imported Theme";
        String cleaned = rawName.replaceAll("[^a-zA-Z0-9._ -]", "").trim();
        if (cleaned.isEmpty() || isReservedThemeName(cleaned)) {
            cleaned = "Imported Theme";
        }
        String unique = cleaned;
        int suffix = 2;
        while (findTheme(unique) != null || isReservedThemeName(unique)) {
            unique = cleaned + " " + suffix++;
        }

        Theme imported = new Theme(unique, false, tone, singleColor, primary, secondary, bg, card, knob, text, muted);
        applyOptionalShimmerAndAutoMuted(imported, obj);
        imported.setStorageFileName(allocateUniqueFileName(unique));
        themes.add(imported);
        boolean themeChanged = this.currentTheme != imported;
        this.currentTheme = imported;
        if (themeChanged) {
            ConfigDirtyTracker.getInstance().markMutated();
        }
        saveCustomTheme(imported);
        persistSelectedTheme(imported, true);
        return imported;
    }

    private static Integer readColorStrict(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) return null;
        try {
            JsonElement el = obj.get(key);
            if (!el.isJsonPrimitive()) return null;
            if (el.getAsJsonPrimitive().isNumber()) return el.getAsInt();
            OptionalInt parsed = HexColorParser.parseHex(el.getAsString(), 255);
            return parsed.isPresent() ? parsed.getAsInt() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void loadCustomFile(File file) {
        try (Reader r = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(r);
            if (el == null || !el.isJsonObject()) return;
            JsonObject obj = el.getAsJsonObject();
            String name = (obj.has("name") && obj.get("name").isJsonPrimitive())
                    ? obj.get("name").getAsString().trim()
                    : file.getName().replace(".json", "");
            if (name.isEmpty() || findTheme(name) != null) return;

            int primary = readColor(obj, Theme.KEY_PRIMARY, 0xFF2DD4BF);
            int secondary = readColor(obj, Theme.KEY_SECONDARY, 0xFF0EA5E9);
            int bg = readColor(obj, Theme.KEY_BACKGROUND, 0xEC101012);
            int card = readColor(obj, Theme.KEY_CARD, 0xD818181D);
            int knob = readColor(obj, Theme.KEY_KNOB, primary);
            int text = readColor(obj, Theme.KEY_TEXT, 0xFFFFFFFF);
            int muted = readColor(obj, Theme.KEY_MUTED, 0xFFBBBBBB);

            Theme.ThemeTone tone = readTone(obj, bg);
            boolean singleColor = obj.has("singleColor") && obj.get("singleColor").isJsonPrimitive()
                    && obj.get("singleColor").getAsBoolean();

            Theme loaded = new Theme(name, false, tone, singleColor, primary, secondary, bg, card, knob, text, muted);
            applyOptionalShimmerAndAutoMuted(loaded, obj);
            loaded.setStorageFileName(file.getName());
            themes.add(loaded);
        } catch (Throwable ignored) {
        }
    }

    private static void applyThemeJsonFields(Theme target, JsonObject obj) {
        if (target == null || obj == null) return;
        for (String key : new ArrayList<>(target.getElements().keySet())) {
            Integer c = readColorStrict(obj, key);
            if (c != null) {
                target.setElementColor(key, c);
            }
        }
        if (obj.has("tone") && obj.get("tone").isJsonPrimitive()) {
            target.setTone(Theme.ThemeTone.fromName(obj.get("tone").getAsString(), target.getTone()));
        }
        if (obj.has("singleColor") && obj.get("singleColor").isJsonPrimitive()) {
            target.setSingleColor(obj.get("singleColor").getAsBoolean());
        }
        applyOptionalShimmerAndAutoMuted(target, obj);
    }

    private static void applyOptionalShimmerAndAutoMuted(Theme target, JsonObject obj) {
        if (obj.has("shimmerSpeed") && obj.get("shimmerSpeed").isJsonPrimitive()) {
            try {
                target.setShimmerSpeed(obj.get("shimmerSpeed").getAsFloat());
            } catch (Throwable ignored) {
            }
        }
        if (obj.has("shimmerScopes") && obj.get("shimmerScopes").isJsonArray()) {
            EnumSet<ThemeShimmerScope> scopes = EnumSet.noneOf(ThemeShimmerScope.class);
            for (JsonElement item : obj.getAsJsonArray("shimmerScopes")) {
                if (item != null && item.isJsonPrimitive()) {
                    ThemeShimmerScope sc = ThemeShimmerScope.fromName(item.getAsString());
                    if (sc != null) scopes.add(sc);
                }
            }
            target.setShimmerScopes(scopes);
        }
        if (obj.has("autoMuted") && obj.get("autoMuted").isJsonPrimitive()) {
            try {
                target.setAutoMuted(obj.get("autoMuted").getAsBoolean());
            } catch (Throwable ignored) {
            }
        }
    }

    private static Theme.ThemeTone readTone(JsonObject obj, int bg) {
        if (obj.has("tone") && obj.get("tone").isJsonPrimitive()) {
            return Theme.ThemeTone.fromName(obj.get("tone").getAsString(), Theme.inferToneFromBackground(bg));
        }
        return Theme.inferToneFromBackground(bg);
    }

    private static int readColor(JsonObject obj, String key, int def) {
        if (!obj.has(key)) return def;
        try {
            JsonElement el = obj.get(key);
            if (el.isJsonPrimitive()) {
                if (el.getAsJsonPrimitive().isNumber()) return el.getAsInt();
                OptionalInt parsed = HexColorParser.parseHex(el.getAsString(), 255);
                if (parsed.isPresent()) return parsed.getAsInt();
            }
        } catch (Throwable ignored) {
        }
        return def;
    }

    private static JsonObject serializeThemeBody(Theme theme, boolean includeName) {
        JsonObject obj = new JsonObject();
        if (includeName) {
            obj.addProperty("name", theme.getName());
        }
        obj.addProperty("tone", theme.getTone().name());
        obj.addProperty("singleColor", theme.isSingleColor());
        obj.addProperty("shimmerSpeed", theme.getShimmerSpeed());
        obj.addProperty("autoMuted", theme.isAutoMuted());
        JsonArray scopesArr = new JsonArray();
        for (ThemeShimmerScope sc : theme.getShimmerScopes()) {
            scopesArr.add(sc.name());
        }
        obj.add("shimmerScopes", scopesArr);
        for (Map.Entry<String, Integer> e : theme.getElements().entrySet()) {
            obj.addProperty(e.getKey(), String.format(Locale.ROOT, "#%08X", e.getValue()));
        }
        return obj;
    }

    public synchronized List<Theme> getThemes() {
        ensureCustomThemesLoaded();
        return Collections.unmodifiableList(new ArrayList<>(themes));
    }

    public synchronized List<Theme> getThemesByTone(Theme.ThemeTone tone) {
        ensureCustomThemesLoaded();
        Theme.ThemeTone target = tone != null ? tone : Theme.ThemeTone.DARK;
        List<Theme> out = new ArrayList<>();
        for (Theme t : themes) {
            if (t.getTone() == target) {
                out.add(t);
            }
        }
        return Collections.unmodifiableList(out);
    }

    public synchronized Theme getCurrentTheme() {
        ensureCustomThemesLoaded();
        return currentTheme;
    }

    public synchronized void setCurrentTheme(Theme theme) {
        if (theme != null) {
            ensureCustomThemesLoaded();
            if (this.currentTheme != theme) {
                this.currentTheme = theme;
                ConfigDirtyTracker.getInstance().markMutated();
            }
            persistSelectedTheme(theme, true);
        }
    }

    public synchronized void setThemeByName(String name) {
        if (name == null || name.isBlank()) return;
        ensureCustomThemesLoaded();
        Theme found = findTheme(name);
        if (found != null) {
            if (this.currentTheme != found) {
                this.currentTheme = found;
                ConfigDirtyTracker.getInstance().markMutated();
            }
        } else {
            this.pendingThemeName = name;
        }
    }

    public synchronized String getAutoThemeName(Theme.ThemeTone tone) {
        Theme.ThemeTone t = tone != null ? tone : Theme.ThemeTone.DARK;
        String key = t == Theme.ThemeTone.LIGHT ? MenuConfigStore.KEY_AUTO_LIGHT_THEME : MenuConfigStore.KEY_AUTO_DARK_THEME;
        String def = t == Theme.ThemeTone.LIGHT ? DEFAULT_AUTO_LIGHT : DEFAULT_AUTO_DARK;
        String saved = MenuConfigStore.getString(key, def);
        return (saved == null || saved.isBlank()) ? def : saved;
    }

    public synchronized Theme getAutoTheme(Theme.ThemeTone tone) {
        ensureCustomThemesLoaded();
        Theme.ThemeTone targetTone = tone != null ? tone : Theme.ThemeTone.DARK;
        String configured = getAutoThemeName(targetTone);
        Theme found = findTheme(configured);
        if (found != null && found.getTone() == targetTone) {
            return found;
        }
        for (Theme t : themes) {
            if (t.getTone() == targetTone) {
                return t;
            }
        }
        return found != null ? found : (themes.isEmpty() ? null : themes.get(0));
    }

    public synchronized void setAutoTheme(Theme.ThemeTone tone, Theme theme) {
        if (theme == null) return;
        setAutoTheme(tone, theme.getName());
    }

    public synchronized void setAutoTheme(Theme.ThemeTone tone, String themeName) {
        if (themeName == null || themeName.isBlank()) return;
        Theme.ThemeTone targetTone = tone != null ? tone : Theme.ThemeTone.DARK;
        String key = targetTone == Theme.ThemeTone.LIGHT ? MenuConfigStore.KEY_AUTO_LIGHT_THEME : MenuConfigStore.KEY_AUTO_DARK_THEME;
        MenuConfigStore.save(obj -> obj.addProperty(key, themeName.trim()));
    }

    public boolean isAutoSwitchOnModeChange() {
        return MenuConfigStore.getBoolean(MenuConfigStore.KEY_THEME_AUTO_SWITCH, true);
    }

    public void setAutoSwitchOnModeChange(boolean enabled) {
        MenuConfigStore.save(obj -> obj.addProperty(MenuConfigStore.KEY_THEME_AUTO_SWITCH, enabled));
    }

    public synchronized Theme onDarkModeChanged(boolean isDark) {
        ensureCustomThemesLoaded();
        if (!isAutoSwitchOnModeChange()) {
            return currentTheme;
        }
        Theme target = getAutoTheme(isDark ? Theme.ThemeTone.DARK : Theme.ThemeTone.LIGHT);
        if (target == null) {
            return currentTheme;
        }
        try (var ignored = ConfigDirtyTracker.suppressScope()) {
            this.currentTheme = target;
            persistSelectedTheme(target, false);
        }
        return target;
    }

    private Theme findTheme(String name) {
        for (Theme t : themes) {
            if (t.getName().equalsIgnoreCase(name)) return t;
        }
        return null;
    }

    public synchronized Theme createCustomTheme(String rawName) {
        ensureCustomThemesLoaded();
        String baseName = rawName == null ? "" : rawName.trim();
        if (isReservedThemeName(baseName)) {
            return null;
        }
        if (baseName.isEmpty()) {
            baseName = "Custom " + (themes.size() + 1);
        }
        String unique = baseName;
        int suffix = 2;
        while (findTheme(unique) != null || isReservedThemeName(unique)) {
            unique = baseName + " " + suffix++;
        }
        Theme created = getCurrentTheme().copyAsCustom(unique);
        created.setStorageFileName(allocateUniqueFileName(unique));
        themes.add(created);
        boolean themeChanged = this.currentTheme != created;
        this.currentTheme = created;
        if (themeChanged) {
            ConfigDirtyTracker.getInstance().markMutated();
        }
        saveCustomTheme(created);
        persistSelectedTheme(created, true);
        return created;
    }

    public synchronized void saveTheme(Theme theme) {
        if (theme == null) return;
        if (theme.isPreset()) {
            savePresetOverrides();
        } else {
            saveCustomTheme(theme);
        }
    }

    public synchronized void resetPresetTheme(Theme theme) {
        if (theme == null || !theme.isPreset()) return;
        theme.resetToDefault();
        savePresetOverrides();
    }

    public synchronized int resetAllModifiedPresets() {
        ensureCustomThemesLoaded();
        int count = 0;
        for (Theme preset : builtinPresets) {
            if (preset.isModifiedPreset()) {
                preset.resetToDefault();
                count++;
            }
        }
        savePresetOverrides();
        return count;
    }

    public synchronized int getModifiedPresetCount() {
        ensureCustomThemesLoaded();
        int count = 0;
        for (Theme t : themes) {
            if (t.isPreset() && t.isModifiedPreset()) {
                count++;
            }
        }
        return count;
    }

    public synchronized void saveCustomTheme(Theme theme) {
        if (theme == null || theme.isPreset()) return;
        String storageFileName = theme.getStorageFileName();
        if (storageFileName == null || storageFileName.isBlank()
                || DELETED_PRESETS_FILE.equalsIgnoreCase(storageFileName)
                || PRESET_OVERRIDES_FILE.equalsIgnoreCase(storageFileName)) {
            storageFileName = allocateUniqueFileName(theme.getName());
            theme.setStorageFileName(storageFileName);
        }
        File file = new File(getThemesDirectory(), storageFileName);
        JsonObject obj = serializeThemeBody(theme, true);
        try {
            AtomicFileWriter.writeUtf8(file, w -> GSON.toJson(obj, w));
        } catch (Throwable ignored) {
        }
    }

    public synchronized boolean deleteCustomTheme(Theme theme) {
        return deleteTheme(theme);
    }

    public synchronized boolean deleteTheme(Theme theme) {
        if (theme == null) return false;
        ensureCustomThemesLoaded();
        if (themes.size() <= 1) return false;
        if (!themes.remove(theme)) return false;

        if (theme.isPreset()) {
            if (!isPresetDeleted(theme.getName())) {
                deletedPresets.add(theme.getName());
            }
            saveDeletedPresets();
            savePresetOverrides();
        } else {
            String storageFileName = theme.getStorageFileName();
            if (storageFileName != null && !storageFileName.isBlank()
                    && !DELETED_PRESETS_FILE.equalsIgnoreCase(storageFileName)
                    && !PRESET_OVERRIDES_FILE.equalsIgnoreCase(storageFileName)) {
                File file = new File(getThemesDirectory(), storageFileName);
                try {
                    Files.deleteIfExists(file.toPath());
                } catch (Throwable ignored) {
                }
            }
        }

        if (currentTheme == theme || !themes.contains(currentTheme)) {
            currentTheme = themes.get(0);
        }
        return true;
    }

    public synchronized int getDeletedPresetCount() {
        ensureCustomThemesLoaded();
        int count = 0;
        for (Theme preset : builtinPresets) {
            if (isPresetDeleted(preset.getName()) && !themes.contains(preset)) {
                count++;
            }
        }
        return count;
    }

    public synchronized boolean hasDeletedPresets() {
        return getDeletedPresetCount() > 0;
    }

    public synchronized int restoreBuiltinPresets() {
        ensureCustomThemesLoaded();
        int restored = 0;
        List<Theme> customs = new ArrayList<>();
        for (Theme t : themes) {
            if (!t.isPreset()) {
                customs.add(t);
            }
        }

        Set<String> remainingDeleted = new LinkedHashSet<>();
        List<Theme> rebuilt = new ArrayList<>();
        for (Theme preset : builtinPresets) {
            boolean wasMissing = !themes.contains(preset);
            Theme conflictCustom = null;
            for (Theme c : customs) {
                if (c.getName().equalsIgnoreCase(preset.getName())) {
                    conflictCustom = c;
                    break;
                }
            }
            if (conflictCustom == null) {
                rebuilt.add(preset);
                if (wasMissing) restored++;
            } else {
                remainingDeleted.add(preset.getName());
            }
        }
        rebuilt.addAll(customs);

        themes.clear();
        themes.addAll(rebuilt);
        deletedPresets.clear();
        deletedPresets.addAll(remainingDeleted);
        saveDeletedPresets();
        if (currentTheme == null || !themes.contains(currentTheme)) {
            currentTheme = themes.get(0);
        }
        return restored;
    }

    private static boolean isReservedThemeName(String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        return "deleted_presets".equalsIgnoreCase(trimmed)
                || DELETED_PRESETS_FILE.equalsIgnoreCase(trimmed)
                || "preset_overrides".equalsIgnoreCase(trimmed)
                || PRESET_OVERRIDES_FILE.equalsIgnoreCase(trimmed);
    }

    private boolean isStorageFileInUse(String fileName) {
        for (Theme t : themes) {
            String f = t.getStorageFileName();
            if (f != null && f.equalsIgnoreCase(fileName)) {
                return true;
            }
        }
        return false;
    }

    private String allocateUniqueFileName(String displayName) {
        String stem = sanitizeFileName(displayName);
        if ("deleted_presets".equalsIgnoreCase(stem) || "preset_overrides".equalsIgnoreCase(stem)) {
            stem = "custom_" + stem;
        }
        File dir = getThemesDirectory();
        int idx = 1;
        while (true) {
            String candidate = (idx == 1) ? (stem + ".json") : (stem + "_" + idx + ".json");
            if (!DELETED_PRESETS_FILE.equalsIgnoreCase(candidate)
                    && !PRESET_OVERRIDES_FILE.equalsIgnoreCase(candidate)
                    && !isStorageFileInUse(candidate)
                    && !new File(dir, candidate).exists()) {
                return candidate;
            }
            idx++;
        }
    }

    private static String sanitizeFileName(String name) {
        String safe = name.replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
        return safe.isEmpty() ? "custom_theme" : safe;
    }

    public synchronized void nextTheme() {
        ensureCustomThemesLoaded();
        int idx = themes.indexOf(currentTheme);
        if (idx < 0) idx = 0;
        Theme next = themes.get((idx + 1) % themes.size());
        if (this.currentTheme != next) {
            this.currentTheme = next;
            ConfigDirtyTracker.getInstance().markMutated();
        }
        persistSelectedTheme(currentTheme, true);
    }

    private static void persistSelectedTheme(Theme theme, boolean notifyConfigManager) {
        if (theme == null) return;
        try {
            MenuConfigStore.save(obj -> obj.addProperty("selectedTheme", theme.getName()));
        } catch (Throwable ignored) {
        }
        if (notifyConfigManager) {
            try {
                ConfigManager.getInstance().saveActiveConfigQuietly();
            } catch (Throwable ignored) {
            }
        }
    }

    private Theme resolveActiveThemeFast() {
        Theme t = customLoaded ? currentTheme : getCurrentTheme();
        return t != null ? t : builtinPresets.get(0);
    }

    public int getAccentColor(int indexOffset) {
        return getAccentColor(ThemeShimmerScope.WORLD_VISUALS, indexOffset);
    }

    public int getAccentColor(ThemeShimmerScope scope, int indexOffset) {
        Theme t = resolveActiveThemeFast();
        if (t.isSingleColor() || !t.isShimmerEnabled(scope)) {
            return t.getPrimaryColor();
        }
        return getAccentGradient(indexOffset, t.getShimmerSpeed());
    }

    public void getGradientPair(ThemeShimmerScope scope, int offA, int offB, int[] out2) {
        if (out2 == null || out2.length < 2) return;
        Theme t = resolveActiveThemeFast();
        if (t.isSingleColor()) {
            int p = t.getPrimaryColor();
            out2[0] = p;
            out2[1] = p;
        } else if (t.isShimmerEnabled(scope)) {
            float spd = t.getShimmerSpeed();
            out2[0] = getAccentGradient(offA, spd);
            out2[1] = getAccentGradient(offB, spd);
        } else {
            out2[0] = t.getPrimaryColor();
            out2[1] = t.getRawSecondaryColor();
        }
    }

    public int getAccentGradient(int indexOffset, float speed) {
        Theme t = resolveActiveThemeFast();
        if (t.isSingleColor()) {
            return t.getPrimaryColor();
        }
        double time = System.currentTimeMillis() / (1000.0 / Math.max(0.2f, speed));
        double wave = (Math.sin(time + indexOffset * 0.08) + 1.0) * 0.5;
        return ColorUtils.interpolateColor(t.getPrimaryColor(), t.getSecondaryColor(), (float) wave);
    }
}
