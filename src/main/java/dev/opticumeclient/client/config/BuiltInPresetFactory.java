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
            "Default", "ReallyWorld", "Dexland", "FunTime", "HolyWorld",
            "SpookyTime", "Grim", "Polar", "Matrix", "Hypixel", "MaxFPS"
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
        ensureBuiltInPreset(manager, "SpookyTime", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Celestial Neon");
            configureSpookyTimePreset();
        });
        ensureBuiltInPreset(manager, "Grim", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Wexside Ice");
            configureGrimPreset();
        });
        ensureBuiltInPreset(manager, "Polar", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Delta Cyber");
            configurePolarPreset();
        });
        ensureBuiltInPreset(manager, "Matrix", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("DeadCode Matrix");
            configureMatrixPreset();
        });
        ensureBuiltInPreset(manager, "Hypixel", baseline, () -> {
            ThemeManager.getInstance().setThemeByName("Golden Hour");
            configureHypixelPreset();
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
        try {
            JsonObject root;
            try (Reader reader = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
                root = JsonParser.parseReader(reader).getAsJsonObject();
            }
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
        enableOptimizationModules();
        configureSprint(true);
        configureModule("NoSlow", true, noSlow -> ConfigSerializer.setModeSetting(noSlow, "Mode", "Grim Safe"));
        configureAuraPreset(auraPresetName, false);
    }

    private static void configureSpookyTimePreset() {
        enableOptimizationModules();
        configureSprint(true);
        enableModule("NoJumpDelay");
        enableModule("NoPush");
        enableModule("AutoTool");
        enableModule("AntiBot");
        configureModule("NoSlow", true, noSlow -> ConfigSerializer.setModeSetting(noSlow, "Mode", "FunTime"));
        configureModule("GuiMove", false, guiMove -> ConfigSerializer.setModeSetting(guiMove, "Bypass Mode", "Grim / FunTime"));
        configureAuraPreset("SpookyTime", false);
    }

    private static void configureGrimPreset() {
        enableOptimizationModules();
        configureSprint(true);
        enableModule("NoPush");
        enableModule("AutoTool");
        enableModule("AntiBot");
        configureModule("NoSlow", true, noSlow -> ConfigSerializer.setModeSetting(noSlow, "Mode", "Grim Safe"));
        configureModule("GuiMove", false, guiMove -> ConfigSerializer.setModeSetting(guiMove, "Bypass Mode", "Grim / FunTime"));
        configureModule("Velocity", false, vel -> ConfigSerializer.setModeSetting(vel, "Mode", "Grim Skip"));
        configureAuraPreset("Grim 1.21", false);
    }

    private static void configurePolarPreset() {
        enableOptimizationModules();
        configureSprint(true);
        enableModule("NoJumpDelay");
        enableModule("AntiBot");
        configureModule("NoSlow", false, noSlow -> ConfigSerializer.setModeSetting(noSlow, "Mode", "Grim Safe"));
        configureModule("Velocity", false, vel -> {
            ConfigSerializer.setModeSetting(vel, "Mode", "Percentage");
            ConfigSerializer.setNumberSetting(vel, "Horizontal", 85.0);
            ConfigSerializer.setNumberSetting(vel, "Vertical", 100.0);
        });
        configureModule("BackTrack", false, bt -> ConfigSerializer.setNumberSetting(bt, "DelayMs", 80.0));
        configureAuraPreset("Polar", false);
    }

    private static void configureMatrixPreset() {
        enableOptimizationModules();
        configureSprint(true);
        enableModule("NoJumpDelay");
        enableModule("NoPush");
        enableModule("AntiBot");
        configureModule("NoSlow", true, noSlow -> ConfigSerializer.setModeSetting(noSlow, "Mode", "Matrix"));
        configureModule("Velocity", false, vel -> {
            ConfigSerializer.setModeSetting(vel, "Mode", "Percentage");
            ConfigSerializer.setNumberSetting(vel, "Horizontal", 40.0);
            ConfigSerializer.setNumberSetting(vel, "Vertical", 100.0);
        });
        configureAuraPreset("Matrix", false);
    }

    private static void configureHypixelPreset() {
        enableOptimizationModules();
        configureSprint(true);
        enableModule("NoJumpDelay");
        enableModule("AutoTool");
        enableModule("AntiBot");
        configureModule("NoSlow", true, noSlow -> ConfigSerializer.setModeSetting(noSlow, "Mode", "Grim Safe"));
        configureModule("Velocity", false, vel -> {
            ConfigSerializer.setModeSetting(vel, "Mode", "Percentage");
            ConfigSerializer.setNumberSetting(vel, "Horizontal", 0.0);
            ConfigSerializer.setNumberSetting(vel, "Vertical", 100.0);
        });
        configureModule("BackTrack", false, bt -> ConfigSerializer.setNumberSetting(bt, "DelayMs", 100.0));
        configureAuraPreset("Hypixel", false);
    }

    private static void enableOptimizationModules() {
        ModuleManager mm = ModuleManager.getInstance();
        for (Module m : mm.getModules()) {
            if (m.getCategory() == Category.OPTIMIZATION) {
                m.setEnabled(true);
            }
        }
    }

    private static void configureSprint(boolean stopOnEat) {
        configureModule("Sprint", true, sprint -> ConfigSerializer.setBoolSetting(sprint, "StopOnEat", stopOnEat));
    }

    private static void enableModule(String name) {
        configureModule(name, true, null);
    }

    private static void configureModule(String name, boolean enabled, java.util.function.Consumer<Module> configurator) {
        Module m = ConfigSerializer.findModule(ModuleManager.getInstance(), name);
        if (m == null) return;
        m.setEnabled(enabled);
        if (configurator != null) {
            configurator.accept(m);
        }
    }

    private static void configureAuraPreset(String auraPresetName, boolean enabled) {
        Module aura = ConfigSerializer.findModule(ModuleManager.getInstance(), "OpticumeAura");
        if (aura instanceof OpticumeAuraModule opticumeAura) {
            opticumeAura.setEnabled(enabled);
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
