package dev.opticumeclient.client.setting;

import dev.opticumeclient.client.config.ConfigDirtyTracker;

import java.util.Objects;
import java.util.function.BooleanSupplier;

public abstract class Setting<T> {
    private final String name;
    private final String description;
    private final T defaultValue;
    private T value;
    private BooleanSupplier visibility = () -> true;

    public Setting(String name, String description, T defaultValue) {
        this.name = name;
        this.description = description;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public T getValue() {
        return value;
    }

    public void setValue(T value) {
        if (!Objects.equals(this.value, value)) {
            this.value = value;
            ConfigDirtyTracker.getInstance().markMutated();
        }
    }

    protected final void initMutableValue(T value) {
        this.value = value;
    }

    public void reset() {
        if (!Objects.equals(this.value, defaultValue)) {
            this.value = defaultValue;
            ConfigDirtyTracker.getInstance().markMutated();
        }
    }

    public boolean isVisible() {
        return visibility == null || visibility.getAsBoolean();
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S visibleWhen(BooleanSupplier condition) {
        this.visibility = condition;
        return (S) this;
    }
}
