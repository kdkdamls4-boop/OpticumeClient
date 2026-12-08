package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.SoundUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Customizes Totem of Undying pop feedback:
 * - Scales or hides the fullscreen 3D totem activation spin
 * - Adds golden/themed flash vignette, HUD alert, and pitch-adjusted sound chime
 */
public class TotemEffectModule extends Module {
    private static TotemEffectModule INSTANCE;

    private final BooleanSetting cancelVanillaTotem = new BooleanSetting("HideVanillaSpin", "Полностью скрыть анимацию тотема на экране", false);
    private final NumberSetting overlayScale = (NumberSetting) new NumberSetting("TotemScale", "Размер иконки анимации тотема", 0.65, 0.20, 1.20, 0.05)
            .visibleWhen(() -> !cancelVanillaTotem.isEnabled());
    private final BooleanSetting screenFlash = new BooleanSetting("ScreenFlash", "Золотая вспышка экрана при срабатывании тотема", true);
    private final NumberSetting flashAlpha = (NumberSetting) new NumberSetting("FlashAlpha", "Яркость вспышки тотема", 0.35, 0.05, 0.80, 0.05)
            .visibleWhen(screenFlash::isEnabled);
    private final NumberSetting soundPitch = new NumberSetting("SoundPitch", "Тон доп. звука срабатывания тотема", 1.15, 0.50, 2.00, 0.05);
    private final BooleanSetting showAlert = new BooleanSetting("HudAlert", "Уведомление в HUD о срабатывании тотема", true);

    private long lastSelfPopMs = 0L;

    public TotemEffectModule() {
        super("TotemEffect", "Настройка анимации тотема: масштаб, вспышка экрана и HUD-оповещение", Category.VISUALS);
        INSTANCE = this;
        addSetting(cancelVanillaTotem);
        addSetting(overlayScale);
        addSetting(screenFlash);
        addSetting(flashAlpha);
        addSetting(soundPitch);
        addSetting(showAlert);
    }

    public static TotemEffectModule getInstance() {
        return INSTANCE;
    }

    public boolean shouldCancelVanillaTotem() {
        return isEnabled() && cancelVanillaTotem.isEnabled();
    }

    public float getOverlayScale() {
        return isEnabled() ? overlayScale.getFloatValue() : 1.0f;
    }

    public void onTotemPop(Entity entity) {
        if (!isEnabled() || mc.player == null || entity != mc.player) return;
        lastSelfPopMs = System.currentTimeMillis();
        if (showAlert.isEnabled()) {
            HudAlertBus.getInstance().addCustomAlert("Totem Popped!", "Сработал Тотем Бессмертия", false);
        }
        SoundUtil.playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.55f, soundPitch.getFloatValue());
    }

    public float getSoundPitch() {
        return soundPitch.getFloatValue();
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || !screenFlash.isEnabled() || mc.player == null || mc.getWindow() == null) return;
        long elapsed = System.currentTimeMillis() - lastSelfPopMs;
        if (lastSelfPopMs <= 0L || elapsed < 0L || elapsed >= 650L) return;

        float t = elapsed / 650.0f;
        float alpha = (1.0f - t) * (1.0f - t) * flashAlpha.getFloatValue();
        int a = Mth.clamp(Math.round(alpha * 255.0f), 0, 220);
        if (a <= 2) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int col = ColorUtils.interpolateColor(0xFFFACC15, ThemeManager.getInstance().getAccentColor(0), 0.25f);
        Render2DHelper.drawRect(context, 0.0f, 0.0f, sw, sh, ColorUtils.withAlpha(col, a));
    }
}
