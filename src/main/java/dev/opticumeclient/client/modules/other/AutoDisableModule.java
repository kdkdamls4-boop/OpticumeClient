package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.List;

/**
 * Automatically disables selected modules upon anticheat flags, player death,
 * world change, spectator mode, or nearby staff alerts.
 */
public class AutoDisableModule extends Module {
    private static AutoDisableModule INSTANCE;

    private static final String TR_FLAG = "Flag";
    private static final String TR_DEATH = "Death";
    private static final String TR_WORLD = "WorldChange";
    private static final String TR_SPEC = "Spectator";
    private static final String TR_STAFF = "StaffAlert";

    private static final String[] MANAGEABLE_MODULES = {
            "OpticumeAura", "Speed", "Scaffold", "TargetStrafe", "Strafe",
            "Blink", "FakeLag", "TickBase", "Criticals", "Jesus", "Spider"
    };

    private final MultiBoxSetting triggers = new MultiBoxSetting(
            "Triggers",
            "События авто-отключения модулей",
            new String[]{TR_FLAG, TR_DEATH, TR_WORLD, TR_SPEC, TR_STAFF},
            TR_FLAG, TR_DEATH, TR_WORLD
    );
    private final MultiBoxSetting targetModules = new MultiBoxSetting(
            "Modules",
            "Какие модули отключать автоматически",
            MANAGEABLE_MODULES,
            "Speed", "Scaffold", "TargetStrafe", "Blink", "TickBase"
    );
    private final BooleanSetting notify = new BooleanSetting("Notify", "Показывать уведомление при срабатывании", true);

    private boolean wasDead = false;
    private GameType lastGameType = null;

    public AutoDisableModule() {
        super("AutoDisable", "Автоматическое отключение опасных модулей при флаге, смерти или входе в спектатор", Category.OTHER);
        INSTANCE = this;
        addSetting(triggers);
        addSetting(targetModules);
        addSetting(notify);
    }

    public static AutoDisableModule getInstance() {
        return INSTANCE;
    }

    public static void onFlag() {
        trigger(TR_FLAG, "Anticheat Flag");
    }

    public static void onDeath() {
        trigger(TR_DEATH, "Player Death");
    }

    public static void onWorldChange() {
        trigger(TR_WORLD, "World Change");
    }

    public static void onSpectator() {
        trigger(TR_SPEC, "Spectator Mode");
    }

    public static void onStaffAlert() {
        trigger(TR_STAFF, "Staff Nearby");
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            wasDead = false;
            lastGameType = null;
            return;
        }
        boolean dead = mc.player.isDeadOrDying();
        if (dead && !wasDead) {
            onDeath();
        }
        wasDead = dead;

        if (mc.gameMode != null) {
            GameType gt = mc.gameMode.getPlayerMode();
            if (gt == GameType.SPECTATOR && lastGameType != GameType.SPECTATOR) {
                onSpectator();
            }
            lastGameType = gt;
        }
    }

    private static void trigger(String triggerKey, String reasonLabel) {
        AutoDisableModule mod = INSTANCE;
        if (mod == null || !mod.isEnabled() || !mod.triggers.isEnabled(triggerKey)) {
            return;
        }
        List<String> disabled = new ArrayList<>();
        for (Module m : ModuleManager.getInstance().getModules()) {
            if (m.isEnabled() && mod.targetModules.isEnabled(m.getName())) {
                m.setEnabled(false);
                disabled.add(m.getName());
            }
        }
        if (!disabled.isEmpty() && mod.notify.isEnabled()) {
            HudAlertBus.getInstance().addCustomAlert("AutoDisable (" + reasonLabel + ")",
                    String.join(", ", disabled), false);
        }
    }
}
