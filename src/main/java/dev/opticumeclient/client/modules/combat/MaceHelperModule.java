package dev.opticumeclient.client.modules.combat;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.friend.FriendManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.InventoryUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Mace PvP combat helper:
 * - MaceAura: auto-swaps to Mace while falling above minFallDistance, aims silently, smashes target, restores slot.
 * - BreachSwap: swaps to Mace right when attacking/falling in range to trigger Breach armor penetration.
 * - MaceKill: sends stepped/instant virtual fall packets above the player right before attacking with a Mace.
 * - WindCharge Combo: auto-throws Wind Charge down when grounded near target to launch into Mace smash.
 */
public class MaceHelperModule extends Module {
    private static MaceHelperModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим работы с булавой", "MaceAura", "MaceAura", "BreachSwap", "MaceKill");
    private final NumberSetting range = new NumberSetting("Range", "Дистанция удара булавой", 3.6, 2.5, 5.5, 0.1);
    private final NumberSetting minFall = new NumberSetting("MinFall", "Минимальная высота падения для смэша", 1.6, 0.5, 8.0, 0.1);
    private final NumberSetting maceKillFallHeight = (NumberSetting) new NumberSetting("FallHeight", "Виртуальная высота падения для MaceKill (блоки)", 12.0, 4.0, 35.0, 1.0)
            .visibleWhen(() -> mode.is("MaceKill"));
    private final ModeSetting maceKillStyle = (ModeSetting) new ModeSetting("PacketStyle", "Стиль отправки пакетов падения MaceKill", "Stepped", "Stepped", "Instant")
            .visibleWhen(() -> mode.is("MaceKill"));
    private final BooleanSetting windChargeCombo = new BooleanSetting("WindCombo", "Авто-бросок заряда ветра под себя для подброса", false);
    private final BooleanSetting silentRotate = new BooleanSetting("SilentRotate", "Скрытый поворот при ударе/подбросе", true);
    private final BooleanSetting swapBack = new BooleanSetting("SwapBack", "Возвращать предыдущий слот после удара", true);
    private final BooleanSetting playersOnly = new BooleanSetting("PlayersOnly", "Атаковать только игроков", true);

    private int cooldownTicks = 0;
    private int windCooldownTicks = 0;
    private boolean inAutoAttack = false;
    private boolean pendingWindCombo = false;
    private int pendingWindSlot = -1;
    private LivingEntity pendingSmashTarget = null;
    private int pendingMaceSlot = -1;
    private float[] pendingAimRot = null;

    public MaceHelperModule() {
        super("MaceHelper", "Помощник боя с булавой: MaceAura, BreachSwap, MaceKill и WindCharge-комбо", Category.COMBAT);
        INSTANCE = this;
        minFall.visibleWhen(() -> !mode.is("MaceKill"));
        addSetting(mode);
        addSetting(range);
        addSetting(minFall);
        addSetting(maceKillFallHeight);
        addSetting(maceKillStyle);
        addSetting(windChargeCombo);
        addSetting(silentRotate);
        addSetting(swapBack);
        addSetting(playersOnly);
    }

    public static MaceHelperModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    @Override
    public void onDisable() {
        cooldownTicks = 0;
        windCooldownTicks = 0;
        pendingWindCombo = false;
        pendingWindSlot = -1;
        pendingSmashTarget = null;
        pendingMaceSlot = -1;
        pendingAimRot = null;
    }

