package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;

/**
 * Combined FastUse suite:
 * - FastConsume (Instant / Fast / Grim eat & drink acceleration)
 * - FastExp (zero right-click delay for Experience Bottles)
 * - FastPlace (configurable right-click placement delay reduction)
 * - FastBreak (zero block-break cooldown and optional mining speed boost)
 */
public class FastUseModule extends Module {
    private static FastUseModule INSTANCE;

    private final BooleanSetting fastUse = new BooleanSetting("FastConsume", "Ускоренное поедание еды и питьё зелий", true);
    private final ModeSetting consumeMode = (ModeSetting) new ModeSetting("ConsumeMode", "Режим ускорения использования", "Fast", "Instant", "Fast", "Grim")
            .visibleWhen(fastUse::isEnabled);
    private final NumberSetting consumeStartTick = (NumberSetting) new NumberSetting("ConsumeTicks", "Тик срабатывания ускорения еды", 12.0, 1.0, 25.0, 1.0)
            .visibleWhen(fastUse::isEnabled);

    private final BooleanSetting fastExp = new BooleanSetting("FastExp", "Мгновенный бросок пузырьков опыта без задержки", true);

    private final BooleanSetting fastPlace = new BooleanSetting("FastPlace", "Ускоренная установка блоков", true);
    private final NumberSetting placeDelay = (NumberSetting) new NumberSetting("PlaceDelay", "Задержка установки блоков (тики)", 0.0, 0.0, 3.0, 1.0)
            .visibleWhen(fastPlace::isEnabled);

    private final BooleanSetting fastBreak = new BooleanSetting("FastBreak", "Снятие задержки и ускорение ломания блоков", true);
    private final NumberSetting breakDelay = (NumberSetting) new NumberSetting("BreakDelay", "Задержка между блоками (тики)", 0.0, 0.0, 4.0, 1.0)
            .visibleWhen(fastBreak::isEnabled);
    private final NumberSetting breakSpeed = (NumberSetting) new NumberSetting("BreakSpeed", "Множитель скорости разрушения блока", 1.15, 1.0, 1.8, 0.05)
            .visibleWhen(fastBreak::isEnabled);

    public FastUseModule() {
        super("FastUse", "Ускорение еды, опыта (FastExp), установки (FastPlace) и ломания (FastBreak)", Category.OTHER);
        INSTANCE = this;
        addSetting(fastUse);
        addSetting(consumeMode);
        addSetting(consumeStartTick);
        addSetting(fastExp);
        addSetting(fastPlace);
        addSetting(placeDelay);
        addSetting(fastBreak);
        addSetting(breakDelay);
        addSetting(breakSpeed);
    }

    public static FastUseModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return fastUse.isEnabled() ? consumeMode.getMode() : "Blocks";
    }

    public boolean shouldRemoveRightClickDelay() {
        if (!isEnabled() || mc.player == null) return false;
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        if (fastExp.isEnabled() && (main.is(Items.EXPERIENCE_BOTTLE) || off.is(Items.EXPERIENCE_BOTTLE))) {
            return true;
        }
        return fastPlace.isEnabled() && (main.getItem() instanceof BlockItem || off.getItem() instanceof BlockItem);
    }

    public int getRightClickDelayLimit() {
        if (!isEnabled() || mc.player == null) return 4;
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        if (fastExp.isEnabled() && (main.is(Items.EXPERIENCE_BOTTLE) || off.is(Items.EXPERIENCE_BOTTLE))) {
            return 0;
        }
        if (fastPlace.isEnabled() && (main.getItem() instanceof BlockItem || off.getItem() instanceof BlockItem)) {
            return placeDelay.getIntValue();
        }
        return 4;
    }

    public boolean isFastBreakEnabled() {
        return isEnabled() && fastBreak.isEnabled();
    }

    public int getBreakDelayLimit() {
        return breakDelay.getIntValue();
    }

    public float getBreakSpeedMultiplier() {
        return isFastBreakEnabled() ? breakSpeed.getFloatValue() : 1.0f;
    }

    @Override
    public void onTick() {
        if (!isEnabled() || !fastUse.isEnabled() || mc.player == null || mc.player.connection == null) return;
        if (!mc.player.isUsingItem()) return;

        ItemStack active = mc.player.getUseItem();
        ItemUseAnimation anim = active.getUseAnimation();
        if (anim != ItemUseAnimation.EAT && anim != ItemUseAnimation.DRINK) {
            return;
        }

        int usedTicks = mc.player.getTicksUsingItem();
        int triggerTick = consumeStartTick.getIntValue();

        int packets = switch (consumeMode.getMode()) {
            case "Instant" -> (usedTicks >= 1 ? 16 : 0);
            case "Fast" -> (usedTicks >= triggerTick ? 4 : 0);
            case "Grim" -> (usedTicks >= Math.max(8, triggerTick) && usedTicks % 2 == 0 ? 1 : 0);
            default -> 0;
        };

        if (packets <= 0) return;
        float[] rot = resolvePacketRotation(mc.player.getYRot(), mc.player.getXRot());
        float yaw = rot[0];
        float pitch = rot[1];
        boolean ground = mc.player.onGround();
        boolean hCol = mc.player.horizontalCollision;

        for (int i = 0; i < packets; i++) {
            mc.player.connection.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, ground, hCol));
        }
    }

    public static float[] resolvePacketRotation(float clientYaw, float clientPitch) {
        RotationManager rm = RotationManager.getInstance();
        if (rm != null && rm.isActive()) {
            return new float[]{rm.getServerYaw(), rm.getServerPitch()};
        }
        return new float[]{clientYaw, clientPitch};
    }
}
