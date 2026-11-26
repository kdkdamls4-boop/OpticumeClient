package dev.opticumeclient.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.OpticumeAuraModule;
import dev.opticumeclient.client.render.ThemeManager;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * Built-in server & FPS preset generation, upgrade, and legacy directory migration.
 */
public final class BuiltInPresetFactory {
    public static final List<String> BUILTIN_ORDER = Arrays.asList(
            "Default", "ReallyWorld", "Dexland", "FunTime", "HolyWorld", "MaxFPS"
    );

    private BuiltInPresetFactory() {
    }

    public static boolean isBuiltInPreset(String name) {
        for (String b : BUILTIN_ORDER) {
            if (b.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    public static void migrateLegacyDirectory(File legacyRoot, File configsDir, File autoLoadFile) {
        if (legacyRoot == null || !legacyRoot.isDirectory()) return;
        try {
            File legacyAutoLoad = new File(legacyRoot, "autoload.txt");
            if (legacyAutoLoad.exists() && !autoLoadFile.exists()) {
                Files.copy(legacyAutoLoad.toPath(), autoLoadFile.toPath());
            }
            File legacyConfigs = new File(legacyRoot, "configs");
            File[] files = legacyConfigs.listFiles((dir, fname) -> fname.toLowerCase().endsWith(".json"));
            if (files != null) {
                for (File f : files) {
                    String base = f.getName().substring(0, f.getName().length() - 5);
                    if ("Dexland".equalsIgnoreCase(base) || "FunTime".equalsIgnoreCase(base) || "HolyWorld".equalsIgnoreCase(base)) {
                        continue;
                    }
                    File target = new File(configsDir, f.getName());
                    if (!target.exists()) {
                        Files.copy(f.toPath(), target.toPath());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void initAllPresets(ConfigManager manager, JsonObject baseline) {
        ensureBuiltInPreset(manager, "ReallyWorld", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Rockstar Crimson");
            configureServerPreset("ReallyWorld");
        });
        ensureBuiltInPreset(manager, "Dexland", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Nursultan Alpha");
            configureServerPreset("Dexland");
        });
        ensureBuiltInPreset(manager, "FunTime", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Catlavan Acid");
            configureServerPreset("FunTime");
        });
        ensureBuiltInPreset(manager, "HolyWorld", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Expensive Purple");
            configureServerPreset("HolyWorld");
        });
        ensureBuiltInPreset(manager, "MaxFPS", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Vape Ghost");
            configureMaxFpsPreset();
        });

        for (String preset : BUILTIN_ORDER) {
            if ("Default".equalsIgnoreCase(preset)) continue;
            upgradeOutdatedBuiltInPreset(manager, preset, baseline);
        }
    }

    private static void ensureBuiltInPreset(ConfigManager manager, String presetName, JsonObject baseline, Runnable mutator) {
        File f = manager.getConfigFileInternal(presetName);
        if (f.exists()) return;
        manager.deserializeStateInternal(baseline);
        mutator.run();
        manager.writeJsonFileInternal(f, ConfigSerializer.serializeCurrentState(ConfigManager.CONFIG_FORMAT_VERSION));
    }

    private static void upgradeOutdatedBuiltInPreset(ConfigManager manager, String presetName, JsonObject baseline) {
        File f = manager.getConfigFileInternal(presetName);
        if (!f.exists()) return;
        try (Reader reader = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            String ver = (root != null && root.has("version") && root.get("version").isJsonPrimitive())
                    ? root.get("version").getAsString().trim() : "";
            if (!ConfigManager.CONFIG_FORMAT_VERSION.equals(ver)
                    && ConfigManager.SUPPORTED_LEGACY_VERSIONS.contains(ver)) {
                manager.deserializeStateInternal(baseline);
                if (manager.deserializeStateInternal(root)) {
                    manager.writeJsonFileInternal(f, ConfigSerializer.serializeCurrentState(ConfigManager.CONFIG_FORMAT_VERSION));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void configureServerPreset(String auraPresetName) {
        ModuleManager mm = ModuleManager.getInstance();
        for (Module m : mm.getModules()) {
            if (m.getCategory() == Category.OPTIMIZATION) {
                m.setEnabled(true);
            }
        }
        Module sprint = ConfigSerializer.findModule(mm, "Sprint");
        if (sprint != null) {
            sprint.setEnabled(true);
            ConfigSerializer.setBoolSetting(sprint, "StopOnEat", true);
        }
        Module noSlow = ConfigSerializer.findModule(mm, "NoSlow");
        if (noSlow != null) {
            noSlow.setEnabled(true);
            ConfigSerializer.setModeSetting(noSlow, "Mode", "Grim Safe");
        }
        Module aura = ConfigSerializer.findModule(mm, "OpticumeAura");
        if (aura instanceof OpticumeAuraModule opticumeAura) {
            opticumeAura.setEnabled(false);
            ConfigSerializer.setModeSetting(opticumeAura, "Preset", auraPresetName);
            opticumeAura.applyPreset(auraPresetName);
        }
    }

    private static void configureMaxFpsPreset() {
        ModuleManager mm = ModuleManager.getInstance();
        for (Module m : mm.getModules()) {
            if (m.getCategory() == Category.OPTIMIZATION) {
                m.setEnabled(true);
            } else if (m.getCategory() == Category.VISUALS) {
                boolean light = m.getName().equalsIgnoreCase("Fullbright")
                        || m.getName().equalsIgnoreCase("Crosshair")
                        || m.getName().equalsIgnoreCase("TargetHUD")
                        || m.getName().equalsIgnoreCase("ViewModel")
                        || m.getName().equalsIgnoreCase("SwingAnimations");
                m.setEnabled(light);
            }
        }
    }
}
