package dev.opticumeclient.client.modules.combat;

import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.friend.FriendManager;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.util.InventoryUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.phys.Vec3;

/**
 * Combat assistant for Minecraft 26.3 Spears (ItemTags.SPEARS & DataComponents.KINETIC_WEAPON):
 * - Silent aim toward target
 * - Auto-charge holding for KineticWeapon activation window
 * - Velocity lunge boost on contact for higher kinetic velocity impact damage
 */
public class SpearKillModule extends Module {
    private static SpearKillModule INSTANCE;

    private final ModeSetting mode = new ModeSetting("Mode", "Режим усиления атаки копьём", "Both", "KineticLunge", "AutoCharge", "Both");
    private final NumberSetting range = new NumberSetting("Range", "Дистанция срабатывания копья", 4.5, 2.5, 6.5, 0.1);
    private final NumberSetting lungeBoost = new NumberSetting("LungeBoost", "Импульс рывка вперёд при ударе копьём", 0.32, 0.10, 0.75, 0.02);
    private final BooleanSetting silentAim = new BooleanSetting("SilentAim", "Скрытая наводка на цель", true);
    private final BooleanSetting autoSwapSpear = new BooleanSetting("AutoSwapSpear", "Автопереключение на копьё в хотбаре", false);
    private final BooleanSetting playersOnly = new BooleanSetting("PlayersOnly", "Атаковать только игроков", true);

    private int lungeCooldown = 0;
    private boolean autoCharging = false;

    public SpearKillModule() {
        super("SpearKill", "Усиление боя копьём (MC 26.3 KineticWeapon: рывок и автозарядка)", Category.COMBAT);
        INSTANCE = this;
        addSetting(mode);
        addSetting(range);
        addSetting(lungeBoost);
        addSetting(silentAim);
        addSetting(autoSwapSpear);
        addSetting(playersOnly);
    }

    public static SpearKillModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return mode.getMode();
    }

    @Override
    public void onDisable() {
        lungeCooldown = 0;
        releaseAutoCharge();
    }

    private void releaseAutoCharge() {
        if (autoCharging) {
            if (mc.options != null) {
                mc.options.keyUse.setDown(false);
            }
            autoCharging = false;
        }
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) return;
        if (mc.gui != null && mc.gui.screen() != null) {
            releaseAutoCharge();
            return;
        }
        if (lungeCooldown > 0) lungeCooldown--;

        ItemStack held = mc.player.getMainHandItem();
        if (!isSpear(held)) {
            if (!autoSwapSpear.isEnabled()) return;
            int spearSlot = InventoryUtil.searchStack(SpearKillModule::isSpear, 0, 9);
            if (spearSlot == -1) return;
        }

        LivingEntity target = findTarget();
        if (target == null) return;

        if (silentAim.isEnabled()) {
            Vec3 aim = target.position().add(0.0, target.getBbHeight() * 0.65, 0.0);
            float[] rot = RotationManager.getRotationsTo(mc.player.getEyePosition(), aim);
            RotationManager rm = RotationManager.getInstance();
            rm.setActiveStyleLabel("SpearKill");
            rm.request("SpearKill", rot[0], rot[1], 75, RotationManager.MoveFixMode.FREE, 120.0f, 100.0f, true);
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null
                || (mc.gui != null && mc.gui.screen() != null)) {
            releaseAutoCharge();
            return;
        }

        LivingEntity target = findTarget();
        ItemStack held = mc.player.getMainHandItem();
        if (!isSpear(held)) {
            if (autoSwapSpear.isEnabled() && target != null) {
                int slot = InventoryUtil.searchStack(SpearKillModule::isSpear, 0, 9);
                if (slot != -1) {
                    InventoryUtil.setCarriedSlot(mc, slot);
                    held = mc.player.getMainHandItem();
                }
            }
            if (!isSpear(held)) {
                releaseAutoCharge();
                return;
            }
        }

        if (target == null || !target.isAlive()) {
            releaseAutoCharge();
            return;
        }
        double dist = OpticumeAuraModule.getDistanceToBox(mc.player.getEyePosition(), target.getBoundingBox());
        if (dist > range.getValue()) {
            releaseAutoCharge();
            return;
        }

        KineticWeapon kw = held.get(DataComponents.KINETIC_WEAPON);
        boolean doCharge = mode.is("AutoCharge") || mode.is("Both");
        boolean doLunge = mode.is("KineticLunge") || mode.is("Both");

        if (doCharge && kw != null && !mc.player.getCooldowns().isOnCooldown(held)) {
            if (mc.options != null) {
                mc.options.keyUse.setDown(true);
                autoCharging = true;
            }
            if (!mc.player.isUsingItem()) {
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            }
        } else {
            releaseAutoCharge();
        }

        if (doLunge && lungeCooldown <= 0 && dist > 1.35) {
            boolean ready = kw == null || (mc.player.isUsingItem() && mc.player.getTicksUsingItem() >= Math.max(1, kw.delayTicks()));
            if (ready || mode.is("KineticLunge")) {
                Vec3 dir = target.position().add(0.0, 0.5, 0.0).subtract(mc.player.position());
                double horiz = Math.hypot(dir.x, dir.z);
                if (horiz > 1.0E-3) {
                    double boost = lungeBoost.getValue();
                    Vec3 vel = mc.player.getDeltaMovement();
                    mc.player.setDeltaMovement(
                            Mth.clamp(vel.x + (dir.x / horiz) * boost, -1.1, 1.1),
                            vel.y,
                            Mth.clamp(vel.z + (dir.z / horiz) * boost, -1.1, 1.1)
                    );
                    lungeCooldown = kw != null ? Math.max(6, kw.contactCooldownTicks()) : 10;
                }
            }
        }
    }

    public static boolean isSpear(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.is(ItemTags.SPEARS)
                || stack.has(DataComponents.KINETIC_WEAPON)
                || stack.has(DataComponents.PIERCING_WEAPON);
    }

    private LivingEntity findTarget() {
        OpticumeAuraModule aura = OpticumeAuraModule.getInstance();
        if (aura != null && aura.isEnabled() && aura.getTarget() != null && aura.getTarget().isAlive()) {
            double d = OpticumeAuraModule.getDistanceToBox(mc.player.getEyePosition(), aura.getTarget().getBoundingBox());
            if (d <= range.getValue() + 1.5) return aura.getTarget();
        }
        LivingEntity best = null;
        double bestDist = range.getValue() + 1.2;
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
