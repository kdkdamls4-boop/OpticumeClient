package dev.opticumeclient.client.render;

/**
 * Zero-allocation nanosecond-precision tween driven directly by {@link Easing}
 * (no boxed Function allocations) with optional delayed start.
 */
public final class UiTween {
    private float startValue;
    private float targetValue;
    private float durationSec;
    private long startNs;
    private Easing easing;

    public UiTween() {
        this(0.0f, 0.25f, Easing.EASE_OUT_QUINT);
    }

    public UiTween(float initialValue) {
        this(initialValue, 0.25f, Easing.EASE_OUT_QUINT);
    }

    public UiTween(float initialValue, float durationSec, Easing easing) {
        float safeInit = Float.isFinite(initialValue) ? initialValue : 0.0f;
        this.startValue = safeInit;
        this.targetValue = safeInit;
        this.durationSec = sanitizeDuration(durationSec);
        this.easing = easing != null ? easing : Easing.LINEAR;
        this.startNs = 0L;
    }

    private static float sanitizeDuration(float durationSec) {
        return Float.isFinite(durationSec) ? Math.max(0.0f, durationSec) : 0.0f;
    }

    public void setImmediate(float value) {
        float safeVal = Float.isFinite(value) ? value : (Float.isFinite(this.targetValue) ? this.targetValue : 0.0f);
        this.startValue = safeVal;
        this.targetValue = safeVal;
        this.startNs = 0L;
    }

    public void to(float target) {
        to(target, this.durationSec, this.easing, System.nanoTime());
    }

    public void to(float target, float durationSec, Easing easing) {
        to(target, durationSec, easing, System.nanoTime());
    }

    public void to(float target, float durationSec, Easing easing, long nowNs) {
        toDelayed(0.0f, target, durationSec, easing, nowNs);
    }

    public void toDelayed(float delaySec, float target) {
        toDelayed(delaySec, target, this.durationSec, this.easing, System.nanoTime());
    }

    public void toDelayed(float delaySec, float target, float durationSec, Easing easing, long nowNs) {
        float current = get(nowNs);
        this.startValue = Float.isFinite(current) ? current : 0.0f;
        if (Float.isFinite(target)) {
            this.targetValue = target;
        } else if (!Float.isFinite(this.targetValue)) {
            this.targetValue = this.startValue;
        }
        this.durationSec = sanitizeDuration(durationSec);
        this.easing = easing != null ? easing : Easing.LINEAR;
        double safeDelay = (Float.isFinite(delaySec) && delaySec > 0.0f) ? Math.min(delaySec, 1_000_000.0) : 0.0;
        long delayNs = safeDelay > 0.0 ? Math.round(safeDelay * 1_000_000_000.0) : 0L;
        this.startNs = nowNs > Long.MAX_VALUE - delayNs ? Long.MAX_VALUE : nowNs + delayNs;
    }

    public float get() {
        return get(System.nanoTime());
    }

    public float get(long nowNs) {
        float safeTarget = Float.isFinite(targetValue) ? targetValue : 0.0f;
        float safeStart = Float.isFinite(startValue) ? startValue : safeTarget;
        if (safeStart == safeTarget || !Float.isFinite(durationSec) || durationSec <= 0.0f) {
            return safeTarget;
        }
        if (nowNs <= startNs) {
            return safeStart;
        }
        double elapsedSec = (nowNs - startNs) / 1_000_000_000.0;
        if (elapsedSec >= durationSec) {
            return safeTarget;
        }
        float raw = (float) (elapsedSec / durationSec);
        float progress = raw <= 0.0f ? 0.0f : (raw >= 1.0f ? 1.0f : raw);
        float out = safeStart + (safeTarget - safeStart) * easing.apply(progress);
        return Float.isFinite(out) ? out : safeTarget;
    }

    public boolean isFinished() {
        return isFinished(System.nanoTime());
    }

    public boolean isFinished(long nowNs) {
        if (startValue == targetValue || !Float.isFinite(durationSec) || durationSec <= 0.0f) {
            return true;
        }
        if (nowNs < startNs) {
            return false;
        }
        double elapsedSec = (nowNs - startNs) / 1_000_000_000.0;
        return elapsedSec >= durationSec;
    }

    public float getTarget() {
        return targetValue;
    }

    public void setDuration(float durationSec) {
        this.durationSec = sanitizeDuration(durationSec);
    }

    public void setEasing(Easing easing) {
        this.easing = easing != null ? easing : Easing.LINEAR;
    }
}
