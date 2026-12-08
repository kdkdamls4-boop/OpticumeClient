package dev.opticumeclient.client.modules.movement;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.combat.LegitAuraModule;
import dev.opticumeclient.client.modules.combat.OpticumeAuraModule;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Render3DHelper;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Automated circular strafing around the active combat target with wall/void reversal and 3D ring overlay.
 */
public class TargetStrafeModule extends Module {
    private static TargetStrafeModule INSTANCE;

    private final NumberSetting radius = new NumberSetting("Radius", "Радиус орбиты вокруг цели", 2.2, 0.8, 4.5, 0.1);
    private final NumberSetting speed = new NumberSetting("Speed", "Горизонтальная скорость стрейфа", 0.28, 0.15, 0.50, 0.01);
    private final BooleanSetting autoJump = new BooleanSetting("AutoJump", "Автоматический прыжок на земле при стрейфе", true);
    private final BooleanSetting onlySpace = new BooleanSetting("OnlySpace", "Стрейфить только при зажатом пробеле", false);
    private final ModeSetting directionMode = new ModeSetting("Direction", "Направление вращения вокруг цели", "Auto", "Auto", "Left", "Right");
    private final BooleanSetting reverseOnWall = new BooleanSetting("ReverseOnWall", "Менять сторону при столкновении со стеной", true);
    private final BooleanSetting voidCheck = new BooleanSetting("VoidCheck", "Менять сторону перед обрывом в пустоту", true);
    private final BooleanSetting renderCircle = new BooleanSetting("RenderCircle", "Показывать круг орбиты в 3D", true);

    private int dirSign = 1;
    private int flipCooldown = 0;

    public TargetStrafeModule() {
        super("TargetStrafe", "Автоматический круговой стрейф вокруг активной цели ауры", Category.MOVEMENT);
        INSTANCE = this;
        addSetting(radius);
        addSetting(speed);
        addSetting(autoJump);
        addSetting(onlySpace);
        addSetting(directionMode);
        addSetting(reverseOnWall);
        addSetting(voidCheck);
        addSetting(renderCircle);
    }

    public static TargetStrafeModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return String.format("%.1fm", radius.getValue());
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) return;
        if (mc.player.isInWater() || mc.player.isInLava() || mc.player.isFallFlying() || mc.player.isShiftKeyDown()) {
            return;
        }
        if (onlySpace.isEnabled() && (mc.options == null || !mc.options.keyJump.isDown())) {
            return;
        }

        LivingEntity target = resolveTarget();
        if (target == null) return;

        if (flipCooldown > 0) {
            flipCooldown--;
        }

        if (directionMode.is("Left")) {
            dirSign = -1;
        } else if (directionMode.is("Right")) {
            dirSign = 1;
        } else if (flipCooldown <= 0) {
            if (reverseOnWall.isEnabled() && mc.player.horizontalCollision) {
                dirSign = -dirSign;
                flipCooldown = 8;
            } else if (mc.player.input != null) {
                float sx = mc.player.input.getMoveVector().x;
                if (sx > 0.1f) dirSign = 1;
                else if (sx < -0.1f) dirSign = -1;
            }
        }

        double dx = mc.player.getX() - target.getX();
        double dz = mc.player.getZ() - target.getZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 1.0E-4) {
            dx = 0.0;
            dz = 1.0;
            dist = 1.0;
        }

        double nx = dx / dist;
        double nz = dz / dist;
        double tx = -nz * dirSign;
        double tz = nx * dirSign;

        double targetRadius = radius.getValue();
        double radialBias = Mth.clamp((dist - targetRadius) * 0.65, -0.65, 0.65);

        double moveX = tx - nx * radialBias;
        double moveZ = tz - nz * radialBias;
        double norm = Math.hypot(moveX, moveZ);
        if (norm < 1.0E-4) return;
        moveX /= norm;
        moveZ /= norm;

        if (voidCheck.isEnabled() && isVoidAhead(mc.player.getX() + moveX * 0.9, mc.player.getY(), mc.player.getZ() + moveZ * 0.9)) {
            if (flipCooldown <= 0 && directionMode.is("Auto")) {
                dirSign = -dirSign;
                flipCooldown = 10;
            }
            return;
        }

        double spd = speed.getValue();
        Vec3 vel = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(moveX * spd, vel.y, moveZ * spd);

        if (autoJump.isEnabled() && mc.player.onGround()) {
            mc.player.jumpFromGround();
        }
    }

    public void renderWorld(TargetEspFrame frame) {
        if (!isEnabled() || !renderCircle.isEnabled() || mc.player == null || mc.level == null) return;
        LivingEntity target = resolveTarget();
        if (target == null) return;

        Vec3 pos = Render3DHelper.getLerpedPos(target, frame.partialTicks());
        int color = ColorUtils.withAlpha(ThemeManager.getInstance().getAccentColor(0), 210);
        Render3DHelper.drawTargetRing(pos, radius.getValue(), color, (System.currentTimeMillis() % 3600L) * 0.1f);
    }

    private boolean isVoidAhead(double px, double py, double pz) {
        if (mc.level == null) return false;
        int minY = Math.max(mc.level.getMinY(), (int) Math.floor(py) - 5);
        int bx = Mth.floor(px);
        int bz = Mth.floor(pz);
        for (int y = Mth.floor(py); y >= minY; y--) {
            BlockPos bp = new BlockPos(bx, y, bz);
            if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) {
                return false;
            }
        }
        return true;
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
        return null;
    }
}
