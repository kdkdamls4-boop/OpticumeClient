package dev.opticumeclient.client.combat.neuro.arena;

import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;
import java.util.UUID;

/**
 * Shared thread-safe configuration and live session state for the Singleplayer Neuro Arena.
 * Client-side target detection identifies the arena bot strictly by {@link #activeBotUuid},
 * since server entity command tags are not replicated to clients.
 */
public final class NeuroArenaConfig {
    public enum BotMode {
        STRAFE("Strafe"),
        PVP_NORMAL("PvP Normal"),
        COMBO("Combo"),
        VERTICAL("Vertical");

        private final String label;

        BotMode(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public BotMode next() {
            BotMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static BotMode fromString(String raw) {
            if (raw == null) return STRAFE;
            String norm = raw.trim().toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
            return switch (norm) {
                case "pvp", "pvpnormal", "normal" -> PVP_NORMAL;
                case "combo" -> COMBO;
                case "vertical", "vert", "pitch" -> VERTICAL;
                default -> STRAFE;
            };
        }
    }

    private static volatile BotMode botMode = BotMode.STRAFE;
    private static volatile boolean practiceNoDeath = true;
    private static volatile boolean autoRecord = true;

    private static volatile boolean arenaServerActive = false;
    private static volatile boolean botEnabled = false;
    private static volatile UUID activeBotUuid = null;
    private static volatile int activeBotEntityId = -1;
    private static volatile boolean arenaOwnedRecording = false;

    private static volatile long pendingArenaCreationUntilMs = 0L;
    private static volatile boolean pendingResetArena = false;
    private static volatile boolean pendingStartBot = false;
    private static volatile boolean pendingStopBot = false;

    private NeuroArenaConfig() {
    }

    public static BotMode getBotMode() {
        return botMode;
    }

    public static void setBotMode(BotMode mode) {
        if (mode != null) {
            botMode = mode;
        }
    }

    public static boolean isPracticeNoDeath() {
        return practiceNoDeath;
    }

    public static void setPracticeNoDeath(boolean enabled) {
        practiceNoDeath = enabled;
    }

    public static boolean isAutoRecord() {
        return autoRecord;
    }

    public static void setAutoRecord(boolean enabled) {
        autoRecord = enabled;
    }

    public static boolean isArenaServerActive() {
        return arenaServerActive;
    }

    public static void setArenaServerActive(boolean active) {
        arenaServerActive = active;
        if (!active) {
            botEnabled = false;
            activeBotUuid = null;
            activeBotEntityId = -1;
        }
    }

    public static boolean isBotEnabled() {
        return botEnabled;
    }

    public static void setBotEnabled(boolean enabled) {
        botEnabled = enabled;
        if (!enabled) {
            activeBotUuid = null;
            activeBotEntityId = -1;
        }
    }

    public static UUID getActiveBotUuid() {
        return activeBotUuid;
    }

    public static int getActiveBotEntityId() {
        return activeBotEntityId;
    }

    public static void setActiveBot(UUID uuid, int entityId) {
        activeBotUuid = uuid;
        activeBotEntityId = entityId;
    }

    public static void clearActiveBot() {
        activeBotUuid = null;
        activeBotEntityId = -1;
    }

    public static boolean isActiveArenaBot(LivingEntity entity) {
        if (entity == null || !arenaServerActive) {
            return false;
        }
        UUID uuid = activeBotUuid;
        return uuid != null && uuid.equals(entity.getUUID());
    }

    public static boolean isArenaOwnedRecording() {
        return arenaOwnedRecording;
    }

    public static void setArenaOwnedRecording(boolean owned) {
        arenaOwnedRecording = owned;
    }

    public static void markPendingArenaCreation() {
        pendingArenaCreationUntilMs = System.currentTimeMillis() + 30_000L;
    }

    public static boolean consumePendingArenaCreation() {
        long until = pendingArenaCreationUntilMs;
        pendingArenaCreationUntilMs = 0L;
        return until > System.currentTimeMillis();
    }

    public static void requestStartBot() {
        pendingStopBot = false;
        pendingStartBot = true;
    }

    public static void requestStopBot() {
        pendingStartBot = false;
        pendingStopBot = true;
    }

    public static void requestResetArena() {
        pendingResetArena = true;
    }

    public static boolean consumePendingStartBot() {
        boolean v = pendingStartBot;
        pendingStartBot = false;
        return v;
    }

    public static boolean consumePendingStopBot() {
        boolean v = pendingStopBot;
        pendingStopBot = false;
        return v;
    }

    public static boolean consumePendingResetArena() {
        boolean v = pendingResetArena;
        pendingResetArena = false;
        return v;
    }

    public static void resetForTests() {
        botMode = BotMode.STRAFE;
        practiceNoDeath = true;
        autoRecord = true;
        arenaServerActive = false;
        botEnabled = false;
        activeBotUuid = null;
        activeBotEntityId = -1;
        arenaOwnedRecording = false;
        pendingArenaCreationUntilMs = 0L;
        pendingResetArena = false;
        pendingStartBot = false;
        pendingStopBot = false;
    }
}
