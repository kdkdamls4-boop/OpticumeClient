package dev.opticumeclient.client.gui;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java dirty-versioned filter &amp; sort cache for {@link ClickGuiModuleGrid}.
 * Eliminates repeated list allocations and sorting across multiple queries per frame.
 */
public final class ModuleGridFilterCache {
    public enum Scope {
        ALL_MODULES,
        FAVORITES,
        CATEGORY
    }

    private static final Comparator<Module> NAME_COMPARATOR =
            Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER);

    private final List<Module> cached = new ArrayList<>();
    private final List<Module> unmodifiableView = Collections.unmodifiableList(cached);

    private boolean valid = false;
    private Scope lastScope;
    private Category lastCategory;
    private boolean lastBoundOnly;
    private long lastFavoritesVersion;
    private long lastBindVersion;
    private int lastModuleCount;
    private List<Module> lastSourceRef;
    private int recomputeCount = 0;

    public List<Module> getFiltered(
            List<Module> allModules,
            Scope scope,
            Category category,
            boolean boundOnly,
            Set<String> favorites,
            long favoritesVersion,
            long bindVersion
    ) {
        if (allModules == null || scope == null) {
            return Collections.emptyList();
        }

        boolean sameSource = (allModules == lastSourceRef && allModules.size() == lastModuleCount);
        boolean sameKey = valid
                && sameSource
                && scope == lastScope
                && (scope != Scope.CATEGORY || category == lastCategory)
                && boundOnly == lastBoundOnly
                && (!boundOnly || bindVersion == lastBindVersion)
                && (scope != Scope.FAVORITES || favoritesVersion == lastFavoritesVersion);

        if (sameKey) {
            return unmodifiableView;
        }

        cached.clear();
        for (int i = 0, n = allModules.size(); i < n; i++) {
            Module m = allModules.get(i);
            if (m == null) continue;
            if (boundOnly && m.getKeyBind() <= 0) continue;
            if (scope == Scope.FAVORITES && (favorites == null || !favorites.contains(m.getName()))) continue;
            if (scope == Scope.CATEGORY && m.getCategory() != category) continue;
            cached.add(m);
        }
        if (scope == Scope.ALL_MODULES || scope == Scope.FAVORITES) {
            cached.sort(NAME_COMPARATOR);
        }

        lastSourceRef = allModules;
        lastModuleCount = allModules.size();
        lastScope = scope;
        lastCategory = category;
        lastBoundOnly = boundOnly;
        lastFavoritesVersion = favoritesVersion;
        lastBindVersion = bindVersion;
        valid = true;
        recomputeCount++;
        return unmodifiableView;
    }

    public void invalidate() {
        valid = false;
    }

    public int getRecomputeCount() {
        return recomputeCount;
    }
}
