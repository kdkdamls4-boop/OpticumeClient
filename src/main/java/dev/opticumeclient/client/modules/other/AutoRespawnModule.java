package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.gps.GpsManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.util.Mth;

/**
 * Automatically respawns when DeathScreen opens after configurable delay,
 * optionally logging death coordinates and updating GPS waypoint.
 */
public class AutoRespawnModule extends Module {
    private static AutoRespawnModule INSTANCE;

    private final NumberSetting delayMs = new NumberSetting("DelayMs", "Задержка перед автовозрождением (мс)", 0.0, 0.0, 2000.0, 50.0);
    private final BooleanSetting chatDeathCoords = new BooleanSetting("DeathCoords", "Писать координаты смерти в чат", true);
    private final BooleanSetting autoGpsDeath = new BooleanSetting("AutoGPS", "Автоматически ставить GPS-метку на место смерти", false);

    private long deathDetectedAtMs = 0L;
    private boolean handledCurrentDeath = false;

    public AutoRespawnModule() {
        super("AutoRespawn", "Мгновенное автоматическое возрождение после смерти с сохранением координат", Category.OTHER);
        INSTANCE = this;
        addSetting(delayMs);
        addSetting(chatDeathCoords);
        addSetting(autoGpsDeath);
    }

    public static AutoRespawnModule getInstance() {
        return INSTANCE;
    }

    @Override
    public void onDisable() {
        deathDetectedAtMs = 0L;
        handledCurrentDeath = false;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            deathDetectedAtMs = 0L;
            handledCurrentDeath = false;
            return;
        }

        boolean dead = (mc.gui != null && mc.gui.screen() instanceof DeathScreen) || mc.player.isDeadOrDying();
        if (!dead) {
            deathDetectedAtMs = 0L;
            handledCurrentDeath = false;
            return;
        }

        if (handledCurrentDeath) return;

        long now = System.currentTimeMillis();
        if (deathDetectedAtMs == 0L) {
            deathDetectedAtMs = now;
        }
        if (now - deathDetectedAtMs < delayMs.getIntValue()) {
            return;
        }

        int dx = Mth.floor(mc.player.getX());
        int dy = Mth.floor(mc.player.getY());
        int dz = Mth.floor(mc.player.getZ());

        if (chatDeathCoords.isEnabled()) {
            ChatUtils.sendClientMessage("Координаты смерти: X=" + dx + " Y=" + dy + " Z=" + dz);
        }
        if (autoGpsDeath.isEnabled()) {
            GpsManager.getInstance().setGpsName("Death");
            GpsManager.getInstance().setGpsPosition(new org.joml.Vector3i(dx, dy, dz));
        }

        handledCurrentDeath = true;
        mc.player.respawn();
        if (mc.gui != null && mc.gui.screen() instanceof DeathScreen) {
            mc.gui.setScreen(null);
        }
    }
}
