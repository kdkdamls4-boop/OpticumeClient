package dev.opticumeclient.client.gui;

/**
 * Pure-Java exponential smooth-scrolling math utility with strict clamping
 * and frame-rate-independent convergence for ClickGUI subpages and modals.
 */
public final class SmoothScrollUtil {
    public static final float DEFAULT_SPEED = 16.0f;

    private SmoothScrollUtil() {
    }

    public static float clampTarget(float target, float maxScroll) {
        float safeMax = sanitizeMax(maxScroll);
        if (safeMax <= 0.0f || !Float.isFinite(target)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(safeMax, target));
    }

    public static float step(float current, float target, float maxScroll, float dt) {
        return step(current, target, maxScroll, dt, DEFAULT_SPEED);
    }

    public static float step(float current, float target, float maxScroll, float dt, float speed) {
        float safeMax = sanitizeMax(maxScroll);
        if (safeMax <= 0.0f) {
            return 0.0f;
        }
        float safeTarget = clampTarget(target, safeMax);
        float safeCur = clampTarget(current, safeMax);
        if (!Float.isFinite(dt) || dt <= 0.0f) {
            return safeCur;
        }
        float safeSpeed = Float.isFinite(speed) && speed > 0.0f ? speed : DEFAULT_SPEED;
        float clampedDt = Math.min(0.1f, dt);
        float rate = 1.0f - (float) Math.exp(-safeSpeed * clampedDt);
        float next = safeCur + (safeTarget - safeCur) * rate;
        next = Math.max(0.0f, Math.min(safeMax, next));
        if (Math.abs(safeTarget - next) < 0.005f) {
            return safeTarget;
        }
        return next;
    }

    private static float sanitizeMax(float maxScroll) {
        return Float.isFinite(maxScroll) && maxScroll > 0.0f ? maxScroll : 0.0f;
    }
}
