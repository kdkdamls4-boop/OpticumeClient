package dev.opticumeclient.client.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.Setting;

/**
 * Format-version comparison and legacy config migration steps (pre-1.2.0 through pre-1.5.5).
 */
public final class ConfigMigrator {
    private ConfigMigrator() {
    }

    public static int compareFormatVersion(String v1, String v2) {
        int[] a = parseVersionParts(v1);
        int[] b = parseVersionParts(v2);
        for (int i = 0; i < 3; i++) {
            int cmp = Integer.compare(a[i], b[i]);
            if (cmp != 0) return cmp;
        }
        return 0;
    }

    private static int[] parseVersionParts(String version) {
        if (version == null) return new int[]{0, 0, 0};
        String trimmed = version.trim();
        int dash = trimmed.indexOf('-');
        if (dash >= 0) trimmed = trimmed.substring(0, dash);
        int plus = trimmed.indexOf('+');
        if (plus >= 0) trimmed = trimmed.substring(0, plus);
        String[] segs = trimmed.split("\\.");
        int[] out = new int[]{0, 0, 0};
        for (int i = 0; i < Math.min(3, segs.length); i++) {
            String digits = segs[i].replaceAll("[^0-9]", "");
            if (digits.isEmpty()) {
                out[i] = 0;
                continue;
            }
            try {
                long val = Long.parseLong(digits);
                out[i] = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, val));
            } catch (NumberFormatException ignored) {
                out[i] = Integer.MAX_VALUE;
            }
        }
        return out;
    }

    public static void migratePre120Modules(JsonObject modulesObj) {
        ModuleManager mm = ModuleManager.getInstance();

        if (modulesObj.has("InfoHUD") && modulesObj.get("InfoHUD").isJsonObject()) {
            JsonObject infoObj = modulesObj.getAsJsonObject("InfoHUD");
            boolean masterOn = !infoObj.has("enabled") || !infoObj.get("enabled").isJsonPrimitive()
                    || infoObj.get("enabled").getAsBoolean();
            JsonObject infoSettings = (infoObj.has("settings") && infoObj.get("settings").isJsonObject())
                    ? infoObj.getAsJsonObject("settings") : null;

            String[][] mappings = {
                    {"Watermark", "Watermark"},
                    {"DynamicIsland", "DynamicIsland"},
                    {"ArrayList", "ArrayList"},
                    {"StaffList", "StaffList"},
                    {"Radar", "Radar"},
                    {"BpsGraph", "BPSGraph"},
                    {"TotemCounter", "TotemCounter"},
                    {"Coordinates", "Coordinates"},
                    {"Notifications", "Notifications"}
            };
            for (String[] pair : mappings) {
                String legacySetting = pair[0];
                String targetModule = pair[1];
                if (modulesObj.has(targetModule)) continue;
                Module m = ConfigSerializer.findModule(mm, targetModule);
                if (m != null && infoSettings != null && infoSettings.has(legacySetting)
                        && infoSettings.get(legacySetting).isJsonPrimitive()) {
                    m.setEnabled(masterOn && infoSettings.get(legacySetting).getAsBoolean());
                }
            }
        }

        for (String visualName : new String[]{"Arrows", "NameTags"}) {
            if (!modulesObj.has(visualName)) continue;
            Module m = ConfigSerializer.findModule(mm, visualName);
            if (m != null) {
                for (Setting<?> s : m.getFlatSettings()) {
                    if (s instanceof MultiBoxSetting mbs && "Отображать".equals(s.getName())) {
                        mbs.set("Голых", true);
                    }
                }
            }
        }

        Module jumpCircles = ConfigSerializer.findModule(mm, "JumpCircles");
        if (jumpCircles != null) {
            for (Setting<?> s : jumpCircles.getFlatSettings()) {
                if (s instanceof ModeSetting ms && "Style".equals(s.getName()) && ms.is("Double Wave")) {
                    ms.setMode("Desire Effect");
                }
            }
        }
    }

    public static void migratePre121Modules(JsonObject modulesObj) {
        ModuleManager mm = ModuleManager.getInstance();

        if (modulesObj.has("NoHurtCam") && modulesObj.get("NoHurtCam").isJsonObject()) {
            JsonObject nhc = modulesObj.getAsJsonObject("NoHurtCam");
            if (nhc.has("enabled") && nhc.get("enabled").isJsonPrimitive() && nhc.get("enabled").getAsBoolean()) {
                Module noRender = ConfigSerializer.findModule(mm, "NoRender");
                if (noRender != null) {
                    ConfigSerializer.setBoolSetting(noRender, "HurtCam", true);
                }
            }
        }

        if (modulesObj.has("Atmosphere") && modulesObj.get("Atmosphere").isJsonObject()) {
            JsonObject atmoObj = modulesObj.getAsJsonObject("Atmosphere");
            Module ambience = ConfigSerializer.findModule(mm, "Ambience");
            if (ambience != null) {
                boolean atmoOn = atmoObj.has("enabled") && atmoObj.get("enabled").isJsonPrimitive()
                        && atmoObj.get("enabled").getAsBoolean();
                if (atmoOn) {
                    ambience.setEnabled(true);
                    ConfigSerializer.setBoolSetting(ambience, "Atmosphere", true);
                }
                if (atmoObj.has("settings") && atmoObj.get("settings").isJsonObject()) {
                    JsonObject sObj = atmoObj.getAsJsonObject("settings");
                    String[][] renamed = {
                            {"Preset", "Atmo Preset"},
                            {"Color Mode", "Atmo Color Mode"},
                            {"Fog Color", "Atmo Fog Color"},
                            {"Ripple Strength", "Atmo Ripple Str"}
                    };
                    for (String[] pair : renamed) {
                        if (!sObj.has(pair[0])) continue;
                        JsonElement el = sObj.get(pair[0]);
                        for (Setting<?> s : ambience.getFlatSettings()) {
                            if (!pair[1].equals(s.getName())) continue;
                            try {
                                if (s instanceof ModeSetting ms && el.isJsonPrimitive()) ms.setMode(el.getAsString());
                                else if (s instanceof NumberSetting ns && el.isJsonPrimitive()) ns.setValueClamped(el.getAsDouble());
                                else if (s instanceof ColorSetting cs && el.isJsonObject()) {
                                    JsonObject cObj = el.getAsJsonObject();
                                    if (cObj.has("color")) cs.setValue(cObj.get("color").getAsInt());
                                    if (cObj.has("rainbow")) cs.setRainbow(cObj.get("rainbow").getAsBoolean());
                                    if (cObj.has("themeSync")) cs.setThemeSync(cObj.get("themeSync").getAsBoolean());
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    String[] sameName = {
                            "Volumetric Fog", "Fog Density", "Fog Height", "Turbulence", "Sun Scatter",
                            "Ground Haze", "Haze Density", "Precipitation", "Precip Type", "Precip Density",
                            "Surface Ripples", "Lightning", "Wind"
                    };
                    for (String key : sameName) {
                        if (!sObj.has(key)) continue;
                        JsonElement el = sObj.get(key);
                        for (Setting<?> s : ambience.getFlatSettings()) {
                            if (!key.equals(s.getName())) continue;
                            try {
                                if (s instanceof BooleanSetting bs && el.isJsonPrimitive()) bs.setValue(el.getAsBoolean());
                                else if (s instanceof NumberSetting ns && el.isJsonPrimitive()) ns.setValueClamped(el.getAsDouble());
                                else if (s instanceof ModeSetting ms && el.isJsonPrimitive()) ms.setMode(el.getAsString());
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }
        }
    }

    public static void migratePre153Configs(JsonObject root) {
        ModuleManager mm = ModuleManager.getInstance();

        HudManager.DraggableWidget cd = HudManager.getInstance().getWidget("CooldownsHUD");
        HudManager.DraggableWidget crd = HudManager.getInstance().getWidget("Coordinates");
        if (cd != null && crd != null) {
            float cdH = Math.max(60.0f, cd.getScaledHeight());
            float crdH = Math.max(20.0f, crd.getScaledHeight());
            boolean horizOverlap = Math.abs(cd.getX() - crd.getX()) < 150.0f;
            boolean vertOverlap = cd.getY() + cdH > crd.getY() - 2.0f && cd.getY() < crd.getY() + crdH + 2.0f;
            if (horizOverlap && vertOverlap) {
                float safeY = Math.max(8.0f, crd.getY() - cdH - 6.0f);
                cd.setPosition(cd.getX(), safeY);
            }
        }

        Module betterTab = ConfigSerializer.findModule(mm, "BetterTab");
        if (betterTab != null) {
            for (Setting<?> s : betterTab.getFlatSettings()) {
                if (s instanceof NumberSetting ns && "PosX".equalsIgnoreCase(s.getName())) {
                    if (Math.abs(ns.getValue() - 411.0) <= 1.5) {
                        ns.setValueClamped(-1.0);
                        HudManager.DraggableWidget tabW = HudManager.getInstance().getWidget("TabList");
                        if (tabW != null) {
                            tabW.setPosition(-1.0f, tabW.getY());
                        }
                    }
                    break;
                }
            }
        }

        Module watermark = ConfigSerializer.findModule(mm, "Watermark");
        if (watermark != null) {
            double wx = -1.0;
            for (Setting<?> s : watermark.getFlatSettings()) {
                if (s instanceof NumberSetting ns && "PosX".equalsIgnoreCase(s.getName())) {
                    wx = ns.getValue();
                    break;
                }
            }
            if (wx >= 330.0 && wx <= 450.0) {
                ConfigSerializer.setBoolSetting(watermark, "Auto Center", true);
            }
        }

        Module culling = ConfigSerializer.findModule(mm, "EntityCulling");
        if (culling != null && !culling.isEnabled()) {
            culling.setEnabled(true);
            ConfigSerializer.setBoolSetting(culling, "Keep Players", true);
        }

        Module iface = ConfigSerializer.findModule(mm, "Interface");
        if (iface != null) {
            for (Setting<?> s : iface.getFlatSettings()) {
                if (s instanceof NumberSetting ns && "BlurPasses".equalsIgnoreCase(s.getName())
                        && Math.abs(ns.getValue() - 3.0) < 0.01) {
                    ns.setValueClamped(2.0);
                    break;
                }
            }
        }
    }

    public static void migratePre154Configs(JsonObject root) {
        ModuleManager mm = ModuleManager.getInstance();

        HudManager.DraggableWidget armor = HudManager.getInstance().getWidget("ArmorHUD");
        HudManager.DraggableWidget potion = HudManager.getInstance().getWidget("PotionHUD");
        if (armor != null && potion != null) {
            float armorH = Math.max(144.0f, armor.getScaledHeight());
            float potionH = Math.max(36.0f, potion.getScaledHeight());
            boolean horizOverlap = Math.abs(armor.getX() - potion.getX()) < 60.0f;
            boolean vertOverlap = armor.getY() + armorH > potion.getY() - 4.0f
                    && armor.getY() < potion.getY() + potionH + 4.0f;
            if (horizOverlap && vertOverlap) {
                float safeY = Math.max(8.0f, potion.getY() - armorH - 8.0f);
                armor.setPosition(armor.getX(), safeY);
                Module armorMod = ConfigSerializer.findModule(mm, "ArmorHUD");
                if (armorMod != null) {
                    ConfigSerializer.setNumberSetting(armorMod, "PosY", safeY);
                }
            }
        }

        HudManager.DraggableWidget inv = HudManager.getInstance().getWidget("InventoryHUD");
        if (inv != null && inv.getY() < 85.0f && inv.getX() >= 280.0f && inv.getX() <= 620.0f) {
            inv.setPosition(760.0f, 415.0f);
            Module invMod = ConfigSerializer.findModule(mm, "InventoryHUD");
            if (invMod != null) {
                ConfigSerializer.setNumberSetting(invMod, "PosX", 760.0);
                ConfigSerializer.setNumberSetting(invMod, "PosY", 415.0);
            }
        }

        Module arrayList = ConfigSerializer.findModule(mm, "ArrayList");
        if (arrayList != null) {
            ConfigSerializer.setBoolSetting(arrayList, "Hide HUD", true);
        }

        Module ambience = ConfigSerializer.findModule(mm, "Ambience");
        if (ambience != null) {
            ConfigSerializer.setModeSetting(ambience, "Shader Quality", "Balanced");
        }
    }

    public static void migratePre155Configs(JsonObject root) {
        ModuleManager mm = ModuleManager.getInstance();
        JsonObject modulesObj = (root != null && root.has("modules") && root.get("modules").isJsonObject())
                ? root.getAsJsonObject("modules") : null;

        Module aura = ConfigSerializer.findModule(mm, "OpticumeAura");
        if (aura != null) {
            JsonObject auraSettings = null;
            if (modulesObj != null) {
                if (modulesObj.has("OpticumeAura") && modulesObj.get("OpticumeAura").isJsonObject()) {
                    JsonObject mObj = modulesObj.getAsJsonObject("OpticumeAura");
                    if (mObj.has("settings") && mObj.get("settings").isJsonObject()) {
                        auraSettings = mObj.getAsJsonObject("settings");
                    }
                } else if (modulesObj.has("OptimusAura") && modulesObj.get("OptimusAura").isJsonObject()) {
                    JsonObject mObj = modulesObj.getAsJsonObject("OptimusAura");
                    if (mObj.has("settings") && mObj.get("settings").isJsonObject()) {
                        auraSettings = mObj.getAsJsonObject("settings");
                    }
                }
            }
            if (auraSettings != null && auraSettings.has("AimMode") && auraSettings.get("AimMode").isJsonPrimitive()) {
                String oldAim = auraSettings.get("AimMode").getAsString().trim();
                if ("Smooth".equalsIgnoreCase(oldAim)) {
                    ConfigSerializer.setModeSetting(aura, "AimMode", "Organic");
                } else if ("SnapOnHit".equalsIgnoreCase(oldAim)) {
                    ConfigSerializer.setModeSetting(aura, "AimMode", "Snap");
                }
            }
            String savedPreset = "";
            if (auraSettings != null && auraSettings.has("Preset") && auraSettings.get("Preset").isJsonPrimitive()) {
                savedPreset = auraSettings.get("Preset").getAsString().trim();
            } else {
                for (Setting<?> s : aura.getFlatSettings()) {
                    if (s instanceof ModeSetting ms && "Preset".equalsIgnoreCase(s.getName())) {
                        savedPreset = ms.getMode();
                        break;
                    }
                }
            }
            if (!"Custom".equalsIgnoreCase(savedPreset)) {
                for (Setting<?> s : aura.getFlatSettings()) {
                    if (s instanceof NumberSetting ns && "HitboxMargin".equalsIgnoreCase(s.getName())) {
                        if (ns.getValue() > 0.10) {
                            boolean strict = "HolyWorld".equalsIgnoreCase(savedPreset)
                                    || "FunTime".equalsIgnoreCase(savedPreset)
                                    || "SpookyTime".equalsIgnoreCase(savedPreset)
                                    || "Grim 1.21".equalsIgnoreCase(savedPreset);
                            ns.setValueClamped(strict ? 0.0 : 0.04);
                        }
                        break;
                    }
                }
            }
        }

        Module legitAura = ConfigSerializer.findModule(mm, "LegitAura");
        if (legitAura != null && modulesObj != null && modulesObj.has("LegitAura") && modulesObj.get("LegitAura").isJsonObject()) {
            JsonObject mObj = modulesObj.getAsJsonObject("LegitAura");
            if (mObj.has("settings") && mObj.get("settings").isJsonObject()) {
                JsonObject sObj = mObj.getAsJsonObject("settings");
                if (sObj.has("AimMode") && sObj.get("AimMode").isJsonPrimitive()
                        && "Standard".equalsIgnoreCase(sObj.get("AimMode").getAsString().trim())) {
                    ConfigSerializer.setModeSetting(legitAura, "AimMode", "Organic");
                }
            }
        }

        Module betterTab = ConfigSerializer.findModule(mm, "BetterTab");
        if (betterTab != null) {
            ConfigSerializer.setBoolSetting(betterTab, "Auto Center", true);
            ConfigSerializer.setNumberSetting(betterTab, "PosX", -1.0);
            HudManager.DraggableWidget tabW = HudManager.getInstance().getWidget("TabList");
            if (tabW != null) {
                tabW.syncExternalPosition(-1.0f, tabW.getY());
            }
        }
    }
}
