package dev.opticumeclient.client.setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Collapsible container setting that groups related child settings in ClickGUI cards
 * while keeping flat JSON serialization compatibility via {@link #collectFlatSettings(List)}.
 */
public class GroupSetting extends Setting<Boolean> {
    private final List<Setting<?>> children = new ArrayList<>();

    public GroupSetting(String name, String description, Setting<?>... children) {
        this(name, description, false, children);
    }

    public GroupSetting(String name, String description, boolean defaultExpanded, Setting<?>... children) {
        super(name, description, defaultExpanded);
        add(children);
    }

    public GroupSetting add(Setting<?>... items) {
        if (items != null) {
            for (Setting<?> s : items) {
                if (s != null && s != this && !children.contains(s)) {
                    children.add(s);
                }
            }
        }
        return this;
    }

    public List<Setting<?>> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public boolean isExpanded() {
        return Boolean.TRUE.equals(getValue());
    }

    public void setExpanded(boolean expanded) {
        setValue(expanded);
    }

    public void toggleExpanded() {
        setExpanded(!isExpanded());
    }

    public boolean hasVisibleChildren() {
        for (int i = 0, n = children.size(); i < n; i++) {
            if (children.get(i).isVisible()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isVisible() {
        return super.isVisible() && hasVisibleChildren();
    }

    @Override
    public void reset() {
        for (int i = 0, n = children.size(); i < n; i++) {
            children.get(i).reset();
        }
    }

    public void collectFlatSettings(List<Setting<?>> out) {
        for (int i = 0, n = children.size(); i < n; i++) {
            Setting<?> child = children.get(i);
            if (child instanceof GroupSetting nested) {
                nested.collectFlatSettings(out);
            } else {
                out.add(child);
            }
        }
    }

    public boolean containsSetting(Setting<?> target) {
        if (target == null) return false;
        for (int i = 0, n = children.size(); i < n; i++) {
            Setting<?> child = children.get(i);
            if (child == target) return true;
            if (child instanceof GroupSetting nested && nested.containsSetting(target)) {
                return true;
            }
        }
        return false;
    }

    public boolean isSettingVisibleInExpandedChain(Setting<?> target) {
        if (target == null || !isVisible() || !isExpanded()) return false;
        for (int i = 0, n = children.size(); i < n; i++) {
            Setting<?> child = children.get(i);
            if (child == target) {
                return child.isVisible();
            }
            if (child instanceof GroupSetting nested && nested.containsSetting(target)) {
                return nested.isSettingVisibleInExpandedChain(target);
            }
        }
        return false;
    }
}
