package dev.opticumeclient.client.render;

/**
 * Zero-allocation critically/custom damped physical spring with fixed 240 Hz sub-stepping
 * and freeze-safe dt clamping.
 */
public final class UiSpring {
    private static final float STEP = 1.0f / 240.0f;
    private static final float MAX_DT = 0.1f;
    private static final float MAX_STIFFNESS = 2000.0f;
    private static final float DEFAULT_STIFFNESS = 180.0f;
    private static final float DEFAULT_DAMPING = 0.85f;
    private static final float SETTLE_EPSILON = 1.0e-4f;

    private float value;
    private float velocity;
    private float stiffness;
    private float damping;

    public UiSpring() {
        this(0.0f, 340.0f, 0.92f);
    }

    public UiSpring(float initialValue) {
        this(initialValue, 340.0f, 0.92f);
    }

    public UiSpring(float initialValue, float stiffness, float damping) {
        this.value = Float.isFinite(initialValue) ? initialValue : 0.0f;
        this.velocity = 0.0f;
        this.stiffness = clampStiffness(stiffness);
        this.damping = clampDamping(damping);
    }

    private static float clampStiffness(float stiffness) {
        return Float.isFinite(stiffness) ? Math.min(MAX_STIFFNESS, Math.max(1.0f, stiffness)) : DEFAULT_STIFFNESS;
    }

    private static float clampDamping(float damping) {
        return Float.isFinite(damping) ? Math.min(1.0f, Math.max(0.05f, damping)) : DEFAULT_DAMPING;
    }

    public float update(float target, float dt) {
        return update(target, dt, this.stiffness, this.damping);
    }

    public float update(float target, float dt, float stiffness, float damping) {
        if (!Float.isFinite(value)) {
            value = 0.0f;
        }
        if (!Float.isFinite(velocity)) {
            velocity = 0.0f;
        }
        if (!Float.isFinite(target) || !Float.isFinite(dt) || dt <= 0.0f) {
            return value;
        }
        float clampedDt = Math.min(dt, MAX_DT);
        float k = clampStiffness(stiffness);
        float d = clampDamping(damping);
        float c = 2.0f * (float) Math.sqrt(k) * d;

        float remaining = clampedDt;
        while (remaining > 0.0f) {
            float h = Math.min(STEP, remaining);
            velocity += ((target - value) * k - velocity * c) * h;
            value += velocity * h;
            if (!Float.isFinite(value) || !Float.isFinite(velocity)) {
                value = target;
                velocity = 0.0f;
                break;
            }
            remaining -= h;
        }

        if (Math.abs(target - value) < SETTLE_EPSILON && Math.abs(velocity) < SETTLE_EPSILON) {
            value = target;
            velocity = 0.0f;
        }
        return value;
    }

    public void reset(float value) {
        this.value = Float.isFinite(value) ? value : 0.0f;
        this.velocity = 0.0f;
    }

    public void setImmediate(float value) {
        reset(value);
    }

    public void impulse(float deltaVelocity) {
        if (Float.isFinite(deltaVelocity)) {
            if (!Float.isFinite(this.velocity)) {
                this.velocity = 0.0f;
            }
            float next = this.velocity + deltaVelocity;
            if (Float.isFinite(next)) {
                this.velocity = next;
            }
        }
    }

    public boolean isSettled(float target) {
        return Float.isFinite(target)
                && Float.isFinite(value)
                && Float.isFinite(velocity)
                && Math.abs(target - value) <= SETTLE_EPSILON
                && Math.abs(velocity) <= SETTLE_EPSILON;
    }

    public float getValue() {
        return value;
    }

    public float getVelocity() {
        return velocity;
    }

    public void setStiffness(float stiffness) {
        this.stiffness = clampStiffness(stiffness);
    }

    public void setDamping(float damping) {
        this.damping = clampDamping(damping);
    }
}
