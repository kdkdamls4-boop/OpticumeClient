package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import net.minecraft.client.player.LocalPlayer;

/**
 * Prevents server teleport / setback packets from snapping the client's camera rotation
 * while preserving the exact vanilla teleport confirmation angles sent back to the server.
 */
public class NoRotateSetModule extends Module {
    private static NoRotateSetModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим игнорирования поворота сервера", "SilentConfirm", "SilentConfirm", "KeepPitchOnly");
    private final BooleanSetting syncRotationManager = new BooleanSetting("SyncRotations", "Сообщать телепорт-ротацию в RotationManager", true);

    private float savedYaw;
    private float savedPitch;
    private float savedYawO;
    private float savedPitchO;
    private boolean pendingRestore = false;

    public NoRotateSetModule() {
        super("NoRotateSet", "Блокирует принудительный поворот камеры от сервера при телепорте", Category.OTHER);
        INSTANCE = this;
        addSetting(mode);
        addSetting(syncRotationManager);
    }

    public static NoRotateSetModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    public void beforeServerMovePlayer(LocalPlayer player) {
        if (!isEnabled() || player == null) {
            pendingRestore = false;
            return;
        }
        savedYaw = player.getYRot();
        savedPitch = player.getXRot();
        savedYawO = player.yRotO;
        savedPitchO = player.xRotO;
        pendingRestore = true;
    }

    public void afterServerMovePlayer(LocalPlayer player) {
        if (!pendingRestore || player == null) {
            pendingRestore = false;
            return;
        }
        pendingRestore = false;

        if (syncRotationManager.isEnabled() && RotationManager.getInstance().isActive()) {
            RotationManager.getInstance().request("NoRotateSet", player.getYRot(), player.getXRot(), 5,
                    RotationManager.MoveFixMode.OFF, 45.0f, 45.0f, false);
        }

        if (mode.is("SilentConfirm")) {
            player.setYRot(savedYaw);
            player.yRotO = savedYawO;
        }
        player.setXRot(savedPitch);
        player.xRotO = savedPitchO;
    }
}
