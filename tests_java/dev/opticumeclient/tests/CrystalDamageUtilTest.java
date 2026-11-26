package dev.opticumeclient.tests;

import dev.opticumeclient.client.modules.combat.CrystalDamageUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class CrystalDamageUtilTest {
    private CrystalDamageUtilTest() {
    }

    public static void runAll() {
        TestSupport.test("calculateExplosionDamagePure boundary and invalid inputs", () -> {
            TestSupport.assertNear(0.0, CrystalDamageUtil.calculateExplosionDamagePure(
                    12.1, 6.0f, 1.0, Difficulty.NORMAL, 0.0, 0.0, -1, 0), 1e-4, "out of radius > 2*power");
            TestSupport.assertNear(0.0, CrystalDamageUtil.calculateExplosionDamagePure(
                    2.0, 6.0f, 1.0, Difficulty.PEACEFUL, 0.0, 0.0, -1, 0), 1e-4, "peaceful returns 0");
            TestSupport.assertNear(0.0, CrystalDamageUtil.calculateExplosionDamagePure(
                    2.0, 0.0f, 1.0, Difficulty.HARD, 0.0, 0.0, -1, 0), 1e-4, "zero power returns 0");
            TestSupport.assertNear(0.0, CrystalDamageUtil.calculateExplosionDamagePure(
                    2.0, 6.0f, 1.0, null, 0.0, 0.0, -1, 0), 1e-4, "null difficulty returns 0");
        });

        TestSupport.test("calculateExplosionDamagePure scales with difficulty, power, and exposure", () -> {
            float easy = CrystalDamageUtil.calculateExplosionDamagePure(0.0, 6.0f, 1.0, Difficulty.EASY, 0.0, 0.0, -1, 0);
            float normal = CrystalDamageUtil.calculateExplosionDamagePure(0.0, 6.0f, 1.0, Difficulty.NORMAL, 0.0, 0.0, -1, 0);
            float hard = CrystalDamageUtil.calculateExplosionDamagePure(0.0, 6.0f, 1.0, Difficulty.HARD, 0.0, 0.0, -1, 0);

            TestSupport.assertNear(85.0, normal, 1e-3, "normal crystal damage at dist 0");
            TestSupport.assertNear(43.5, easy, 1e-3, "easy crystal damage at dist 0");
            TestSupport.assertNear(127.5, hard, 1e-3, "hard == 1.5x normal");
            TestSupport.assertTrue(easy < normal && normal < hard, "difficulty ordering");

            float halfExp = CrystalDamageUtil.calculateExplosionDamagePure(0.0, 6.0f, 0.5, Difficulty.NORMAL, 0.0, 0.0, -1, 0);
            float zeroExp = CrystalDamageUtil.calculateExplosionDamagePure(0.0, 6.0f, 0.0, Difficulty.NORMAL, 0.0, 0.0, -1, 0);
            TestSupport.assertTrue(zeroExp < halfExp && halfExp < normal, "exposure increases damage");

            float anchor = CrystalDamageUtil.calculateExplosionDamagePure(1.5, 5.0f, 1.0, Difficulty.NORMAL, 0.0, 0.0, -1, 0);
            float crystal = CrystalDamageUtil.calculateExplosionDamagePure(1.5, 6.0f, 1.0, Difficulty.NORMAL, 0.0, 0.0, -1, 0);
            TestSupport.assertTrue(crystal > anchor, "crystal power 6.0 > anchor power 5.0");
        });

        TestSupport.test("calculateExplosionDamagePure applies armor, toughness, resistance, and EPF cap", () -> {
            float unarmored = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 0.0, 0.0, -1, 0);
            float diamond = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 20.0, 8.0, -1, 0);
            float netherite = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 20.0, 12.0, -1, 0);
            TestSupport.assertTrue(diamond < unarmored && netherite < diamond, "armor & toughness mitigate explosion damage");

            float res1 = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 0.0, 0.0, 0, 0);
            TestSupport.assertNear(unarmored * 0.8f, res1, 1e-2, "resistance I reduces damage by 20%");
            float res5 = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 0.0, 0.0, 4, 0);
            TestSupport.assertNear(0.0, res5, 1e-4, "resistance V zeroes damage");

            float epf10 = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 20.0, 12.0, -1, 10);
            float epf20 = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 20.0, 12.0, -1, 20);
            float epf40 = CrystalDamageUtil.calculateExplosionDamagePure(5.0, 6.0f, 1.0, Difficulty.HARD, 20.0, 12.0, -1, 40);
            TestSupport.assertTrue(epf10 > epf20, "higher EPF lowers damage");
            TestSupport.assertNear(epf20, epf40, 1e-4, "EPF is capped at 20");
        });

        TestSupport.test("getSeenPercent handles clear, blocked, partial, and null geometry", () -> {
            AABB box = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);
            Vec3 exp = new Vec3(3.0, 0.5, 0.0);

            TestSupport.assertNear(1.0, CrystalDamageUtil.getSeenPercent(box, exp, (a, b) -> true), 1e-6, "all clear == 1.0");
            TestSupport.assertNear(0.0, CrystalDamageUtil.getSeenPercent(box, exp, (a, b) -> false), 1e-6, "all blocked == 0.0");

            double partial = CrystalDamageUtil.getSeenPercent(box, exp, (from, to) -> from.y > 0.9);
            TestSupport.assertTrue(partial > 0.0 && partial < 1.0, "partial exposure strictly in (0, 1): " + partial);

            TestSupport.assertNear(0.0, CrystalDamageUtil.getSeenPercent(null, exp, (a, b) -> true), 1e-6, "null box");
            TestSupport.assertNear(0.0, CrystalDamageUtil.getSeenPercent(box, null, (a, b) -> true), 1e-6, "null pos");
            TestSupport.assertNear(0.0, CrystalDamageUtil.getSeenPercent(box, exp, null), 1e-6, "null predicate");
        });
    }
}
