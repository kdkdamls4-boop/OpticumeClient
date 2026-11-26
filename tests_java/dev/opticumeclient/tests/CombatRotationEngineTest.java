package dev.opticumeclient.tests;

import dev.opticumeclient.client.combat.CombatRotationEngine;
import dev.opticumeclient.client.combat.CombatRotationEngine.AimSession;
import dev.opticumeclient.client.combat.CombatRotationEngine.RotationStyle;
import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class CombatRotationEngineTest {
    private CombatRotationEngineTest() {
    }

    public static void runAll() {
        TestSupport.test("RotationStyle.fromString maps all aliases and defaults", () -> {
            TestSupport.assertEquals(RotationStyle.ORGANIC, RotationStyle.fromString(null), "null -> ORGANIC");
            TestSupport.assertEquals(RotationStyle.ORGANIC, RotationStyle.fromString("Smooth"), "Smooth -> ORGANIC");
            TestSupport.assertEquals(RotationStyle.ORGANIC, RotationStyle.fromString("Standard"), "Standard -> ORGANIC");
            TestSupport.assertEquals(RotationStyle.MATRIX, RotationStyle.fromString("Matrix"), "Matrix");
            TestSupport.assertEquals(RotationStyle.SNAP, RotationStyle.fromString("SnapOnHit"), "SnapOnHit -> SNAP");
            TestSupport.assertEquals(RotationStyle.MULTIPOINT, RotationStyle.fromString("Multipoint"), "Multipoint");
            TestSupport.assertEquals(RotationStyle.NEURO, RotationStyle.fromString("Neuro (GRU)"), "Neuro (GRU)");
            TestSupport.assertEquals(RotationStyle.LINEAR, RotationStyle.fromString("Linear"), "Linear");
            TestSupport.assertEquals(RotationStyle.NONE, RotationStyle.fromString("None"), "None");
        });

        TestSupport.test("computeAimPoint handles velocityPredict, LOS fallback, and Multipoint smoothing", () -> {
            Vec3 eyes = new Vec3(0.0, 1.62, 0.0);
            AABB targetBox = new AABB(-0.3, 0.0, 2.7, 0.3, 1.8, 3.3);
            AimSession session = new AimSession();
            session.onTargetTick(42);

            Vec3 base = CombatRotationEngine.computeAimPoint(
                    eyes, targetBox, Vec3.ZERO, Vec3.ZERO,
                    RotationStyle.ORGANIC, false, true, null, session
            );
            TestSupport.assertTrue(targetBox.contains(base), "base aim point inside box: " + base);

            // Velocity in +X shifts the predicted box enough to lead the aim point while staying on live hitbox
            Vec3 led = CombatRotationEngine.computeAimPoint(
                    eyes, targetBox, new Vec3(0.45, 0.0, 0.0), Vec3.ZERO,
                    RotationStyle.ORGANIC, true, true, null, session
            );
            TestSupport.assertTrue(led.x > base.x, "velocityPredict leads target movement in +X");

            // Occluded default height falls back to highest visible point on chest/head
            Vec3 fallback = CombatRotationEngine.computeAimPoint(
                    eyes, targetBox, Vec3.ZERO, Vec3.ZERO,
                    RotationStyle.ORGANIC, false, false,
                    pt -> pt.y > 1.35, null
            );
            TestSupport.assertTrue(fallback.y > 1.35, "LOS fallback picks visible point above obstacle");

            // Multipoint populates smoothedPoint in session
            session.onTargetTick(42);
            Vec3 mp = CombatRotationEngine.computeAimPoint(
                    eyes, targetBox, Vec3.ZERO, Vec3.ZERO,
                    RotationStyle.MULTIPOINT, false, true, null, session
            );
            TestSupport.assertNotNull(session.smoothedPoint, "Multipoint populates smoothedPoint");
            TestSupport.assertTrue(targetBox.contains(mp), "Multipoint candidate stays within box");
        });

        TestSupport.test("computeStep obeys style dynamics, clamping, lazyAim, and NEURO weights isolation", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                GruRotationModel.getInstance().ensureInitialized();
                Vec3 eyes = new Vec3(0.0, 1.62, 0.0);
                AABB box = new AABB(-0.3, 0.0, 2.7, 0.3, 1.8, 3.3);
                Vec3 aimPt = new Vec3(0.0, 1.1, 3.0); // straight ahead (+Z => yaw 0)

                float[] none = CombatRotationEngine.computeStep(
                        eyes, 1, box, Vec3.ZERO, 0.0f, 3.0f, RotationStyle.NONE,
                        35.0f, 5.0f, aimPt, 30.0f, 25.0f, 1.0f, false, false, true, 3.5, null
                );
                TestSupport.assertNear(0.0, none[0], 1e-6, "NONE produces zero yaw step");
                TestSupport.assertNear(0.0, none[1], 1e-6, "NONE produces zero pitch step");

                for (RotationStyle style : new RotationStyle[]{
                        RotationStyle.LINEAR, RotationStyle.ORGANIC, RotationStyle.MATRIX,
                        RotationStyle.SNAP, RotationStyle.MULTIPOINT, RotationStyle.NEURO
                }) {
                    AimSession s = new AimSession();
                    s.onTargetTick(7);
                    float maxY = 20.0f;
                    float maxP = 15.0f;
                    float[] step = CombatRotationEngine.computeStep(
                            eyes, 7, box, new Vec3(0.1, 0.0, 0.0), 0.2f, 3.0f, style,
                            45.0f, -10.0f, aimPt, maxY, maxP, 1.0f, false, false, true, 3.5, s
                    );
                    TestSupport.assertTrue(Float.isFinite(step[0]) && Float.isFinite(step[1]),
                            style + " step must be finite");
                    TestSupport.assertTrue(Math.abs(step[0]) <= maxY + 1e-3f && Math.abs(step[1]) <= maxP + 1e-3f,
                            style + " step clamped to speed caps");
                    TestSupport.assertTrue(step[0] < 0.0f,
                            style + " turns from yaw +45 toward 0: " + step[0]);
                }

                // SNAP outside attack window decelerates compared to in-attack window
                AimSession snapIdle = new AimSession();
                snapIdle.onTargetTick(9);
                float[] idleStep = CombatRotationEngine.computeStep(
                        eyes, 9, box, Vec3.ZERO, 0.0f, 3.0f, RotationStyle.SNAP,
                        30.0f, 0.0f, aimPt, 50.0f, 40.0f, 1.0f, false, false, false, 3.5, snapIdle
                );
                AimSession snapHit = new AimSession();
                snapHit.onTargetTick(9);
                float[] hitStep = CombatRotationEngine.computeStep(
                        eyes, 9, box, Vec3.ZERO, 0.0f, 3.0f, RotationStyle.SNAP,
                        30.0f, 0.0f, aimPt, 50.0f, 40.0f, 1.0f, false, false, true, 3.5, snapHit
                );
                TestSupport.assertTrue(Math.abs(hitStep[0]) > Math.abs(idleStep[0]),
                        "SNAP burst inside attack window exceeds idle speed");

                // lazyAim reduces step when ray already intersects hitbox
                AimSession lazySess = new AimSession();
                lazySess.onTargetTick(11);
                float[] full = CombatRotationEngine.computeStep(
                        eyes, 11, box, Vec3.ZERO, 0.0f, 3.0f, RotationStyle.ORGANIC,
                        2.0f, 10.0f, new Vec3(-0.2, 1.5, 3.0), 40.0f, 40.0f, 1.0f, false, false, true, 4.0, lazySess
                );
                AimSession lazySess2 = new AimSession();
                lazySess2.onTargetTick(11);
                float[] lazy = CombatRotationEngine.computeStep(
                        eyes, 11, box, Vec3.ZERO, 0.0f, 3.0f, RotationStyle.ORGANIC,
                        2.0f, 10.0f, new Vec3(-0.2, 1.5, 3.0), 40.0f, 40.0f, 1.0f, false, true, true, 4.0, lazySess2
                );
                TestSupport.assertTrue(Math.abs(lazy[0]) < Math.abs(full[0]),
                        "lazyAim slows turn speed while ray is already on hitbox");
            });
        });

        TestSupport.test("isRayHittingBox detects hits and misses accurately", () -> {
            Vec3 eyes = new Vec3(0.0, 1.62, 0.0);
            AABB box = new AABB(-0.3, 0.0, 2.7, 0.3, 1.8, 3.3);
            TestSupport.assertTrue(CombatRotationEngine.isRayHittingBox(eyes, 0.0f, 10.0f, box, 4.0), "looking at +Z hits box");
            TestSupport.assertFalse(CombatRotationEngine.isRayHittingBox(eyes, 90.0f, 0.0f, box, 4.0), "looking at -X misses box");
            TestSupport.assertFalse(CombatRotationEngine.isRayHittingBox(eyes, 0.0f, 10.0f, box, 1.5), "out of range misses box");
        });
    }
}
