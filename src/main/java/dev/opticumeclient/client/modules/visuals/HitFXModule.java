package dev.opticumeclient.client.modules.visuals;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render2DHelper;
import dev.opticumeclient.client.render.Render3DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Hit feedback visuals & audio:
 * - Diagonal crosshair hitmarker
 * - Floating 3D->2D damage numbers above hit entities
 * - Custom hit sounds (Crit / Orb / Bell / Anvil)
 */
public class HitFXModule extends Module {
    private static HitFXModule INSTANCE;

    private static final class DamagePopup {
        final Vec3 origin;
        final String text;
        final int color;
        final long createdAtMs;

        DamagePopup(Vec3 origin, String text, int color, long createdAtMs) {
            this.origin = origin;
            this.text = text;
            this.color = color;
            this.createdAtMs = createdAtMs;
        }
    }

    private final BooleanSetting crosshairMarker = new BooleanSetting("Hitmarker", "Перекрестие попадания вокруг прицела", true);
    private final NumberSetting markerDurationMs = (NumberSetting) new NumberSetting("MarkerDuration", "Длительность хитмаркера (мс)", 240.0, 80.0, 600.0, 20.0)
            .visibleWhen(crosshairMarker::isEnabled);
    private final BooleanSetting damageNumbers3D = new BooleanSetting("DamageNumbers", "Всплывающие числа урона над врагом", true);
    private final ModeSetting hitSound = new ModeSetting("HitSound", "Звук попадания по врагу", "Crit", "Off", "Crit", "Orb", "Bell", "Anvil");
    private final NumberSetting soundPitch = (NumberSetting) new NumberSetting("SoundPitch", "Тон звука попадания", 1.0, 0.5, 2.0, 0.05)
            .visibleWhen(() -> !hitSound.is("Off"));
    private final NumberSetting soundVolume = (NumberSetting) new NumberSetting("SoundVolume", "Громкость звука попадания", 0.75, 0.1, 1.0, 0.05)
            .visibleWhen(() -> !hitSound.is("Off"));

    private final Map<Integer, Float> trackedHealth = new HashMap<>();
    private final List<DamagePopup> popups = new ArrayList<>();
    private final float[] projPoint = new float[3];
    private long lastHitMs = 0L;

    public HitFXModule() {
        super("HitFX", "Хитмаркер прицела, всплывающие цифры урона и кастомный звук удара", Category.VISUALS);
        INSTANCE = this;
        addSetting(crosshairMarker);
        addSetting(markerDurationMs);
        addSetting(damageNumbers3D);
        addSetting(hitSound);
        addSetting(soundPitch);
        addSetting(soundVolume);
    }

    public static HitFXModule getInstance() {
        return INSTANCE;
    }

    @Override
    public void onDisable() {
        trackedHealth.clear();
        popups.clear();
        lastHitMs = 0L;
    }

    public void onAttack(Entity target) {
        if (!isEnabled() || target == null) return;
        lastHitMs = System.currentTimeMillis();
        if (target instanceof LivingEntity living) {
            trackedHealth.put(living.getId(), living.getHealth() + living.getAbsorptionAmount());
        }
        playHitSound();
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            trackedHealth.clear();
            popups.clear();
            return;
        }
        long now = System.currentTimeMillis();
        if (damageNumbers3D.isEnabled() && !trackedHealth.isEmpty()) {
            Iterator<Map.Entry<Integer, Float>> it = trackedHealth.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, Float> entry = it.next();
                Entity e = mc.level.getEntity(entry.getKey());
                if (!(e instanceof LivingEntity living) || !living.isAlive()) {
                    it.remove();
                    continue;
                }
                float currHp = living.getHealth() + living.getAbsorptionAmount();
                float prevHp = entry.getValue();
                float dmg = prevHp - currHp;
                if (dmg > 0.15f && dmg < 60.0f) {
                    Vec3 pos = living.position().add((Math.random() - 0.5) * 0.35, living.getBbHeight() + 0.15, (Math.random() - 0.5) * 0.35);
                    String label = String.format("-%.1f", dmg);
                    int col = dmg >= 6.0f ? 0xFFFACC15 : 0xFFFF6B6B;
                    popups.add(new DamagePopup(pos, label, col, now));
                    if (popups.size() > 24) {
                        popups.remove(0);
                    }
                    entry.setValue(currHp);
                } else if (currHp > prevHp) {
                    entry.setValue(currHp);
                }
            }
        }
        popups.removeIf(p -> now - p.createdAtMs > 950L);
    }

    @Override
    public void onRender2D(GuiGraphicsExtractor context, float tickDelta) {
        if (!isEnabled() || mc.player == null || mc.getWindow() == null) return;
        long now = System.currentTimeMillis();

        if (crosshairMarker.isEnabled() && lastHitMs > 0L) {
            float dur = markerDurationMs.getFloatValue();
            long elapsed = now - lastHitMs;
            if (elapsed >= 0L && elapsed < dur) {
                float fade = 1.0f - (elapsed / dur);
                float cx = mc.getWindow().getGuiScaledWidth() * 0.5f;
                float cy = mc.getWindow().getGuiScaledHeight() * 0.5f;
                float inner = 3.2f + (1.0f - fade) * 2.0f;
                float outer = inner + 4.0f;
                int col = ColorUtils.withAlpha(ThemeManager.getInstance().getAccentColor(0), Math.round(fade * 240.0f));
                Render2DHelper.drawLine(context, cx - outer, cy - outer, cx - inner, cy - inner, 1.35f, col);
                Render2DHelper.drawLine(context, cx + outer, cy - outer, cx + inner, cy - inner, 1.35f, col);
                Render2DHelper.drawLine(context, cx - outer, cy + outer, cx - inner, cy + inner, 1.35f, col);
                Render2DHelper.drawLine(context, cx + outer, cy + outer, cx + inner, cy + inner, 1.35f, col);
            }
        }

        if (damageNumbers3D.isEnabled() && !popups.isEmpty()) {
            for (DamagePopup p : popups) {
                float t = Mth.clamp((now - p.createdAtMs) / 950.0f, 0.0f, 1.0f);
                if (!Render3DHelper.worldToScreen(p.origin.x, p.origin.y + t * 0.75, p.origin.z, projPoint)) continue;
                float alpha = t < 0.7f ? 1.0f : (1.0f - t) / 0.3f;
                int col = ColorUtils.withAlphaFactor(p.color, alpha);
                Render2DHelper.drawScaledText(context, p.text, projPoint[0], projPoint[1], col, 0.88f, true);
            }
        }
    }

    private void playHitSound() {
        String mode = hitSound.getMode();
        if ("Off".equalsIgnoreCase(mode)) return;
        SoundEvent ev = switch (mode) {
            case "Orb" -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case "Bell" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "Anvil" -> SoundEvents.ANVIL_LAND;
            default -> SoundEvents.PLAYER_ATTACK_CRIT;
        };
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.getSoundManager() != null) {
            try {
                client.getSoundManager().play(SimpleSoundInstance.forUI(ev, soundPitch.getFloatValue(), soundVolume.getFloatValue()));
            } catch (Throwable ignored) {
            }
        }
    }
}
