package dev.opticumeclient.client.combat.neuro.arena;

import dev.opticumeclient.client.util.ChatUtils;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Launches the isolated local Singleplayer training world {@code opticume_neuro_arena}
 * and registers the "Neuro Arena" quick-launch button exclusively on {@link SelectWorldScreen}.
 */
public final class NeuroArenaLauncher {
    public static final String ARENA_WORLD_ID = "opticume_neuro_arena";
    public static final String ARENA_WORLD_TITLE = "Opticume Neuro Arena";
    public static final String ARENA_MARKER_FILE = "opticume_neuro_arena.marker";

    private static final AtomicBoolean EVENTS_REGISTERED = new AtomicBoolean(false);

    private NeuroArenaLauncher() {
    }

    public static void registerEvents() {
        registerSelectWorldButton();
    }

    public static void registerSelectWorldButton() {
        if (!EVENTS_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof SelectWorldScreen) {
                int bw = 96;
                int bh = 20;
                int bx = Math.max(8, scaledWidth - bw - 8);
                int by = 8;
                Button btn = Button.builder(Component.literal("Neuro Arena"), b -> launchArena(client, screen))
                        .bounds(bx, by, bw, bh)
                        .build();
                Screens.getWidgets(screen).add(btn);
            }
        });
    }

    public static boolean launchArena(Minecraft mc, Screen returnScreen) {
        if (mc == null) {
            return false;
        }
        if (mc.getCurrentServer() != null) {
            if (mc.player != null) {
                ChatUtils.sendError("Neuro Arena доступна только в одиночной игре!");
            }
            return false;
        }
        if (mc.level != null && !NeuroArenaGuard.isSingleplayerWorld(mc)) {
            if (mc.player != null) {
                ChatUtils.sendError("Neuro Arena заблокирована (активен сетевой/LAN мир)!");
            }
            return false;
        }

        if (mc.level != null && NeuroArenaGuard.isInDedicatedArena(mc)) {
            NeuroArenaConfig.requestStartBot();
            mc.gui.setScreen(null);
            return true;
        }

        if (mc.level != null && mc.hasSingleplayerServer()) {
            mc.disconnectWithSavingScreen();
        }

        NeuroArenaConfig.markPendingArenaCreation();
        NeuroArenaConfig.requestStartBot();
        Screen fallbackScreen = returnScreen != null ? returnScreen : new SelectWorldScreen(null);
        try {
            if (mc.getLevelSource().levelExists(ARENA_WORLD_ID)) {
                mc.createWorldOpenFlows().openWorld(ARENA_WORLD_ID, () -> mc.gui.setScreen(fallbackScreen));
            } else {
                LevelSettings settings = new LevelSettings(
                        ARENA_WORLD_TITLE,
                        GameType.SURVIVAL,
                        new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false),
                        true,
                        WorldDataConfiguration.DEFAULT
                );
                WorldOptions options = new WorldOptions(20260326L, false, false);
                mc.createWorldOpenFlows().createFreshLevel(
                        ARENA_WORLD_ID,
                        settings,
                        options,
                        WorldPresets::createTestWorldDimensions,
                        fallbackScreen
                );
            }
            return true;
        } catch (Throwable t) {
            if (mc.player != null) {
                ChatUtils.sendError("Не удалось открыть Neuro Arena: " + t.getMessage());
            }
            return false;
        }
    }
}