    @Override
    public void onPreTick() {
        pendingWindCombo = false;
        pendingWindSlot = -1;
        pendingSmashTarget = null;
        pendingMaceSlot = -1;
        pendingAimRot = null;

        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (cooldownTicks > 0) cooldownTicks--;
        if (windCooldownTicks > 0) windCooldownTicks--;

        int maceSlot = InventoryUtil.searchStack(s -> s.is(Items.MACE), 0, 9);
        if (maceSlot == -1) return;

        LivingEntity target = findTarget();
        if (target == null) return;

        // Optional Wind Charge launch when grounded near target
        if (windChargeCombo.isEnabled() && windCooldownTicks <= 0 && mc.player.onGround()) {
            int windSlot = InventoryUtil.searchStack(s -> s.is(Items.WIND_CHARGE), 0, 9);
            if (windSlot != -1 && !mc.player.getCooldowns().isOnCooldown(mc.player.getInventory().getItem(windSlot))) {
                pendingWindCombo = true;
                pendingWindSlot = windSlot;
                if (silentRotate.isEnabled()) {
                    float[] rot = new float[]{mc.player.getYRot(), 89.0f};
                    pendingAimRot = rot;
                    RotationManager rm = RotationManager.getInstance();
                    rm.setActiveStyleLabel("WindCombo");
                    rm.request("MaceHelper", rot[0], rot[1], 85,
                            RotationManager.MoveFixMode.FREE, 180.0f, 180.0f, true);
                }
                return;
            }
        }

        if (cooldownTicks > 0) return;

        boolean canSmash = !mc.player.onGround() && mc.player.fallDistance >= minFall.getValue();
        if (mode.is("MaceAura") && !canSmash) return;
        if ((mode.is("BreachSwap") || mode.is("MaceKill")) && mc.player.getAttackStrengthScale(0.0f) < 0.9f) return;

        double dist = OpticumeAuraModule.getDistanceToBox(mc.player.getEyePosition(), target.getBoundingBox());
        if (dist > range.getValue()) return;

        pendingSmashTarget = target;
        pendingMaceSlot = maceSlot;
        if (silentRotate.isEnabled()) {
            Vec3 aim = target.position().add(0, target.getBbHeight() * 0.65, 0);
            float[] rot = RotationManager.getRotationsTo(mc.player.getEyePosition(), aim);
            pendingAimRot = rot;
            RotationManager rm = RotationManager.getInstance();
            rm.setActiveStyleLabel(mode.getMode());
            rm.request("MaceHelper", rot[0], rot[1], 85,
                    RotationManager.MoveFixMode.FREE, 180.0f, 180.0f, true);
        }
    }

