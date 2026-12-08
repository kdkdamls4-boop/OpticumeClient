package dev.opticumeclient.client.modules.combat;

import dev.opticumeclient.client.friend.FriendManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Tick-balance manipulation: slows timer slightly outside combat to bank ticks,
 * then bursts forward when a target enters optimal strike distance.
 */
public class TickBaseModule extends Module {
    private static TickBaseModule INSTANCE;

    private final NumberSetting maxTicks = new NumberSetting("MaxTicks", "Максимум накопленных тиков баланса", 8.0, 2.0, 20.0, 1.0);
    private final NumberSetting boostSpeed = new NumberSetting("BoostSpeed", "Ускорение при разрядке баланса", 2.0, 1.2, 4.0, 0.1);
    private final NumberSetting chargeFactor = new NumberSetting("ChargeFactor", "Скорость таймера при зарядке", 0.4, 0.1, 0.8, 0.05);
    private final NumberSetting minRange = new NumberSetting("MinRange", "Минимальная дистанция разрядки", 3.1, 1.5, 5.0, 0.1);
    private final NumberSetting maxRange = new NumberSetting("MaxRange", "Максимальная дистанция разрядки", 4.8, 2.5, 7.0, 0.1);
    private final BooleanSetting onlyAuraTarget = new BooleanSetting("OnlyAuraTarget", "Заряжать и разряжать только по цели ауры", true);

    private float storedTicks = 0.0f;
    private float currentTimerMultiplier = 1.0f;

    public TickBaseModule() {
        super("TickBase", "Накопление баланса тиков с мгновенным ускорением входа в дистанцию удара", Category.COMBAT);
        INSTANCE = this;
        addSetting(maxTicks);
        addSetting(boostSpeed);
        addSetting(chargeFactor);
        addSetting(minRange);
        addSetting(maxRange);
        addSetting(onlyAuraTarget);
    }

    public static TickBaseModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return String.format("%.1ft", storedTicks);
    }

    @Override
    public void onDisable() {
        storedTicks = 0.0f;
        currentTimerMultiplier = 1.0f;
    }

    /**
     * Called from DeltaTrackerTimerMixin inside advanceGameTime(long).
     * Returns scaled deltaTicks without breaking vanilla pause/freeze states.
     */
    public float adjustDeltaTicks(float baseDeltaTicks) {
        if (mc.player == null || mc.level == null) {
            storedTicks = 0.0f;
            currentTimerMultiplier = 1.0f;
            return baseDeltaTicks;
        }
        if (!isEnabled() || baseDeltaTicks <= 0.0f) {
            currentTimerMultiplier = 1.0f;
            return baseDeltaTicks;
        }

        LivingEntity target = resolveTarget();
        if (target == null) {
            currentTimerMultiplier = 1.0f;
            storedTicks = Math.max(0.0f, storedTicks - baseDeltaTicks * 0.1f);
            return baseDeltaTicks;
        }

        double dist = OpticumeAuraModule.getDistanceToBox(mc.player.getEyePosition(), target.getBoundingBox());
        double minR = Math.min(minRange.getValue(), maxRange.getValue());
        double maxR = Math.max(minRange.getValue(), maxRange.getValue());

        if (dist >= minR && dist <= maxR && storedTicks >= 0.8f) {
            float boost = boostSpeed.getFloatValue();
            float out = baseDeltaTicks * boost;
            float spent = Math.max(0.0f, out - baseDeltaTicks);
            storedTicks = Math.max(0.0f, storedTicks - spent);
            currentTimerMultiplier = boost;
            return out;
        }

        if (dist > maxR && dist <= maxR + 4.5 && storedTicks < maxTicks.getFloatValue() && isMoving()) {
            float factor = chargeFactor.getFloatValue();
            float out = baseDeltaTicks * factor;
            storedTicks = Math.min(maxTicks.getFloatValue(), storedTicks + (baseDeltaTicks - out));
            currentTimerMultiplier = factor;
            return out;
        }

        currentTimerMultiplier = 1.0f;
        return baseDeltaTicks;
    }

    public float getStoredTicks() {
        return storedTicks;
    }

    public float getCurrentTimerMultiplier() {
        return currentTimerMultiplier;
    }

    private boolean isMoving() {
        if (mc.player == null || mc.player.input == null) return false;
        return Math.abs(mc.player.input.getMoveVector().x) > 0.05f
                || Math.abs(mc.player.input.getMoveVector().y) > 0.05f;
    }

    private LivingEntity resolveTarget() {
        OpticumeAuraModule aura = OpticumeAuraModule.getInstance();
        if (aura != null && aura.isEnabled() && aura.getTarget() != null && aura.getTarget().isAlive()) {
            return aura.getTarget();
        }
        LegitAuraModule legit = LegitAuraModule.getInstance();
        if (legit != null && legit.isEnabled() && legit.getTarget() != null && legit.getTarget().isAlive()) {
            return legit.getTarget();
        }
        if (onlyAuraTarget.isEnabled() || mc.player == null || mc.level == null) {
            return null;
        }

        Vec3 eyes = mc.player.getEyePosition();
        LivingEntity best = null;
        double bestDist = maxRange.getValue() + 5.0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Player p) || p == mc.player || !p.isAlive()) continue;
            if (FriendManager.getInstance().isFriend(p) || AntiBotModule.isBot(p)) continue;
            double d = OpticumeAuraModule.getDistanceToBox(eyes, p.getBoundingBox());
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }
}
