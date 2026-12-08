package dev.opticumeclient.tests;

import dev.opticumeclient.client.render.Easing;
import dev.opticumeclient.client.render.UiSpring;
import dev.opticumeclient.client.render.UiTween;

public final class UiAnimationAndEasingTest {
    private UiAnimationAndEasingTest() {
    }

    public static void runAll() {
        TestSupport.test("Easing endpoints and quintic curves match exact formulas", () -> {
            for (Easing e : Easing.values()) {
                TestSupport.assertNear(0.0, e.apply(0.0f), 1.0e-4, e.name() + " at 0.0");
                TestSupport.assertNear(1.0, e.apply(1.0f), 1.0e-4, e.name() + " at 1.0");
            }

            TestSupport.assertNear(0.96875, Easing.EASE_OUT_QUINT.apply(0.5f), 1.0e-6, "EASE_OUT_QUINT(0.5)");
            TestSupport.assertNear(0.015625, Easing.EASE_IN_OUT_QUINT.apply(0.25f), 1.0e-6, "EASE_IN_OUT_QUINT(0.25)");
            TestSupport.assertNear(0.5, Easing.EASE_IN_OUT_QUINT.apply(0.5f), 1.0e-6, "EASE_IN_OUT_QUINT(0.5)");
            TestSupport.assertNear(0.984375, Easing.EASE_IN_OUT_QUINT.apply(0.75f), 1.0e-6, "EASE_IN_OUT_QUINT(0.75)");

            float prevOut = -1.0f;
            float prevInOut = -1.0f;
            for (int i = 0; i <= 20; i++) {
                float x = i / 20.0f;
                float outVal = Easing.EASE_OUT_QUINT.apply(x);
                float inOutVal = Easing.EASE_IN_OUT_QUINT.apply(x);
                TestSupport.assertTrue(outVal >= prevOut - 1.0e-6f, "EASE_OUT_QUINT monotonic at x=" + x);
                TestSupport.assertTrue(inOutVal >= prevInOut - 1.0e-6f, "EASE_IN_OUT_QUINT monotonic at x=" + x);
                prevOut = outVal;
                prevInOut = inOutVal;
            }
        });

        TestSupport.test("UiSpring converges, clamps extreme dt, and handles impulses", () -> {
            UiSpring spring = new UiSpring(0.0f, 320.0f, 0.90f);
            TestSupport.assertNear(0.0, spring.update(1.0f, 0.0f), 1.0e-6, "dt=0 preserves value");
            TestSupport.assertNear(0.0, spring.update(1.0f, -0.5f), 1.0e-6, "negative dt ignored");

            for (int i = 0; i < 180; i++) {
                spring.update(1.0f, 1.0f / 60.0f);
            }
            TestSupport.assertNear(1.0, spring.getValue(), 1.0e-3, "spring converges to 1.0");
            TestSupport.assertTrue(spring.isSettled(1.0f), "spring settles at target");

            spring.setImmediate(0.0f);
            float afterFreeze = spring.update(10.0f, 12.0f);
            TestSupport.assertTrue(Float.isFinite(afterFreeze), "huge dt clamped cleanly without NaN/Inf");
            TestSupport.assertTrue(afterFreeze > 0.0f && afterFreeze < 20.0f, "clamped step produces bounded value");

            spring.setImmediate(1.0f);
            spring.impulse(5.0f);
            TestSupport.assertNear(5.0, spring.getVelocity(), 1.0e-5, "impulse adds velocity");
        });

        TestSupport.test("UiTween interpolates deterministically with delay and immediate reset", () -> {
            long t0 = 1_000_000_000L;
            UiTween tween = new UiTween(0.0f, 0.5f, Easing.LINEAR);
            TestSupport.assertTrue(tween.isFinished(t0), "initial tween is settled");

            tween.to(100.0f, 0.5f, Easing.LINEAR, t0);
            TestSupport.assertFalse(tween.isFinished(t0 + 100_000_000L), "mid-tween not finished");
            TestSupport.assertNear(0.0, tween.get(t0), 1.0e-4, "tween starts at 0");
            TestSupport.assertNear(50.0, tween.get(t0 + 250_000_000L), 1.0e-3, "linear midpoint is 50");
            TestSupport.assertNear(100.0, tween.get(t0 + 500_000_000L), 1.0e-4, "tween ends at 100");
            TestSupport.assertTrue(tween.isFinished(t0 + 500_000_000L), "tween finished at duration");

            long t1 = t0 + 500_000_000L;
            tween.toDelayed(0.2f, 200.0f, 0.4f, Easing.EASE_OUT_QUINT, t1);
            TestSupport.assertNear(100.0, tween.get(t1 + 100_000_000L), 1.0e-4, "holds start value during delay");
            TestSupport.assertFalse(tween.isFinished(t1 + 300_000_000L), "delayed tween running after delay");
            TestSupport.assertTrue(tween.get(t1 + 400_000_000L) > 150.0f, "quintic curve accelerates cleanly");
            TestSupport.assertNear(200.0, tween.get(t1 + 600_000_000L), 1.0e-4, "delayed tween finishes at 200");

            tween.setImmediate(42.0f);
            TestSupport.assertNear(42.0, tween.get(t1), 1.0e-6, "setImmediate updates value");
            TestSupport.assertTrue(tween.isFinished(t1), "setImmediate marks finished");
        });

        TestSupport.test("UiSpring rejects NaN/Inf inputs and stays stable under extreme stiffness", () -> {
            UiSpring s = new UiSpring(0.0f, Float.NaN, Float.NaN);
            float v1 = s.update(1.0f, 0.016f);
            TestSupport.assertTrue(Float.isFinite(v1) && v1 > 0.0f, "NaN stiffness/damping falls back to finite spring");

            float afterNanTarget = s.update(Float.NaN, 0.016f);
            TestSupport.assertTrue(Float.isFinite(afterNanTarget), "NaN target does not poison value");
            float recovered = s.update(5.0f, 0.016f);
            TestSupport.assertTrue(Float.isFinite(recovered) && recovered > afterNanTarget,
                    "spring recovers cleanly after NaN target");

            float afterInfTarget = s.update(Float.POSITIVE_INFINITY, 0.016f);
            TestSupport.assertTrue(Float.isFinite(afterInfTarget), "+Inf target does not poison value");
            TestSupport.assertTrue(Float.isFinite(s.update(5.0f, 0.016f)), "spring recovers cleanly after +Inf target");

            UiSpring extreme = new UiSpring(0.0f, 1_000_000.0f, 0.05f);
            float extremeVal = 0.0f;
            for (int i = 0; i < 20; i++) {
                extremeVal = extreme.update(10.0f, 0.1f);
                TestSupport.assertTrue(Float.isFinite(extremeVal) && Math.abs(extremeVal) < 50.0f,
                        "extreme stiffness remains bounded without Euler blowup at iter=" + i + ", val=" + extremeVal);
            }

            s.reset(Float.NaN);
            TestSupport.assertTrue(Float.isFinite(s.getValue()), "reset(NaN) stays finite");
            s.impulse(Float.NaN);
            TestSupport.assertTrue(Float.isFinite(s.getVelocity()), "impulse(NaN) stays finite");
        });

        TestSupport.test("UiTween guards NaN/Inf duration, target, and extreme delay without poisoning", () -> {
            long t0 = 1_000_000_000L;
            UiTween tween = new UiTween(10.0f, Float.NaN, Easing.EASE_OUT_QUINT);
            TestSupport.assertTrue(Float.isFinite(tween.get(t0)), "NaN constructor duration returns finite");
            TestSupport.assertTrue(tween.isFinished(t0), "NaN duration treated as 0 (finished)");

            tween.to(Float.NaN, 0.5f, Easing.LINEAR, t0);
            TestSupport.assertTrue(Float.isFinite(tween.get(t0 + 250_000_000L)), "NaN target ignored cleanly");

            tween.to(50.0f, Float.NaN, Easing.LINEAR, t0);
            TestSupport.assertNear(50.0, tween.get(t0), 1.0e-4, "NaN to() duration snaps immediately to finite target");

            tween.toDelayed(Float.POSITIVE_INFINITY, 100.0f, 0.5f, Easing.LINEAR, t0);
            TestSupport.assertTrue(Float.isFinite(tween.get(t0 + 250_000_000L)), "+Inf delay handled safely");

            tween.toDelayed(1.0e12f, 100.0f, 0.5f, Easing.LINEAR, Long.MAX_VALUE - 1000L);
            TestSupport.assertTrue(Float.isFinite(tween.get(Long.MAX_VALUE)), "extreme delay does not wrap startNs");
        });
    }
}
