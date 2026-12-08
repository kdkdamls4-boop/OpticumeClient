package dev.opticumeclient.client.modules.movement;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Redirects horizontal momentum smoothly toward WASD movement direction (Air, Ground & Air, or GrimSafe).
 */
public class StrafeModule extends Module {
    private static StrafeModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим коррекции вектора движения", "Air", "Air", "Ground & Air", "GrimSafe");
    private final NumberSetting strength = new NumberSetting("Strength", "Сила доворота вектора скорости", 0.85, 0.10, 1.00, 0.05);
    private final BooleanSetting autoJump = new BooleanSetting("AutoJump", "Автопрыжок при движении", false);
    private final NumberSetting minSpeed = new NumberSetting("MinSpeed", "Минимальная горизонтальная скорость в воздухе", 0.22, 0.00, 0.35, 0.01);

    public StrafeModule() {
        super("Strafe", "Моментальный контроль и перенаправление скорости в воздухе и на земле", Category.MOVEMENT);
        INSTANCE = this;
        addSetting(mode);
        addSetting(strength);
        addSetting(autoJump);
        addSetting(minSpeed);
    }

    public static StrafeModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        if (mc.player.isInWater() || mc.player.isInLava() || mc.player.isFallFlying()
                || mc.player.isPassenger() || mc.player.isShiftKeyDown()) {
            return;
        }

        TargetStrafeModule ts = TargetStrafeModule.getInstance();
        if (ts != null && ts.isEnabled()) {
            return;
        }

        Vec2 move = mc.player.input != null ? mc.player.input.getMoveVector() : Vec2.ZERO;
        if (Math.abs(move.x) < 1.0E-3f && Math.abs(move.y) < 1.0E-3f) {
            return;
        }

        if (autoJump.isEnabled() && mc.player.onGround()) {
            mc.player.jumpFromGround();
        }

        if (mode.is("Air") && mc.player.onGround()) {
            return;
        }

        float baseYaw = RotationManager.getInstance().shouldCorrectMove()
                ? RotationManager.getInstance().getServerYaw()
                : mc.player.getYRot();

        double angleRad = computeInputYawRadians(baseYaw, move.y, move.x);
        double dirX = -Math.sin(angleRad);
        double dirZ = Math.cos(angleRad);

        Vec3 vel = mc.player.getDeltaMovement();
        double currentSpeed = Math.hypot(vel.x, vel.z);
        double floorSpeed = mode.is("GrimSafe") ? 0.0 : minSpeed.getValue();
        double targetSpeed = Math.max(currentSpeed, floorSpeed);

        double blend = mode.is("GrimSafe") ? Math.min(0.45, strength.getValue()) : strength.getValue();
        double desiredX = dirX * targetSpeed;
        double desiredZ = dirZ * targetSpeed;

        double newX = Mth.lerp(blend, vel.x, desiredX);
        double newZ = Mth.lerp(blend, vel.z, desiredZ);
        mc.player.setDeltaMovement(newX, vel.y, newZ);
    }

    private static double computeInputYawRadians(float baseYaw, float forward, float strafe) {
        float yaw = baseYaw;
        if (forward < 0.0f) yaw += 180.0f;
        float mul = forward < 0.0f ? -0.5f : (forward > 0.0f ? 0.5f : 1.0f);
        if (strafe > 0.0f) yaw -= 90.0f * mul;
        if (strafe < 0.0f) yaw += 90.0f * mul;
        return Math.toRadians(yaw);
    }
}
