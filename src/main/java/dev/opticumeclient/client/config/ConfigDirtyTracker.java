package dev.opticumeclient.client.config;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Hybrid O(1) + canonical JSON diff dirty tracker for the active configuration.
 * <p>
 * Layer 1 increments {@link #mutationRevision} in O(1) on real user/runtime mutations outside
 * {@link #suppressScope()}. Layer 2 lazily compares canonical {@link ConfigSerializer} JSON
 * against {@link #lastCleanJson} and caches the result per revision so reverting a change
 * automatically clears the dirty indicator.
 */
public final class ConfigDirtyTracker {
    private static final ConfigDirtyTracker INSTANCE = new ConfigDirtyTracker();

    private final AtomicLong mutationRevision = new AtomicLong(0L);
    private final ThreadLocal<Integer> suppressDepth = ThreadLocal.withInitial(() -> 0);

    private volatile long cleanRevision = 0L;
    private volatile String lastCleanJson = null;
    private volatile long cachedEvalRevision = -1L;
    private volatile boolean cachedDirtyResult = false;
    private volatile long lastModifiedEpochMs = 0L;

    public static final class SuppressScope implements AutoCloseable {
        private final ConfigDirtyTracker tracker;
        private boolean closed = false;

        private SuppressScope(ConfigDirtyTracker tracker) {
            this.tracker = tracker;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            int next = tracker.suppressDepth.get() - 1;
            if (next <= 0) {
                tracker.suppressDepth.remove();
            } else {
                tracker.suppressDepth.set(next);
            }
        }
    }

    private ConfigDirtyTracker() {
    }

    public static ConfigDirtyTracker getInstance() {
        return INSTANCE;
    }

    public static SuppressScope suppressScope() {
        INSTANCE.suppressDepth.set(INSTANCE.suppressDepth.get() + 1);
        return new SuppressScope(INSTANCE);
    }

    public boolean isSuppressed() {
        return suppressDepth.get() > 0;
    }

    public void markMutated() {
        if (isSuppressed()) {
            return;
        }
        mutationRevision.incrementAndGet();
        lastModifiedEpochMs = System.currentTimeMillis();
    }

    /**
     * Advances mutation revision even while inside a suppress scope (used after restoring recovery
     * payloads so {@link #isDirty()} evaluates live state against the clean disk baseline).
     */
    public void forceDirtyCheckBump() {
        mutationRevision.incrementAndGet();
        lastModifiedEpochMs = System.currentTimeMillis();
    }

    public long getMutationRevision() {
        return mutationRevision.get();
    }

    public long getCleanRevision() {
        return cleanRevision;
    }

    public long getLastModifiedEpochMs() {
        return lastModifiedEpochMs;
    }

    public synchronized void markCleanCurrentState() {
        String canonical = serializeCanonical();
        long rev = mutationRevision.get();
        this.lastCleanJson = canonical;
        this.cleanRevision = rev;
        this.cachedEvalRevision = rev;
        this.cachedDirtyResult = false;
    }

    public boolean isDirty() {
        if (!ConfigManager.getInstance().isInitialized()) {
            return false;
        }
        long rev = mutationRevision.get();
        if (rev == cleanRevision || lastCleanJson == null) {
            return false;
        }
        if (cachedEvalRevision == rev) {
            return cachedDirtyResult;
        }
        synchronized (this) {
            long rev2 = mutationRevision.get();
            if (rev2 == cleanRevision || lastCleanJson == null) {
                return false;
            }
            if (cachedEvalRevision == rev2) {
                return cachedDirtyResult;
            }
            String current = serializeCanonical();
            boolean dirty = !lastCleanJson.equals(current);
            cachedEvalRevision = rev2;
            cachedDirtyResult = dirty;
            return dirty;
        }
    }

    public String serializeCanonical() {
        return ConfigSerializer.serializeCurrentState(ConfigManager.CONFIG_FORMAT_VERSION).toString();
    }

    public synchronized void resetForTests() {
        mutationRevision.set(0L);
        cleanRevision = 0L;
        lastCleanJson = null;
        cachedEvalRevision = -1L;
        cachedDirtyResult = false;
        lastModifiedEpochMs = 0L;
        suppressDepth.remove();
    }
}
