package dev.opticumeclient.client.config;

import com.sun.jna.Platform;
import dev.opticumeclient.client.gui.ConfigSaveConfirmScreen;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.util.ChatUtils;
import dev.opticumeclient.client.util.Win32WindowBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * Coordinates SDL3 window minimize/restore and focus transitions (Minecraft 26.3) with
 * {@link ConfigDirtyTracker}, {@link ConfigRecoveryManager}, and Policy 3A confirmation prompts.
 */
public final class WindowLifecycleController {
    private static final WindowLifecycleController INSTANCE = new WindowLifecycleController();
    private static final long PROMPT_COOLDOWN_MS = 1500L;

    private volatile boolean pendingPrompt = false;
    private volatile long lastPromptedRevision = -1L;
    private volatile long lastPromptTimestampMs = 0L;
    private volatile boolean nativeDialogActive = false;

    private WindowLifecycleController() {
    }

    public static WindowLifecycleController getInstance() {
        return INSTANCE;
    }

    public void onWindowIconifiedChanged(boolean nextIconified) {
        if (nextIconified) {
            handleWindowDeactivated(true, System.currentTimeMillis());
        } else {
            handleWindowRestored();
        }
    }

    public void onWindowFocusChanged(boolean nextFocused) {
        if (!nextFocused) {
            if (ConfigPolicyStore.getInstance().isPromptOnFocusLoss()) {
                handleWindowDeactivated(false, System.currentTimeMillis());
            }
        } else {
            handleWindowRestored();
        }
    }

    public synchronized void handleWindowDeactivated(boolean minimized, long nowMs) {
        ConfigManager cm = ConfigManager.getInstance();
        if (!cm.isInitialized() || PanicModule.isPanicActive()) {
            return;
        }
        ConfigDirtyTracker tracker = ConfigDirtyTracker.getInstance();
        if (!tracker.isDirty()) {
            return;
        }
        if (cm.canAutoSaveActive()) {
            cm.performAutoSaveIfDirty();
            return;
        }

        ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
        if (policy.isRecoveryEnabled()) {
            ConfigRecoveryManager.getInstance().captureIfDirty(minimized ? "minimize" : "focus_loss");
        }

        ConfigPolicyStore.MinimizePromptMode mode = policy.getMinimizePromptMode();
        if (mode == ConfigPolicyStore.MinimizePromptMode.OFF) {
            return;
        }

        long rev = tracker.getMutationRevision();
        if (rev == lastPromptedRevision) {
            return;
        }
        if (lastPromptTimestampMs > 0L && (nowMs - lastPromptTimestampMs) < PROMPT_COOLDOWN_MS) {
            return;
        }
        lastPromptedRevision = rev;
        lastPromptTimestampMs = nowMs;

        if (mode == ConfigPolicyStore.MinimizePromptMode.NATIVE_WIN32 && Platform.isWindows() && canLaunchNativeDialog()) {
            launchNativeConfirmDialogAsync(cm.getActiveConfigName());
        } else {
            pendingPrompt = true;
        }
    }

    private boolean canLaunchNativeDialog() {
        if (nativeDialogActive) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc != null;
    }

