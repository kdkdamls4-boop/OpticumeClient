package dev.opticumeclient.client.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BindSetting;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.Setting;
import dev.opticumeclient.client.setting.TextSetting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Serializes and deserializes OpticumeClient module states, settings, HUD widgets, and active theme to/from JSON.
 */
public final class ConfigSerializer {
    private ConfigSerializer() {
    }

    public static JsonObject serializeCurrentState(String formatVersion) {
        JsonObject root = new JsonObject();
        root.addProperty("client", "OpticumeClient");
        root.addProperty("version", formatVersion);
        root.addProperty("theme", ThemeManager.getInstance().getCurrentTheme().getName());

        JsonObject modulesObj = new JsonObject();
        for (Module m : ModuleManager.getInstance().getModules()) {
            JsonObject mObj = new JsonObject();
            if (m instanceof dev.opticumeclient.client.modules.other.AutoBuyModule) {
                // 5A: AutoBuy has independent profiles; keep only module keyBind in general configs
                mObj.addProperty("keyBind", m.getKeyBind());
                modulesObj.add(m.getName(), mObj);
                continue;
            }
            mObj.addProperty("enabled", m.isEnabled());
            mObj.addProperty("keyBind", m.getKeyBind());

            JsonObject settingsObj = new JsonObject();
            for (Setting<?> s : m.getFlatSettings()) {
                if (s instanceof BooleanSetting bs) {
                    settingsObj.addProperty(s.getName(), bs.isEnabled());
                } else if (s instanceof NumberSetting ns) {
                    settingsObj.addProperty(s.getName(), ns.getValue());
                } else if (s instanceof ModeSetting ms) {
                    settingsObj.addProperty(s.getName(), ms.getMode());
                } else if (s instanceof MultiBoxSetting mbs) {
                    JsonArray arr = new JsonArray();
                    for (String opt : mbs.getOptions()) {
                        if (mbs.isEnabled(opt)) {
                            arr.add(opt);
                        }
                    }
                    settingsObj.add(s.getName(), arr);
                } else if (s instanceof ColorSetting cs) {
                    JsonObject cObj = new JsonObject();
                    cObj.addProperty("color", cs.getStaticValue());
                    cObj.addProperty("rainbow", cs.isRainbow());
                    cObj.addProperty("themeSync", cs.isThemeSync());
                    settingsObj.add(s.getName(), cObj);
                } else if (s instanceof TextSetting ts) {
                    settingsObj.addProperty(s.getName(), ts.getText());
                } else if (s instanceof BindSetting bindSetting) {
                    settingsObj.addProperty(s.getName(), bindSetting.getBindCode());
                }
            }
            mObj.add("settings", settingsObj);
            modulesObj.add(m.getName(), mObj);
        }
        root.add("modules", modulesObj);

        JsonObject hudObj = new JsonObject();
        for (HudManager.DraggableWidget w : HudManager.getInstance().getWidgets()) {
            JsonObject wObj = new JsonObject();
            wObj.addProperty("x", w.getX());
            wObj.addProperty("y", w.getY());
            wObj.addProperty("scale", w.getScale());
            hudObj.add(w.getName(), wObj);
        }
        root.add("hud", hudObj);
        return root;
    }

    public static void deserializeStateInner(JsonObject root, boolean isPre120, boolean isPre121,
                                             boolean isPre153, boolean isPre154, boolean isPre155) {
        deserializeStateInner(root, null, isPre120, isPre121, isPre153, isPre154, isPre155);
    }

