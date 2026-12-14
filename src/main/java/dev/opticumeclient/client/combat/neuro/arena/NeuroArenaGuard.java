package dev.opticumeclient.client.combat.neuro.arena;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;

/**
 * Strict 3-layer Singleplayer-only safety guard for the Neuro GRU training arena.
 * Refuses any multiplayer server, Realm, or LAN-published integrated server.
 */
public final class NeuroArenaGuard {
    private NeuroArenaGuard() {
    }

    public static boolean isSingleplayerWorld(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            return false;
        }
        if (!mc.hasSingleplayerServer() || !mc.isLocalServer() || mc.getCurrentServer() != null) {
            return false;
        }
        IntegratedServer srv = mc.getSingleplayerServer();
        return srv != null && !srv.isPublished();
    }

    public static boolean isPrivateIntegratedServer(MinecraftServer server) {
        return server instanceof IntegratedServer integrated
                && !integrated.isPublished()
                && server.isRunning();
    }

    public static boolean canLaunchFromClient(Minecraft mc) {
        if (mc == null) {
            return false;
        }
        if (mc.getCurrentServer() != null) {
            return false;
        }
        if (mc.level != null) {
            return isSingleplayerWorld(mc);
        }
        return true;
    }

    public static boolean isInDedicatedArena(Minecraft mc) {
        return isSingleplayerWorld(mc) && NeuroArenaConfig.isArenaServerActive();
    }
}
