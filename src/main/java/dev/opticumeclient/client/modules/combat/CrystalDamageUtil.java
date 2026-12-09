package dev.opticumeclient.client.modules.combat;

import dev.opticumeclient.client.util.InventoryUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiPredicate;

/**
 * Accurate explosion damage calculator for EndCrystal (power 6.0) and RespawnAnchor (power 5.0).
 * Accounts for distance falloff, difficulty scaling, multi-point exposure raycasts,
 * armor & toughness, Protection / Blast Protection EPF, and Resistance effect.
 */
public final class CrystalDamageUtil {
    private CrystalDamageUtil() {
    }

    public static float calculateCrystalDamage(LivingEntity target, Vec3 explosionPos) {
        return calculateExplosionDamage(target, explosionPos, 6.0f);
    }

    public static float calculateAnchorDamage(LivingEntity target, Vec3 explosionPos) {
        return calculateExplosionDamage(target, explosionPos, 5.0f);
    }

    public static float calculateExplosionDamage(LivingEntity target, Vec3 explosionPos, float power) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null || mc == null || mc.level == null || !target.isAlive() || explosionPos == null) return 0.0f;

        double doubleRadius = power * 2.0;
        double dist = target.position().distanceTo(explosionPos);
        if (dist > doubleRadius) return 0.0f;

        Difficulty diff = mc.level.getDifficulty();
        if (diff == Difficulty.PEACEFUL) return 0.0f;

        double exposure = getSeenPercent(mc.level, explosionPos, target);
        double armor = target.getArmorValue();
        double toughness = target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);

        MobEffectInstance resistance = target.getEffect(MobEffects.RESISTANCE);
        int resistanceAmplifier = resistance != null ? resistance.getAmplifier() : -1;

        // Enchantment Protection Factor (Protection = 1 EPF/lvl, Blast Protection = 2 EPF/lvl, max 20 EPF)
        int epf = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack armorPiece = target.getItemBySlot(slot);
            if (!armorPiece.isEmpty()) {
                epf += InventoryUtil.enchantLevel(armorPiece, Enchantments.PROTECTION);
                epf += InventoryUtil.enchantLevel(armorPiece, Enchantments.BLAST_PROTECTION) * 2;
            }
        }

        return calculateExplosionDamagePure(dist, power, exposure, diff, armor, toughness, resistanceAmplifier, epf);
    }

    public static float calculateExplosionDamagePure(double dist,
                                                     float power,
                                                     double exposure,
                                                     Difficulty difficulty,
                                                     double armor,
                                                     double toughness,
                                                     int resistanceAmplifier,
                                                     int protectionEpf) {
        if (power <= 0.0f || difficulty == null || difficulty == Difficulty.PEACEFUL) return 0.0f;
        double doubleRadius = power * 2.0;
        if (dist > doubleRadius) return 0.0f;

        double distFactor = Math.max(0.0, dist) / doubleRadius;
        double clampedExposure = Math.max(0.0, Math.min(1.0, exposure));
        double impact = (1.0 - distFactor) * clampedExposure;
        float damage = (float) ((impact * impact + impact) / 2.0 * 7.0 * doubleRadius + 1.0);

        if (difficulty == Difficulty.EASY) {
            damage = Math.min(damage / 2.0f + 1.0f, damage);
        } else if (difficulty == Difficulty.HARD) {
            damage = damage * 1.5f;
        }

        float f = (float) (2.0 + toughness / 4.0);
        float g = (float) Math.max(armor - damage / f, armor * 0.2);
        damage *= 1.0f - Math.min(20.0f, g) / 25.0f;

        if (resistanceAmplifier >= 0) {
            int amp = resistanceAmplifier + 1;
            damage *= Math.max(0.0f, 1.0f - amp * 0.2f);
        }

        int clampedEpf = Math.max(0, Math.min(20, protectionEpf));
        damage *= 1.0f - clampedEpf / 25.0f;

        return Math.max(0.0f, damage);
    }

    private static double getSeenPercent(Level level, Vec3 explosionPos, LivingEntity target) {
        return getSeenPercent(target.getBoundingBox(), explosionPos, (from, to) -> {
            HitResult hit = level.clip(new ClipContext(
                    from,
                    to,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    target
            ));
            return hit.getType() == HitResult.Type.MISS;
        });
    }

    public static double getSeenPercent(AABB box, Vec3 explosionPos, BiPredicate<Vec3, Vec3> rayClear) {
        if (box == null || explosionPos == null || rayClear == null) return 0.0;
        double dx = 1.0 / ((box.maxX - box.minX) * 2.0 + 1.0);
        double dy = 1.0 / ((box.maxY - box.minY) * 2.0 + 1.0);
        double dz = 1.0 / ((box.maxZ - box.minZ) * 2.0 + 1.0);
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)
                || dx <= 0.0 || dy <= 0.0 || dz <= 0.0) {
            return 0.0;
        }
        double offX = (1.0 - Math.floor(1.0 / dx) * dx) / 2.0;
        double offZ = (1.0 - Math.floor(1.0 / dz) * dz) / 2.0;

        int clear = 0;
        int total = 0;
        for (double fx = 0.0; fx <= 1.0; fx += dx) {
            for (double fy = 0.0; fy <= 1.0; fy += dy) {
                for (double fz = 0.0; fz <= 1.0; fz += dz) {
                    double px = box.minX + (box.maxX - box.minX) * fx + offX;
                    double py = box.minY + (box.maxY - box.minY) * fy;
                    double pz = box.minZ + (box.maxZ - box.minZ) * fz + offZ;
                    if (rayClear.test(new Vec3(px, py, pz), explosionPos)) {
                        clear++;
                    }
                    total++;
                }
            }
        }
        return total == 0 ? 0.0 : (double) clear / total;
    }
}
