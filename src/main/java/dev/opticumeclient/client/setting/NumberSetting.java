package dev.opticumeclient.client.setting;

import java.util.Locale;

public class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;

    private transient double cachedFmtValue = Double.NaN;
    private transient String cachedFmtString = null;
    private transient String displayFormat = null;

    public NumberSetting(String name, String description, double defaultValue, double min, double max, double step) {
        super(name, description, defaultValue);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    public double getMin() {
        return min;
    }

    public double getMax() {
        return max;
    }

    public double getStep() {
        return step;
    }

    public float getFloatValue() {
        return getValue().floatValue();
    }

    public int getIntValue() {
        return getValue().intValue();
    }

    public NumberSetting setDisplayFormat(String fmt) {
        this.displayFormat = fmt;
        this.cachedFmtString = null;
        return this;
    }

    @Override
    public void setValue(Double value) {
        super.setValue(value);
        this.cachedFmtString = null;
    }

    @Override
    public void reset() {
        super.reset();
        this.cachedFmtString = null;
    }

    public void setValueClamped(double val) {
        if (Double.isNaN(val)) {
            return;
        }
        double clamped = Math.max(min, Math.min(max, val));
        double stepped = (step > 0.0 && Double.isFinite(step))
                ? Math.round(clamped / step) * step
                : clamped;
        stepped = Math.max(min, Math.min(max, stepped));
        if (stepped == 0.0) {
            stepped = 0.0; // normalize -0.0 -> +0.0
        }
        setValue(stepped);
    }

    public String getFormattedValue() {
        Double raw = getValue();
        double v = raw != null ? raw : 0.0;
        if (v == 0.0) {
            v = 0.0; // normalize -0.0 -> +0.0
        }
        if (cachedFmtString != null && Double.doubleToLongBits(v) == Double.doubleToLongBits(cachedFmtValue)) {
            return cachedFmtString;
        }
        String formatted = formatNumber(v);
        cachedFmtValue = v;
        cachedFmtString = formatted;
        return formatted;
    }

    private String formatNumber(double v) {
        if (!Double.isFinite(v)) {
            return Double.isNaN(v) ? "NaN" : (v > 0.0 ? "Infinity" : "-Infinity");
        }
        if (displayFormat != null) {
            return String.format(Locale.ROOT, displayFormat, v);
        }
        if (step >= 1.0) {
            return Long.toString(Math.round(v));
        }
        if (step < 0.01) {
            return String.format(Locale.ROOT, "%.3f", v);
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