    @Override
    public void onTick() {
        try {
            if (mc.player == null || mc.level == null || mc.gameMode == null) return;

            if (pendingWindCombo && pendingWindSlot != -1) {
                if (!isRotationAligned(pendingAimRot)) return;
                int prev = mc.player.getInventory().getSelectedSlot();
                float oldYaw = mc.player.getYRot();
                float oldPitch = mc.player.getXRot();
                if (silentRotate.isEnabled()) {
                    RotationManager rm = RotationManager.getInstance();
                    mc.player.setYRot(rm.getServerYaw());
                    mc.player.setXRot(rm.getServerPitch());
                }
                try {
                    mc.player.jumpFromGround();
                    InventoryUtil.setCarriedSlot(mc, pendingWindSlot);
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                    InventoryUtil.setCarriedSlot(mc, prev);
                } finally {
                    if (silentRotate.isEnabled()) {
                        mc.player.setYRot(oldYaw);
                        mc.player.setXRot(oldPitch);
                    }
                }
                windCooldownTicks = 24;
                return;
            }

            if (pendingSmashTarget != null && pendingSmashTarget.isAlive() && pendingMaceSlot != -1) {
                double dist = OpticumeAuraModule.getDistanceToBox(mc.player.getEyePosition(), pendingSmashTarget.getBoundingBox());
                if (dist > range.getValue() + 0.35 || !isRotationAligned(pendingAimRot)) return;

                int prevSlot = mc.player.getInventory().getSelectedSlot();
                if (prevSlot != pendingMaceSlot) {
                    InventoryUtil.setCarriedSlot(mc, pendingMaceSlot);
                }

                if (mode.is("MaceKill") && mc.player.onGround()) {
                    sendMaceKillFallPackets(maceKillFallHeight.getValue());
                }

                inAutoAttack = true;
                try {
                    mc.gameMode.attack(mc.player, pendingSmashTarget);
                } finally {
                    inAutoAttack = false;
                }
                mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);

                if (swapBack.isEnabled() && prevSlot != pendingMaceSlot) {
                    InventoryUtil.setCarriedSlot(mc, prevSlot);
                }
                cooldownTicks = mode.is("MaceAura") ? 5 : 10;
            }
        } finally {
            pendingWindCombo = false;
            pendingWindSlot = -1;
            pendingSmashTarget = null;
            pendingMaceSlot = -1;
            pendingAimRot = null;
        }
    }

    public void onManualAttack(Player player, Entity target) {
        if (inAutoAttack || !isEnabled() || !mode.is("MaceKill") || player == null || mc.player != player || !(target instanceof LivingEntity)) {
            return;
        }
        if (!player.getMainHandItem().is(Items.MACE) || !player.onGround() || mc.level == null || mc.player.connection == null) {
            return;
        }
        if (player.getAttackStrengthScale(0.5f) < 0.85f) {
            return;
        }
        sendMaceKillFallPackets(maceKillFallHeight.getValue());
    }

    private void sendMaceKillFallPackets(double targetHeight) {
        if (mc.player == null || mc.level == null || mc.player.connection == null) return;
        double clearance = computeClearanceAbove(targetHeight);
        if (clearance < 3.0) return;

        double x = mc.player.getX();
        double y = mc.player.getY();
        double z = mc.player.getZ();

        if (maceKillStyle.is("Instant")) {
            mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + clearance, z, false, false));
            mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, false));
            return;
        }

        int steps = Math.max(1, Math.min(4, (int) Math.ceil(clearance / 8.0)));
        double prevOffset = 0.0;
        for (int i = 1; i <= steps; i++) {
            double stepY = y + (clearance * i / steps);
            mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, stepY, z, false, false));
            prevOffset = stepY - y;
        }
        if (prevOffset > 0.0) {
            mc.player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, false));
        }
    }

    private double computeClearanceAbove(double maxHeight) {
        if (mc.player == null || mc.level == null) return 0.0;
        AABB baseBox = mc.player.getBoundingBox();
        double maxBlocks = Math.min(maxHeight, mc.level.getMaxY() - mc.player.getY() - 2.0);
        double clear = 0.0;
        for (double h = 1.0; h <= maxBlocks; h += 1.0) {
            AABB testBox = baseBox.move(0.0, h, 0.0);
            if (!mc.level.noCollision(mc.player, testBox)) {
                break;
            }
            BlockPos headPos = BlockPos.containing(mc.player.getX(), mc.player.getEyeY() + h, mc.player.getZ());
            if (!mc.level.getBlockState(headPos).getCollisionShape(mc.level, headPos).isEmpty()) {
                break;
            }
            clear = h;
        }
        return clear;
    }

    private boolean isRotationAligned(float[] targetRot) {
        if (!silentRotate.isEnabled() || targetRot == null) {
            return true;
        }
        RotationManager rm = RotationManager.getInstance();
        if (!rm.isActive()) {
            return false;
        }
        float dy = Math.abs(Mth.wrapDegrees(targetRot[0] - rm.getServerYaw()));
        float dp = Math.abs(targetRot[1] - rm.getServerPitch());
        return dy <= 4.5f && dp <= 4.5f;
    }

    private LivingEntity findTarget() {
        LivingEntity best = null;
        double bestDist = range.getValue() + 1.5;
        Vec3 eyes = mc.player.getEyePosition();

        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity living) || e == mc.player || !living.isAlive()) continue;
            if (playersOnly.isEnabled() && !(living instanceof Player)) continue;
            if (FriendManager.getInstance().isFriend(living) || AntiBotModule.isBot(living)) continue;

            double d = OpticumeAuraModule.getDistanceToBox(eyes, living.getBoundingBox());
            if (d < bestDist) {
                bestDist = d;
                best = living;
            }
        }
        return best;
    }
}