    public static void deserializeStateInner(JsonObject root, JsonObject baseline, boolean isPre120, boolean isPre121,
                                             boolean isPre153, boolean isPre154, boolean isPre155) {
        boolean useBaseline = baseline != null && baseline != root;

        if (root.has("theme") && root.get("theme").isJsonPrimitive()) {
            ThemeManager.getInstance().setThemeByName(root.get("theme").getAsString());
        } else if (useBaseline && baseline.has("theme") && baseline.get("theme").isJsonPrimitive()) {
            ThemeManager.getInstance().setThemeByName(baseline.get("theme").getAsString());
        }

        JsonObject modulesObj = (root.has("modules") && root.get("modules").isJsonObject())
                ? root.getAsJsonObject("modules") : null;
        JsonObject baseModulesObj = (useBaseline && baseline.has("modules") && baseline.get("modules").isJsonObject())
                ? baseline.getAsJsonObject("modules") : null;

        if (modulesObj != null || baseModulesObj != null) {
            for (Module m : ModuleManager.getInstance().getModules()) {
                JsonObject mObj = null;
                if (modulesObj != null) {
                    if (modulesObj.has(m.getName()) && modulesObj.get(m.getName()).isJsonObject()) {
                        mObj = modulesObj.getAsJsonObject(m.getName());
                    } else if ("OpticumeAura".equals(m.getName()) && modulesObj.has("OptimusAura")
                            && modulesObj.get("OptimusAura").isJsonObject()) {
                        mObj = modulesObj.getAsJsonObject("OptimusAura");
                    }
                }
                JsonObject baseMObj = (baseModulesObj != null && baseModulesObj.has(m.getName())
                        && baseModulesObj.get(m.getName()).isJsonObject())
                        ? baseModulesObj.getAsJsonObject(m.getName()) : null;

                if (mObj == null) {
                    if (baseMObj != null) {
                        applyModuleFromObject(m, baseMObj, null);
                    }
                    continue;
                }
                applyModuleFromObject(m, mObj, baseMObj);
            }

            if (modulesObj != null) {
                if (isPre120) {
                    ConfigMigrator.migratePre120Modules(modulesObj);
                }
                if (isPre121) {
                    ConfigMigrator.migratePre121Modules(modulesObj);
                }
                if (!dev.opticumeclient.client.render.font.FontPreferences.hasPersistedChoice()
                        && modulesObj.has("CustomFont") && modulesObj.get("CustomFont").isJsonObject()) {
                    JsonObject cfObj = modulesObj.getAsJsonObject("CustomFont");
                    boolean cfEnabled = !cfObj.has("enabled") || !cfObj.get("enabled").isJsonPrimitive()
                            || cfObj.get("enabled").getAsBoolean();
                    JsonObject cfSet = (cfObj.has("settings") && cfObj.get("settings").isJsonObject())
                            ? cfObj.getAsJsonObject("settings") : null;
                    String cfStyle = (cfSet != null && cfSet.has("Style") && cfSet.get("Style").isJsonPrimitive())
                            ? cfSet.get("Style").getAsString() : "Modern";
                    Float cfScale = tryGetFiniteFloat(cfSet, "Scale");
                    Boolean cfShadow = (cfSet != null && cfSet.has("Shadow") && cfSet.get("Shadow").isJsonPrimitive())
                            ? cfSet.get("Shadow").getAsBoolean() : null;
                    dev.opticumeclient.client.render.font.FontPreferences.migrateFromLegacyCustomFont(
                            cfEnabled, cfStyle, cfScale, cfShadow);
                }
            }
        }

        JsonObject hudObj = (root.has("hud") && root.get("hud").isJsonObject())
                ? root.getAsJsonObject("hud") : null;
        JsonObject baseHudObj = (useBaseline && baseline.has("hud") && baseline.get("hud").isJsonObject())
                ? baseline.getAsJsonObject("hud") : null;

        if (hudObj != null || baseHudObj != null) {
            for (HudManager.DraggableWidget w : HudManager.getInstance().getWidgets()) {
                JsonObject wObj = (hudObj != null && hudObj.has(w.getName()) && hudObj.get(w.getName()).isJsonObject())
                        ? hudObj.getAsJsonObject(w.getName()) : null;
                JsonObject baseWObj = (baseHudObj != null && baseHudObj.has(w.getName()) && baseHudObj.get(w.getName()).isJsonObject())
                        ? baseHudObj.getAsJsonObject(w.getName()) : null;

                Float x = tryGetFiniteFloat(wObj, "x");
                Float y = tryGetFiniteFloat(wObj, "y");
                if (x != null && y != null) {
                    w.setPosition(x, y);
                } else {
                    Float baseX = tryGetFiniteFloat(baseWObj, "x");
                    Float baseY = tryGetFiniteFloat(baseWObj, "y");
                    if (baseX != null && baseY != null) {
                        w.setPosition(baseX, baseY);
                    }
                }

                Float scale = tryGetFiniteFloat(wObj, "scale");
                if (scale != null) {
                    w.setScale(scale);
                } else {
                    Float baseScale = tryGetFiniteFloat(baseWObj, "scale");
                    if (baseScale != null) {
                        w.setScale(baseScale);
                    }
                }
            }
        }

        if (isPre153) {
            ConfigMigrator.migratePre153Configs(root);
        }
        if (isPre154) {
            ConfigMigrator.migratePre154Configs(root);
        }
        if (isPre155) {
            ConfigMigrator.migratePre155Configs(root);
        }
    }

