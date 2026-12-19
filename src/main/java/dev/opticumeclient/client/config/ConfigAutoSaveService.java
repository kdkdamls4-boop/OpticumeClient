package dev.opticumeclient.client.config;

import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;

/**
 * Periodic client-tick driver for policy-aware Auto-Save, crash-recovery snapshots,
 * and one-time startup recovery notification.
 */
public final class ConfigAutoSaveService {
    private static final ConfigAutoSaveService INSTANCE = new ConfigAutoSaveService();

    private long lastAutoSaveCheckMs = 0L;
    private long lastRecoveryCheckMs = 0L;
    private long lastAutoSaveSuccessMs = 0L;
    private boolean startupRecoveryNotified = false;

    private ConfigAutoSaveService() {
    }

    public static ConfigAutoSaveService getInstance() {
        return INSTANCE;
    }

    public void onClientTick() {
        onClientTickAt(System.currentTimeMillis());
    }

    public synchronized void onClientTickAt(long nowMs) {
        ConfigManager cm = ConfigManager.getInstance();
        if (!cm.isInitialized()) {
            return;
        }

        if (!startupRecoveryNotified && ConfigRecoveryManager.getInstance().hasPendingRecovery()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null && mc.level != null && !PanicModule.isPanicActive()) {
                startupRecoveryNotified = true;
                ConfigRecoveryManager rm = ConfigRecoveryManager.getInstance();
                ChatUtils.sendClientMessage("§e[Recovery] §fНайден несохранённый снимок для §b"
                        + rm.getPendingSourceConfig() + " §7(" + rm.formatPendingTimestamp()
                        + ")§f. Восстановить: §a.config recovery restore §fили в меню Configs.");
                HudAlertBus.getInstance().addCustomAlert("Recovery", rm.getPendingSourceConfig() + " (" + rm.formatPendingTimestamp() + ")", true);
            }
        }

        if (!PanicModule.isPanicActive()) {
            WindowLifecycleController.getInstance().tryFlushPendingPrompt(Minecraft.getInstance());
        }
        if (PanicModule.isPanicActive()) {
            return;
        }
        if (!ConfigDirtyTracker.getInstance().isDirty()) {
            return;
        }

        ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
        if (cm.canAutoSaveActive()) {
            long intervalMs = policy.getAutoSaveIntervalSec() * 1000L;
            if (lastAutoSaveCheckMs == 0L) {
                lastAutoSaveCheckMs = nowMs;
                return;
            }
            if (nowMs - lastAutoSaveCheckMs >= intervalMs) {
                lastAutoSaveCheckMs = nowMs;
                if (cm.performAutoSaveIfDirty()) {
                    lastAutoSaveSuccessMs = nowMs;
                }
            }
            return;
        }

        if (policy.isRecoveryEnabled()) {
            long intervalMs = policy.getRecoveryIntervalSec() * 1000L;
            if (lastRecoveryCheckMs == 0L) {
                lastRecoveryCheckMs = nowMs;
                return;
            }
            if (nowMs - lastRecoveryCheckMs >= intervalMs) {
                lastRecoveryCheckMs = nowMs;
                ConfigRecoveryManager.getInstance().captureIfDirty("periodic");
            }
        }
    }

    public synchronized long getLastAutoSaveSuccessMs() {
        return lastAutoSaveSuccessMs;
    }

    public synchronized void markAutoSavedNow(long nowMs) {
        this.lastAutoSaveSuccessMs = nowMs;
        this.lastAutoSaveCheckMs = nowMs;
    }

    public synchronized void resetForTests() {
        lastAutoSaveCheckMs = 0L;
        lastRecoveryCheckMs = 0L;
        lastAutoSaveSuccessMs = 0L;
        startupRecoveryNotified = false;
    }
}
