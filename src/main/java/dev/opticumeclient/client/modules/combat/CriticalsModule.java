package dev.opticumeclient.client.modules.combat;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Triggers critical hits from standing ground using Packet, Grim, MiniJump, or Jump modes.
 */
public class CriticalsModule extends Module {
    private static CriticalsModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим активации критического удара", "Grim", "Packet", "Grim", "MiniJump", "Jump");
    private final BooleanSetting onlyWeapon = new BooleanSetting("OnlyWeapon", "Только при ударе оружием", true);
    private final BooleanSetting checkCooldown = new BooleanSetting("CheckCooldown", "Проверять восстановление удара (>= 85%)", true);
    private final NumberSetting delayMs = new NumberSetting("DelayMs", "Минимальная задержка между критами (мс)", 150.0, 0.0, 500.0, 10.0);

    private long lastCritMs = 0L;

    public CriticalsModule() {
        super("Criticals", "Автоматические критические удары с места", Category.COMBAT);
        INSTANCE = this;
        addSetting(mode);
        addSetting(onlyWeapon);
        addSetting(checkCooldown);
        addSetting(delayMs);
    }

    public static CriticalsModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    public void onPreAttack(Player player, Entity target) {
        if (!isEnabled() || player == null || mc.player != player || mc.level == null) return;
        if (!(target instanceof LivingEntity) || !target.isAlive()) return;
        if (player.isPassenger() || player.isInWater() || player.isInLava() || player.onClimbable()) return;
        if (!player.onGround()) return;
        if (mc.level.getBlockState(player.blockPosition()).is(Blocks.COBWEB)) return;

        if (checkCooldown.isEnabled() && player.getAttackStrengthScale(0.5f) < 0.85f) {
            return;
        }
        if (onlyWeapon.isEnabled() && !isWeapon(player.getMainHandItem())) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastCritMs < delayMs.getIntValue()) {
            return;
        }
        lastCritMs = now;

        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();

        switch (mode.getMode()) {
            case "Packet" -> {
                if (mc.player.connection != null) {
                    mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, false));
                    mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, false));
                }
            }
            case "Grim" -> {
                if (mc.player.connection != null) {
                    mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + 0.001, z, false, false));
                    mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + 1.0E-4, z, false, false));
                }
                player.fallDistance = Math.max(player.fallDistance, 0.01f);
            }
            case "MiniJump" -> {
                Vec3 vel = player.getDeltaMovement();
                player.setDeltaMovement(vel.x, 0.16, vel.z);
                player.setOnGround(false);
            }
            case "Jump" -> player.jumpFromGround();
        }
    }

    private static boolean isWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.has(DataComponents.WEAPON);
    }
}
