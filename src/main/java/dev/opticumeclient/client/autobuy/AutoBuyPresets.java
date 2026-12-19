package dev.opticumeclient.client.autobuy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ready-made HolyWorld / FunTime item presets with mandatory undo snapshots
 * and safe live-market price discovery (never injecting outdated hardcoded wipe prices).
 */
public final class AutoBuyPresets {
    public enum Preset {
        HW_META("HW Мета"),
        HW_CONSUMABLES("HW Расход"),
        FT_FARM("FT Фарм"),
        CLEAR("Сброс");

        public final String label;

        Preset(String label) {
            this.label = label;
        }
    }

    public enum ApplyMode {
        WITH_MARKET_ANALYSIS,
        WITHOUT_ANALYSIS
    }

    private AutoBuyPresets() {
    }

    public static void apply(Preset preset) {
        apply(preset, ApplyMode.WITHOUT_ANALYSIS);
    }

    public static boolean matchesPreset(Preset preset, ItemEntry e) {
        if (preset == null || e == null || preset == Preset.CLEAR) {
            return false;
        }
        String name = e.displayName == null ? "" : e.displayName.toLowerCase(Locale.ROOT);
        String id = e.itemId == null ? "" : e.itemId.toLowerCase(Locale.ROOT);
        return switch (preset) {
            case HW_META -> name.contains("eternity") || name.contains("infinity") || name.contains("stinger")
                    || id.equals("minecraft:totem_of_undying") || id.equals("minecraft:player_head");
            case HW_CONSUMABLES -> id.contains("potion") || id.contains("experience_bottle")
                    || id.contains("golden_apple") || id.equals("minecraft:ender_pearl")
                    || id.equals("minecraft:chorus_fruit") || id.equals("minecraft:totem_of_undying")
                    || id.endsWith("_spawn_egg");
            case FT_FARM -> !e.requireCustom && !e.matchAnySword && !e.isArmor();
            case CLEAR -> false;
        };
    }

    public static int countMatching(Preset preset) {
        if (preset == null || preset == Preset.CLEAR) {
            return 0;
        }
        synchronized (AutoBuyConfig.class) {
            AutoBuyConfig cfg = AutoBuyConfig.cfg();
            int count = 0;
            for (ItemEntry e : cfg.entries) {
                if (matchesPreset(preset, e)) {
                    count++;
                }
            }
            return count;
        }
    }

    public static List<ItemEntry> apply(Preset preset, ApplyMode mode) {
        if (preset == null) {
            return List.of();
        }
        ApplyMode effectiveMode = mode == null ? ApplyMode.WITHOUT_ANALYSIS : mode;
        Minecraft client = null;
        try {
            client = Minecraft.getInstance();
        } catch (Throwable ignored) {
        }
        if (effectiveMode == ApplyMode.WITH_MARKET_ANALYSIS && !PriceAutoParser.canRunMarketAnalysis(client)) {
            effectiveMode = ApplyMode.WITHOUT_ANALYSIS;
        }
        AutoBuyConfigManager.getInstance().captureUndoSnapshot("До «" + preset.label + "»");

        List<ItemEntry> matched = new ArrayList<>();
        synchronized (AutoBuyConfig.class) {
            AutoBuyConfig cfg = AutoBuyConfig.cfg();
            for (ItemEntry e : cfg.entries) {
                if (e == null) continue;
                if (preset == Preset.CLEAR) {
                    e.enabled = false;
                    e.maxUnitPrice = 0L;
                    e.marketPrice = 0L;
                    continue;
                }
                boolean match = matchesPreset(preset, e);
                e.enabled = match;
                if (match) {
                    matched.add(e);
                    if (effectiveMode == ApplyMode.WITH_MARKET_ANALYSIS) {
                        e.maxUnitPrice = 0L;
                        e.marketPrice = 0L;
                    }
                    // WITHOUT_ANALYSIS preserves player's existing maxUnitPrice (> 0) and leaves new items at 0.
                }
            }
            cfg.sourcePreset = preset == Preset.CLEAR ? "" : preset.name();
            AutoBuyConfig.save();
        }

        if (preset != Preset.CLEAR && effectiveMode == ApplyMode.WITH_MARKET_ANALYSIS && !matched.isEmpty()) {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.gui != null) {
                    mc.execute(() -> {
                        if (mc.gui != null && !(mc.gui.screen() instanceof AbstractContainerScreen<?>)
                                && mc.gui.screen() != null) {
                            mc.gui.setScreen(null);
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
            AutoBuyEngine.INSTANCE.parser.startMarketAnalysis(matched, false);
        }
        return matched;
    }
}
