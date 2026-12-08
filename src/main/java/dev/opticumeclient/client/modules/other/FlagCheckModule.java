package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.ChatUtils;
import dev.opticumeclient.client.util.SoundUtil;
import net.minecraft.sounds.SoundEvents;

/**
 * Monitors unexpected server setback / rubberband packets (ClientboundPlayerPositionPacket)
 * after world-join grace period and alerts + notifies AutoDisable.
 */
public class FlagCheckModule extends Module {
    private static FlagCheckModule INSTANCE;

    private final BooleanSetting notifyToast = new BooleanSetting("Toast", "Уведомление в HUD о флаге античита", true);
    private final BooleanSetting notifyChat = new BooleanSetting("Chat", "Сообщение в чат о каждом флаге", false);
    private final BooleanSetting soundAlert = new BooleanSetting("Sound", "Звуковой сигнал при флаге", false);
    private final NumberSetting graceTicks = new NumberSetting("GraceTicks", "Игнор тиков после входа/телепорта", 40.0, 10.0, 100.0, 5.0);

    private int flagCount = 0;
    private volatile long worldResetAtMs = System.currentTimeMillis();

    public FlagCheckModule() {
        super("FlagCheck", "Счётчик и уведомления о флагах (откатах позиции от античита)", Category.OTHER);
        INSTANCE = this;
        addSetting(notifyToast);
        addSetting(notifyChat);
        addSetting(soundAlert);
        addSetting(graceTicks);
    }

    public static FlagCheckModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return String.valueOf(flagCount);
    }

    @Override
    public void onDisable() {
        flagCount = 0;
    }

    public void onWorldReset() {
        worldResetAtMs = System.currentTimeMillis();
    }

    public boolean isWithinGracePeriod(long nowMs) {
        return nowMs - worldResetAtMs < graceTicks.getIntValue() * 50L;
    }

    public void setWorldResetAtMsForTest(long ts) {
        this.worldResetAtMs = ts;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            worldResetAtMs = System.currentTimeMillis();
        }
    }

    public void onSetbackPacket(double serverX, double serverY, double serverZ) {
        if (mc.player == null || mc.level == null) return;
        if (isWithinGracePeriod(System.currentTimeMillis())) {
            return;
        }
        double dist = mc.player.position().distanceTo(new net.minecraft.world.phys.Vec3(serverX, serverY, serverZ));
        if (dist > 32.0) {
            // Large teleports (e.g. /spawn, /home, /warp) are normal warps, not movement setbacks
            return;
        }

        if (isEnabled()) {
            flagCount++;
            if (notifyToast.isEnabled()) {
                HudAlertBus.getInstance().addCustomAlert("Flag #" + flagCount, String.format("Setback (%.2fb)", dist), false);
            }
            if (notifyChat.isEnabled()) {
                ChatUtils.sendError("Флаг #" + flagCount + " (" + String.format("%.2f", dist) + "m)");
            }
            if (soundAlert.isEnabled()) {
                SoundUtil.playUiSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.55f);
            }
        }
        AutoDisableModule.onFlag();
    }

    public int getFlagCount() {
        return flagCount;
    }
}