    private void launchNativeConfirmDialogAsync(String activeName) {
        nativeDialogActive = true;
        String safeName = (activeName == null || activeName.isBlank()) ? "Default" : activeName;
        boolean writable = !ConfigManager.getInstance().isReadOnlyBuiltIn(safeName)
                && !ConfigPolicyStore.getInstance().isProtected(safeName);
        String msg = writable
                ? ("Конфиг \"" + safeName + "\" содержит несохранённые изменения.\n\nДа — сохранить конфиг\nНет — отменить изменения (перезагрузить с диска)\nОтмена — оставить несохранённым в памяти")
                : ("Конфиг \"" + safeName + "\" защищён от перезаписи.\n\nДа — сохранить как копию\nНет — отменить изменения (перезагрузить с диска)\nОтмена — оставить несохранённым в памяти");

        Thread dialogThread = new Thread(() -> {
            int result;
            try {
                result = Win32WindowBridge.showConfirmDialogW("OpticumeClient — Unsaved Config", msg);
            } finally {
                nativeDialogActive = false;
            }
            if (result == -1) {
                pendingPrompt = true;
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            mc.execute(() -> applyNativeDialogChoice(result, safeName));
        }, "Opticume-ConfigConfirm");
        dialogThread.setDaemon(true);
        dialogThread.start();
    }

    private void applyNativeDialogChoice(int result, String activeName) {
        if (PanicModule.isPanicActive() || !ConfigDirtyTracker.getInstance().isDirty()) {
            return;
        }
        ConfigManager cm = ConfigManager.getInstance();
        if (result == Win32WindowBridge.IDYES) {
            boolean readOnly = cm.isReadOnlyBuiltIn(activeName) || ConfigPolicyStore.getInstance().isProtected(activeName);
            if (readOnly) {
                String copyName = cm.saveAsCopy(activeName);
                if (copyName != null) {
                    ChatUtils.sendClientMessage("§a[Config] §fИзменения сохранены в копию §b" + copyName);
                }
            } else if (cm.saveConfig(activeName)) {
                ChatUtils.sendClientMessage("§a[Config] §fКонфиг §b" + cm.getActiveConfigName() + " §fсохранён.");
            }
        } else if (result == Win32WindowBridge.IDNO) {
            if (cm.discardUnsavedChanges()) {
                ChatUtils.sendClientMessage("§e[Config] §fНесохранённые изменения отменены.");
            }
        }
    }

    public void handleWindowRestored() {
        if (!pendingPrompt) {
            return;
        }
        ConfigManager cm = ConfigManager.getInstance();
        if (!cm.isInitialized()
                || PanicModule.isPanicActive()
                || !ConfigDirtyTracker.getInstance().isDirty()
                || cm.canAutoSaveActive()) {
            pendingPrompt = false;
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null) {
            pendingPrompt = false;
            return;
        }
        if (shouldDeferPrompt(mc)) {
            return;
        }
        pendingPrompt = false;
        mc.execute(() -> openConfirmScreenIfNeeded(mc));
    }

    public void tryFlushPendingPrompt(Minecraft mc) {
        if (!pendingPrompt || mc == null || mc.gui == null) {
            return;
        }
        ConfigManager cm = ConfigManager.getInstance();
        if (!cm.isInitialized()
                || PanicModule.isPanicActive()
                || !ConfigDirtyTracker.getInstance().isDirty()
                || cm.canAutoSaveActive()) {
            pendingPrompt = false;
            return;
        }
        if (shouldDeferPrompt(mc)) {
            return;
        }
        pendingPrompt = false;
        mc.execute(() -> openConfirmScreenIfNeeded(mc));
    }

    private static boolean shouldDeferPrompt(Minecraft mc) {
        if (mc.level == null || mc.gui.overlay() != null) {
            return true;
        }
        return isBlockingScreen(mc.gui.screen());
    }

    private static boolean isBlockingScreen(Screen current) {
        return current instanceof ConfigSaveConfirmScreen
                || current instanceof ConnectScreen
                || current instanceof LevelLoadingScreen
                || current instanceof ProgressScreen
                || current instanceof DisconnectedScreen
                || current instanceof DeathScreen
                || current instanceof AbstractContainerScreen<?>
                || current instanceof ChatScreen;
    }

    private void openConfirmScreenIfNeeded(Minecraft mc) {
        if (mc == null || mc.gui == null) {
            return;
        }
        if (PanicModule.isPanicActive() || !ConfigDirtyTracker.getInstance().isDirty()
                || ConfigManager.getInstance().canAutoSaveActive()) {
            return;
        }
        if (shouldDeferPrompt(mc)) {
            pendingPrompt = true;
            return;
        }
        Screen current = mc.gui.screen();
        mc.gui.setScreen(new ConfigSaveConfirmScreen(current));
    }

    public boolean isPendingPrompt() {
        return pendingPrompt;
    }

    public long getLastPromptedRevision() {
        return lastPromptedRevision;
    }

    public synchronized void clearPendingPrompt() {
        pendingPrompt = false;
        lastPromptedRevision = -1L;
    }

    public synchronized void resetForTests() {
        pendingPrompt = false;
        lastPromptedRevision = -1L;
        lastPromptTimestampMs = 0L;
        nativeDialogActive = false;
    }
}
