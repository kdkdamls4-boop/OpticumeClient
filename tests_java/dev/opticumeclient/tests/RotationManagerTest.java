package dev.opticumeclient.tests;

import dev.opticumeclient.client.combat.RotationManager;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public final class RotationManagerTest {
    private RotationManagerTest() {
    }

    private static double expectedGcd(double sens) {
        double f = sens * 0.6 + 0.2;
        return f * f * f * 8.0 * 0.15;
    }

    public static void runAll() {
        TestSupport.test("quantizeClientDelta obeys GCD step, preserves residual, and clamps pitch at poles", () -> {
            RotationManager rm = RotationManager.getInstance();
            double sens = 0.5;
            double gcd = expectedGcd(sens);
            rm.enableHeadlessForTests(0.0f, 0.0f, sens);
            try {
                TestSupport.assertNear(gcd, rm.getLastMouseGcd(), 1e-5, "mouse GCD formula");

                // Accumulate small sub-pixel deltas until they cross half a mouse pixel
                rm.resetClientGcdResidual();
                float totalOut = 0.0f;
                int nonZeroSteps = 0;
                float smallDelta = (float) (gcd * 0.35);
                for (int i = 0; i < 10; i++) {
                    float[] q = rm.quantizeClientDelta(smallDelta, smallDelta, 0.0f);
                    TestSupport.assertTrue(Double.isFinite(q[0]) && Double.isFinite(q[1]), "finite quantized delta");
                    if (Math.abs(q[0]) > 1e-5f) {
                        nonZeroSteps++;
                        double pixels = q[0] / gcd;
                        TestSupport.assertNear(Math.round(pixels), pixels, 1e-3, "output aligned to GCD pixels");
                    }
                    totalOut += q[0];
                }
                TestSupport.assertTrue(nonZeroSteps >= 2 && nonZeroSteps < 10, "residual carryover triggers periodic pixel steps");
                TestSupport.assertNear(smallDelta * 10.0f, totalOut, gcd + 1e-3, "residual keeps cumulative motion accurate");

                float[] pole = rm.quantizeClientDelta(0.0f, 25.0f, 88.5f);
                TestSupport.assertTrue(88.5f + pole[1] <= 90.0f + 1e-5f, "quantized pitch respects +90 deg pole clamp");
            } finally {
                rm.disableHeadlessForTests();
            }
        });

        TestSupport.test("priority arbitration and GCD + anti-zero-pitch in onPreTick", () -> {
            RotationManager rm = RotationManager.getInstance();
            double sens = 0.5;
            double gcd = expectedGcd(sens);
            rm.enableHeadlessForTests(0.0f, 0.0f, sens);
            try {
                rm.request("LowOwner", 25.0f, 0.0f, 10, RotationManager.MoveFixMode.FREE, 45.0f, 35.0f, true);
                rm.request("HighOwner", 42.0f, 0.0f, 50, RotationManager.MoveFixMode.FOCUS, 18.0f, 18.0f, true);
                rm.onPreTick();

                TestSupport.assertTrue(rm.isActive(), "active after onPreTick");
                TestSupport.assertEquals("HighOwner", rm.getActiveOwner(), "highest priority owner wins");
                TestSupport.assertEquals(RotationManager.MoveFixMode.FOCUS, rm.getMoveFixMode(), "winner moveFix applied");
                TestSupport.assertTrue(rm.getServerYaw() > 0.0f && rm.getServerYaw() <= 18.0f + (float) gcd,
                        "turn step clamped by maxTurnYaw and aligned to GCD");
                TestSupport.assertTrue(Math.abs(rm.getServerPitch()) > 0.0f,
                        "anti-zero-pitch guard nudges pitch on >= 3.5 deg horizontal swing");

                // Lower-priority immediate request in same tick must be rejected
                boolean rejected = rm.requestImmediate("LateLow", -60.0f, 10.0f, 20, RotationManager.MoveFixMode.FREE, true);
                TestSupport.assertFalse(rejected, "lower-priority immediate request rejected in same tick");
                TestSupport.assertEquals("HighOwner", rm.getActiveOwner(), "owner remains HighOwner");
            } finally {
                rm.disableHeadlessForTests();
            }
        });

        TestSupport.test("holdTicks and smooth return converge cleanly without snap-back", () -> {
            RotationManager rm = RotationManager.getInstance();
            rm.enableHeadlessForTests(0.0f, 0.0f, 0.5);
            try {
                rm.request(new RotationManager.RotationRequest(
                        "TestOwner", 60.0f, -20.0f, 50, RotationManager.MoveFixMode.FREE,
                        90.0f, 90.0f, true, 18.0f, 2
                ));
                rm.onPreTick();
                TestSupport.assertEquals(2, rm.getHoldRemaining(), "hold remaining set after apply");
                rm.onPostTick(); // Same tick as onPreTick (clears steppedThisTick)
                TestSupport.assertTrue(rm.isActive() && !rm.isReturning(), "not returning on active tick");

                rm.onPostTick(); // hold 2 -> 1
                TestSupport.assertFalse(rm.isReturning(), "still holding (1)");
                rm.onPostTick(); // hold 1 -> 0
                TestSupport.assertFalse(rm.isReturning(), "still holding (0)");

                float prevYaw = rm.getServerYaw();
                rm.onPostTick(); // begins smooth return
                TestSupport.assertTrue(rm.isActive() && rm.isReturning(), "smooth return active after hold expires");
                TestSupport.assertTrue(rm.getServerYaw() < prevYaw && rm.getServerYaw() > 1.5f,
                        "return steps smoothly rather than snapping directly to camera yaw");

                for (int i = 0; i < 15 && rm.isActive(); i++) {
                    rm.onPostTick();
                }
                TestSupport.assertFalse(rm.isActive(), "deactivates once returned within 1.5 deg of camera");
                TestSupport.assertFalse(rm.isReturning(), "returning flag clears on completion");
            } finally {
                rm.disableHeadlessForTests();
            }
        });

        TestSupport.test("FREE MoveFix 8-way quantization, sprint blocking, and W-Tap decay", () -> {
            RotationManager rm = RotationManager.getInstance();
            rm.enableHeadlessForTests(0.0f, 0.0f, 0.5);
            try {
                rm.requestImmediate("Mover", 90.0f, 0.0f, 50, RotationManager.MoveFixMode.FREE, false);
                Vec2 corrected = rm.correctMoveInput(new Vec2(0.0f, 1.0f)); // holding W while server faces +90
                TestSupport.assertNear(1.0, corrected.x, 1e-4, "camera-forward becomes +strafe at +90 yaw");
                TestSupport.assertNear(0.0, corrected.y, 1e-4, "forward quantized to 0 at +90 yaw");
                TestSupport.assertTrue(rm.shouldBlockSprint(), "sprint blocked when corrected forward <= 0 in FREE mode");

                // When holding W facing away (180 deg), corrected forward should be -1
                rm.requestImmediate("MoverBack", 180.0f, 0.0f, 50, RotationManager.MoveFixMode.FREE, false);
                Vec2 back = rm.correctMoveInput(new Vec2(0.0f, 1.0f));
                TestSupport.assertNear(-1.0, back.y, 1e-4, "moving backwards relative to serverYaw yields -1 forward");

                // W-Tap zeroes forward input and blocks sprint across ticks until decay
                rm.requestImmediate("ForwardAligned", 0.0f, 0.0f, 50, RotationManager.MoveFixMode.FREE, false);
                rm.requestWTap(2);
                TestSupport.assertTrue(rm.isWTapActive(), "WTap active");
                Vec2 tapped = rm.correctMoveInput(new Vec2(0.0f, 1.0f));
                TestSupport.assertNear(0.0, tapped.y, 1e-4, "WTap forces forward=0");
                TestSupport.assertTrue(rm.shouldBlockSprint(), "WTap blocks sprint");

                rm.onPostTick();
                TestSupport.assertEquals(1, rm.getWTapTicksRemaining(), "WTap decrements by 1 per postTick");
                rm.onPostTick();
                TestSupport.assertFalse(rm.isWTapActive(), "WTap finishes after 2 ticks");
            } finally {
                rm.disableHeadlessForTests();
            }
        });

        TestSupport.test("getRotationsTo computes expected cardinal yaw/pitch", () -> {
            float[] south = RotationManager.getRotationsTo(Vec3.ZERO, new Vec3(0.0, 0.0, 5.0));
            TestSupport.assertNear(0.0, Mth.wrapDegrees(south[0]), 1e-4, "+Z corresponds to yaw 0");
            TestSupport.assertNear(0.0, south[1], 1e-4, "level target pitch 0");

            float[] west = RotationManager.getRotationsTo(Vec3.ZERO, new Vec3(-5.0, 0.0, 0.0));
            TestSupport.assertNear(90.0, Mth.wrapDegrees(west[0]), 1e-4, "-X corresponds to yaw +90");

            float[] up = RotationManager.getRotationsTo(Vec3.ZERO, new Vec3(0.0, 5.0, 0.0));
            TestSupport.assertNear(-90.0, up[1], 1e-4, "straight up corresponds to pitch -90");
        });
    }
}