    public static List<String> deserializeSelectedModules(JsonObject root, Collection<String> requestedNames) {
        List<String> loaded = new ArrayList<>();
        if (root == null || requestedNames == null || requestedNames.isEmpty()) {
            return loaded;
        }
        JsonObject modulesObj = (root.has("modules") && root.get("modules").isJsonObject())
                ? root.getAsJsonObject("modules") : null;
        if (modulesObj == null) {
            return loaded;
        }

        ModuleManager mm = ModuleManager.getInstance();
        Set<String> appliedCanonical = new LinkedHashSet<>();
        for (String req : requestedNames) {
            if (req == null || req.isBlank()) continue;
            Module target = findModule(mm, req.trim());
            if (target == null || !appliedCanonical.add(target.getName())) {
                continue;
            }
            JsonObject mObj = findModuleJson(modulesObj, target.getName());
            if (mObj == null) {
                appliedCanonical.remove(target.getName());
                continue;
            }
            applyModuleFromObject(target, mObj, null);
            loaded.add(target.getName());
        }
        return loaded;
    }

    private static JsonObject findModuleJson(JsonObject modulesObj, String canonicalName) {
        if (modulesObj.has(canonicalName) && modulesObj.get(canonicalName).isJsonObject()) {
            return modulesObj.getAsJsonObject(canonicalName);
        }
        if ("OpticumeAura".equals(canonicalName) && modulesObj.has("OptimusAura")
                && modulesObj.get("OptimusAura").isJsonObject()) {
            return modulesObj.getAsJsonObject("OptimusAura");
        }
        for (Map.Entry<String, JsonElement> entry : modulesObj.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(canonicalName) && entry.getValue().isJsonObject()) {
                return entry.getValue().getAsJsonObject();
            }
        }
        return null;
    }

    private static void applyModuleFromObject(Module m, JsonObject primary, JsonObject fallback) {
        if (m instanceof dev.opticumeclient.client.modules.other.AutoBuyModule) {
            if (primary.has("keyBind") && primary.get("keyBind").isJsonPrimitive()) {
                m.setKeyBind(primary.get("keyBind").getAsInt());
            } else if (fallback != null && fallback.has("keyBind") && fallback.get("keyBind").isJsonPrimitive()) {
                m.setKeyBind(fallback.get("keyBind").getAsInt());
            }
            return;
        }
        if (primary.has("keyBind") && primary.get("keyBind").isJsonPrimitive()) {
            m.setKeyBind(primary.get("keyBind").getAsInt());
        } else if (fallback != null && fallback.has("keyBind") && fallback.get("keyBind").isJsonPrimitive()) {
            m.setKeyBind(fallback.get("keyBind").getAsInt());
        }

        JsonObject sObj = (primary.has("settings") && primary.get("settings").isJsonObject())
                ? primary.getAsJsonObject("settings") : null;
        JsonObject fallbackSObj = (fallback != null && fallback.has("settings") && fallback.get("settings").isJsonObject())
                ? fallback.getAsJsonObject("settings") : null;

        if (sObj != null || fallbackSObj != null) {
            for (Setting<?> s : m.getFlatSettings()) {
                JsonElement el = null;
                if (sObj != null && sObj.has(s.getName())) {
                    el = sObj.get(s.getName());
                } else if (fallbackSObj != null && fallbackSObj.has(s.getName())) {
                    el = fallbackSObj.get(s.getName());
                }
                if (el != null) {
                    applySettingElement(s, el);
                }
            }
        }

        if (primary.has("enabled") && primary.get("enabled").isJsonPrimitive()) {
            m.setEnabled(primary.get("enabled").getAsBoolean());
        } else if (fallback != null && fallback.has("enabled") && fallback.get("enabled").isJsonPrimitive()) {
            m.setEnabled(fallback.get("enabled").getAsBoolean());
        }
    }

    /**
     * Extracts a finite float property from a JSON object, returning {@code null} for missing,
     * null, non-numeric, or non-finite values without throwing.
     */
    public static Float tryGetFiniteFloat(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key)) {
            return null;
        }
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            float value = el.getAsFloat();
            return Float.isFinite(value) ? value : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static void applySettingElement(Setting<?> s, JsonElement el) {
        try {
            if (s instanceof BooleanSetting bs && el.isJsonPrimitive()) {
                bs.setValue(el.getAsBoolean());
            } else if (s instanceof NumberSetting ns && el.isJsonPrimitive()) {
                ns.setValueClamped(el.getAsDouble());
            } else if (s instanceof ModeSetting ms && el.isJsonPrimitive()) {
                if (el.getAsJsonPrimitive().isBoolean()) {
                    boolean b = el.getAsBoolean();
                    if (!ms.getModes().isEmpty()) {
                        ms.setMode(b && ms.getModes().size() > 1 ? ms.getModes().get(1) : ms.getModes().get(0));
                    }
                } else {
                    ms.setMode(el.getAsString());
                }
            } else if (s instanceof MultiBoxSetting mbs && el.isJsonArray()) {
                JsonArray arr = el.getAsJsonArray();
                List<String> active = new ArrayList<>();
                for (JsonElement item : arr) {
                    if (item.isJsonPrimitive()) active.add(item.getAsString().toLowerCase());
                }
                for (String opt : mbs.getOptions()) {
                    mbs.set(opt, active.contains(opt.toLowerCase()));
                }
            } else if (s instanceof ColorSetting cs && el.isJsonObject()) {
                JsonObject cObj = el.getAsJsonObject();
                if (cObj.has("color")) cs.setValue(cObj.get("color").getAsInt());
                if (cObj.has("rainbow")) cs.setRainbow(cObj.get("rainbow").getAsBoolean());
                if (cObj.has("themeSync")) cs.setThemeSync(cObj.get("themeSync").getAsBoolean());
            } else if (s instanceof TextSetting ts && el.isJsonPrimitive()) {
                ts.setText(el.getAsString());
            } else if (s instanceof BindSetting bindSetting && el.isJsonPrimitive()) {
                bindSetting.setValue(el.getAsInt());
            }
        } catch (Throwable ignored) {
        }
    }

    public static Module findModule(ModuleManager mm, String name) {
        for (Module m : mm.getModules()) {
            if (m.getName().equalsIgnoreCase(name)) return m;
        }
        return null;
    }

    public static void setModeSetting(Module m, String settingName, String modeVal) {
        for (Setting<?> s : m.getFlatSettings()) {
            if (s instanceof ModeSetting ms && s.getName().equalsIgnoreCase(settingName)) {
                ms.setMode(modeVal);
                return;
            }
        }
    }

    public static void setBoolSetting(Module m, String settingName, boolean val) {
        for (Setting<?> s : m.getFlatSettings()) {
            if (s instanceof BooleanSetting bs && s.getName().equalsIgnoreCase(settingName)) {
                bs.setValue(val);
                return;
            }
        }
    }

    public static void setNumberSetting(Module m, String settingName, double val) {
        for (Setting<?> s : m.getFlatSettings()) {
            if (s instanceof NumberSetting ns && s.getName().equalsIgnoreCase(settingName)) {
                ns.setValueClamped(val);
                return;
            }
        }
    }
}
