package dev.opticumeclient.client.combat.neuro;

import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaConfig;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaGuard;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedReader;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Records manual mouse combat aim trajectories vs nearest combat target into
 * <gameDir>/opticumeclient/neuro/*.csv for training and evaluating GruRotationModel.
 */
public final class NeuroDatasetRecorder {
    public static final int MAX_SAMPLES = 64_000;

    public record Sample(float errYaw, float errPitch, float dist, float velHoriz, float hurtFrac,
                         float humanStepYaw, float humanStepPitch, boolean sessionStart) {
        public Sample(float errYaw, float errPitch, float dist, float velHoriz, float hurtFrac,
                      float humanStepYaw, float humanStepPitch) {
            this(errYaw, errPitch, dist, velHoriz, hurtFrac, humanStepYaw, humanStepPitch, false);
        }
    }

    public record DatasetInfo(String name, int sampleCount, int sessionCount, long fileSizeBytes, long lastModifiedMs) {
    }

    public record DatasetReadReport(List<Sample> samples, int totalLines, int validSamples, int corruptedLines,
                                    int sessionCount, int outlierSamples, float pitchCoverageFrac) {
    }

    public record MergeResult(boolean success, String targetName, int totalSamples, int sessionCount,
                              int skippedLines, boolean truncated, String message) {
    }

    private record PreObservation(int targetId, float errYaw, float errPitch, float dist, float velHoriz, float hurtFrac) {
    }

    private static final NeuroDatasetRecorder INSTANCE = new NeuroDatasetRecorder();
    private static final ExecutorService SAVE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "opticume-neuro-dataset-io");
        t.setDaemon(true);
        return t;
    });

    private static final long DATASET_CACHE_TTL_MS = 2500L;

    private volatile boolean recording = false;
    private final List<Sample> buffer = new ArrayList<>();
    private float prevYaw = Float.NaN;
    private float prevPitch = Float.NaN;
    private boolean pendingSessionStart = false;
    private PreObservation pendingObs = null;
    private int pendingSaveCount = 0;
    private File neuroDir;
    private File datasetFile;
    private String cachedGameDirPath;
    private List<String> cachedDatasetNames = List.of();
    private List<DatasetInfo> cachedDatasetInfos = List.of();
    private long cachedDatasetScanMs = 0L;
    private boolean datasetCacheDirty = true;

    private NeuroDatasetRecorder() {
    }

    public static NeuroDatasetRecorder getInstance() {
        return INSTANCE;
    }

    public synchronized void resetForTests() {
        recording = false;
        pendingObs = null;
        pendingSaveCount = 0;
        pendingSessionStart = false;
        flushIoExecutor();
        buffer.clear();
        prevYaw = Float.NaN;
        prevPitch = Float.NaN;
        neuroDir = null;
        datasetFile = null;
        cachedGameDirPath = null;
        cachedDatasetNames = List.of();
        cachedDatasetInfos = List.of();
        cachedDatasetScanMs = 0L;
        datasetCacheDirty = true;
    }

    public synchronized File getNeuroDirectory() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (neuroDir == null || !resolvedPath.equals(cachedGameDirPath)) {
            cachedGameDirPath = resolvedPath;
            neuroDir = new File(gameDir, "opticumeclient/neuro");
            datasetFile = null;
            buffer.clear();
            datasetCacheDirty = true;
        }
        if (!neuroDir.exists()) {
            neuroDir.mkdirs();
        }
        return neuroDir;
    }

    private void ensureFile() {
        if (datasetFile != null) return;
        File dir = getNeuroDirectory();
        datasetFile = new File(dir, "dataset.csv");
        loadFromDisk();
    }

    public static String sanitizeDatasetName(String rawName) {
        if (rawName == null) return null;
        String trimmed = rawName.trim();
        if (trimmed.isEmpty() || trimmed.indexOf('\0') >= 0
                || trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains(":")) {
            return null;
        }
        String stem = trimmed.toLowerCase(Locale.ROOT).endsWith(".csv")
                ? trimmed.substring(0, trimmed.length() - 4)
                : trimmed;
        if (stem.isEmpty() || stem.length() > 48 || ".".equals(stem) || "..".equals(stem)
                || !stem.matches("^[A-Za-z0-9._-]+$")) {
            return null;
        }
        return stem + ".csv";
    }

    private File resolveDatasetFile(String rawName) {
        String clean = sanitizeDatasetName(rawName);
        if (clean == null) return null;
        File dir = getNeuroDirectory();
        Path base = dir.toPath().toAbsolutePath().normalize();
        Path resolved = base.resolve(clean).normalize();
        if (!resolved.startsWith(base) || !base.equals(resolved.getParent())) {
            return null;
        }
        return resolved.toFile();
    }

    private static void flushIoExecutor() {
        try {
            SAVE_EXECUTOR.submit(() -> {}).get(2, TimeUnit.SECONDS);
        } catch (Throwable ignored) {
        }
    }

    public synchronized String getActiveDatasetName() {
        ensureFile();
        return datasetFile != null ? datasetFile.getName() : "dataset.csv";
    }

    public synchronized void invalidateDatasetCache() {
        datasetCacheDirty = true;
    }

    public synchronized List<String> listDatasets() {
        refreshDatasetCacheIfNeeded();
        return cachedDatasetNames;
    }

    public synchronized List<DatasetInfo> listDatasetInfos() {
        refreshDatasetCacheIfNeeded();
        return cachedDatasetInfos;
    }

    private void refreshDatasetCacheIfNeeded() {
        ensureFile();
        long now = System.currentTimeMillis();
        if (!datasetCacheDirty && (now - cachedDatasetScanMs) < DATASET_CACHE_TTL_MS) {
            return;
        }
        File dir = getNeuroDirectory();
        List<String> names = new ArrayList<>();
        List<DatasetInfo> infos = new ArrayList<>();
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".csv"));
        if (files != null) {
            List<File> fileList = new ArrayList<>();
            for (File f : files) {
                if (f.isFile()) {
                    fileList.add(f);
                }
            }
            fileList.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName()));
            for (File f : fileList) {
                names.add(f.getName());
                infos.add(scanDatasetInfoStreaming(f));
            }
        }
        cachedDatasetNames = Collections.unmodifiableList(names);
        cachedDatasetInfos = Collections.unmodifiableList(infos);
        cachedDatasetScanMs = now;
        datasetCacheDirty = false;
    }

    private static DatasetInfo scanDatasetInfoStreaming(File file) {
        int sampleCount = 0;
        int sessionCount = 0;
        boolean nextSessionStart = false;
        try (BufferedReader br = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                if (trimmed.startsWith("#")) {
                    if (trimmed.startsWith("#SESSION") || trimmed.startsWith("#BREAK")) {
                        nextSessionStart = true;
                    }
                    continue;
                }
                if (parseValidSample(trimmed, false) != null) {
                    if (sampleCount == 0 || nextSessionStart) {
                        sessionCount++;
                        nextSessionStart = false;
                    }
                    sampleCount++;
                }
            }
        } catch (Throwable ignored) {
        }
        return new DatasetInfo(file.getName(), sampleCount, sessionCount, file.length(), file.lastModified());
    }

    public synchronized boolean selectDataset(String name) {
        ensureFile();
        File target = resolveDatasetFile(name);
        if (target == null || !target.isFile()) {
            return false;
        }
        if (target.equals(datasetFile)) {
            if (buffer.isEmpty() && target.length() > 0L) {
                loadFromDisk();
                datasetCacheDirty = true;
            }
            return true;
        }
        recording = false;
        pendingObs = null;
        pendingSaveCount = 0;
        pendingSessionStart = false;
        flushIoExecutor();
        if (datasetFile != null && !buffer.isEmpty()) {
            writeSnapshotToDisk(datasetFile, new ArrayList<>(buffer), null);
        }
        datasetFile = target;
        buffer.clear();
        loadFromDisk();
        datasetCacheDirty = true;
        return true;
    }

    public synchronized boolean createDataset(String rawName) {
        ensureFile();
        File target = resolveDatasetFile(rawName);
        if (target == null || target.exists()) {
            return false;
        }
        recording = false;
        pendingObs = null;
        pendingSaveCount = 0;
        pendingSessionStart = false;
        flushIoExecutor();
        if (datasetFile != null && !buffer.isEmpty()) {
            writeSnapshotToDisk(datasetFile, new ArrayList<>(buffer), null);
        }
        try {
            AtomicFileWriter.writeUtf8(target, w -> {});
        } catch (Throwable t) {
            return false;
        }
        datasetFile = target;
        buffer.clear();
        datasetCacheDirty = true;
        return true;
    }

    public synchronized boolean deleteDataset(String name) {
        return deleteDatasets(Collections.singletonList(name)) > 0;
    }

    public synchronized int deleteDatasets(Collection<String> names) {
        ensureFile();
        if (names == null || names.isEmpty()) {
            return 0;
        }
        Set<File> targets = new LinkedHashSet<>();
        for (String name : names) {
            File target = resolveDatasetFile(name);
            if (target != null && target.isFile()) {
                targets.add(target);
            }
        }
        if (targets.isEmpty()) {
            return 0;
        }

        boolean deletingActive = datasetFile != null && targets.contains(datasetFile);
        if (deletingActive) {
            recording = false;
            pendingObs = null;
            pendingSaveCount = 0;
            pendingSessionStart = false;
            buffer.clear();
        }
        flushIoExecutor();

        int deleted = 0;
        for (File target : targets) {
            try {
                if (Files.deleteIfExists(target.toPath())) {
                    deleted++;
                }
            } catch (Throwable ignored) {
            }
        }
        if (deleted > 0) {
            datasetCacheDirty = true;
        }

        if (deletingActive) {
            List<String> remaining = listDatasets();
            if (!remaining.isEmpty()) {
                File next = resolveDatasetFile(remaining.get(0));
                datasetFile = next != null ? next : new File(getNeuroDirectory(), "dataset.csv");
            } else {
                datasetFile = new File(getNeuroDirectory(), "dataset.csv");
            }
            buffer.clear();
            loadFromDisk();
        }
        return deleted;
    }

    public synchronized int trimLastSamples(int count) {
        ensureFile();
        if (count <= 0 || buffer.isEmpty()) {
            return 0;
        }
        int remove = Math.min(count, buffer.size());
        int keep = buffer.size() - remove;
        buffer.subList(keep, buffer.size()).clear();
        pendingObs = null;
        pendingSaveCount = 0;
        flushIoExecutor();
        if (datasetFile != null) {
            writeSnapshotToDisk(datasetFile, new ArrayList<>(buffer), null);
        }
        datasetCacheDirty = true;
        return remove;
    }

    public synchronized MergeResult mergeDatasets(List<String> sourceNames, String targetName, boolean deleteSources) {
        ensureFile();
        if (sourceNames == null || sourceNames.size() < 2) {
            return new MergeResult(false, "", 0, 0, 0, false, "Select at least 2 datasets to merge");
        }

        List<File> sourceFiles = new ArrayList<>();
        List<String> sourceLabels = new ArrayList<>();
        Set<File> seen = new LinkedHashSet<>();
        for (String rawSrc : sourceNames) {
            File src = resolveDatasetFile(rawSrc);
            if (src == null || !src.isFile()) {
                return new MergeResult(false, "", 0, 0, 0, false, "Missing or invalid dataset: " + rawSrc);
            }
            if (seen.add(src)) {
                sourceFiles.add(src);
                sourceLabels.add(src.getName());
            }
        }
        if (sourceFiles.size() < 2) {
            return new MergeResult(false, "", 0, 0, 0, false, "Need at least 2 distinct datasets to merge");
        }

        String resolvedTargetName;
        if (targetName == null || targetName.isBlank()) {
            resolvedTargetName = generateNextMergedName();
        } else {
            resolvedTargetName = sanitizeDatasetName(targetName);
        }
        File targetFile = resolvedTargetName != null ? resolveDatasetFile(resolvedTargetName) : null;
        if (targetFile == null) {
            return new MergeResult(false, "", 0, 0, 0, false, "Invalid target dataset name");
        }

        boolean activeAffected = datasetFile != null && (seen.contains(datasetFile) || targetFile.equals(datasetFile));
        if (activeAffected) {
            recording = false;
            pendingObs = null;
            pendingSaveCount = 0;
            pendingSessionStart = false;
            flushIoExecutor();
            if (datasetFile != null && !buffer.isEmpty()) {
                writeSnapshotToDisk(datasetFile, new ArrayList<>(buffer), null);
            }
        } else {
            flushIoExecutor();
        }

        List<Sample> merged = new ArrayList<>();
        List<String> sectionHeaders = new ArrayList<>();
        int skippedLines = 0;
        int sessions = 0;

        for (File srcFile : sourceFiles) {
            DatasetReadReport report = readSamplesWithReport(srcFile);
            skippedLines += report.corruptedLines();
            List<Sample> srcSamples = report.samples();
            if (srcSamples.isEmpty()) {
                continue;
            }
            for (int i = 0; i < srcSamples.size(); i++) {
                Sample s = srcSamples.get(i);
                boolean isBoundary = (i == 0) || s.sessionStart();
                if (isBoundary) {
                    sessions++;
                    sectionHeaders.add(i == 0 ? srcFile.getName() : (srcFile.getName() + "#seg" + (i + 1)));
                } else {
                    sectionHeaders.add(null);
                }
                merged.add(new Sample(
                        s.errYaw(), s.errPitch(), s.dist(), s.velHoriz(), s.hurtFrac(),
                        s.humanStepYaw(), s.humanStepPitch(), isBoundary
                ));
            }
        }

        if (merged.isEmpty()) {
            return new MergeResult(false, targetFile.getName(), 0, 0, skippedLines, false, "No valid samples in selected datasets");
        }

        boolean truncated = false;
        if (merged.size() > MAX_SAMPLES) {
            int drop = merged.size() - MAX_SAMPLES;
            merged.subList(0, drop).clear();
            sectionHeaders.subList(0, drop).clear();
            Sample first = merged.get(0);
            if (!first.sessionStart()) {
                merged.set(0, new Sample(
                        first.errYaw(), first.errPitch(), first.dist(), first.velHoriz(),
                        first.hurtFrac(), first.humanStepYaw(), first.humanStepPitch(), true
                ));
                sectionHeaders.set(0, "trimmed_head");
            }
            sessions = 0;
            for (Sample s : merged) {
                if (s.sessionStart()) sessions++;
            }
            truncated = true;
        }

        String metaLine = "#META schema=1 sources=" + String.join(",", sourceLabels)
                + " mergedAt=" + System.currentTimeMillis();
        if (!writeMergedToDisk(targetFile, metaLine, merged, sectionHeaders)) {
            return new MergeResult(false, targetFile.getName(), 0, 0, skippedLines, truncated, "Failed to write merged file");
        }

        if (deleteSources) {
            for (File srcFile : sourceFiles) {
                if (!srcFile.equals(targetFile)) {
                    try {
                        Files.deleteIfExists(srcFile.toPath());
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        datasetFile = targetFile;
        buffer.clear();
        buffer.addAll(merged);
        datasetCacheDirty = true;

        String msg = "Merged " + merged.size() + " samples (" + sessions + " sessions)";
        if (truncated) msg += " [truncated to " + MAX_SAMPLES + "]";
        return new MergeResult(true, targetFile.getName(), merged.size(), sessions, skippedLines, truncated, msg);
    }

    private String generateNextMergedName() {
        File dir = getNeuroDirectory();
        for (int idx = 1; idx < 10_000; idx++) {
            String candidate = "merged_" + idx + ".csv";
            if (!new File(dir, candidate).exists()) {
                return candidate;
            }
        }
        return "merged_" + System.currentTimeMillis() + ".csv";
    }

    public synchronized DatasetReadReport readDatasetReport(String name) {
        ensureFile();
        File target;
        if (name == null || name.isBlank()) {
            target = datasetFile;
            if (target == null) {
                return new DatasetReadReport(List.of(), 0, 0, 0, 0, 0, 0.0f);
            }
            if (!buffer.isEmpty()) {
                return summarizeInMemory(buffer);
            }
        } else {
            target = resolveDatasetFile(name);
            if (target == null || !target.isFile()) {
                return new DatasetReadReport(List.of(), 0, 0, 0, 0, 0, 0.0f);
            }
            if (target.equals(datasetFile) && !buffer.isEmpty()) {
                return summarizeInMemory(buffer);
            }
        }
        return readSamplesWithReport(target);
    }

    private static DatasetReadReport summarizeInMemory(List<Sample> list) {
        int sessions = 0;
        int outliers = 0;
        int pitchActive = 0;
        for (int i = 0; i < list.size(); i++) {
            Sample s = list.get(i);
            if (i == 0 || s.sessionStart()) sessions++;
            if (Math.abs(s.humanStepYaw()) > 60.0f || Math.abs(s.humanStepPitch()) > 45.0f) outliers++;
            if (Math.abs(s.errPitch()) >= 4.0f) pitchActive++;
        }
        float pitchCov = list.isEmpty() ? 0.0f : (float) pitchActive / list.size();
        return new DatasetReadReport(Collections.unmodifiableList(new ArrayList<>(list)),
                list.size(), list.size(), 0, sessions, outliers, pitchCov);
    }

    public static DatasetReadReport readSamplesWithReport(File file) {
        if (file == null || !file.isFile()) {
            return new DatasetReadReport(List.of(), 0, 0, 0, 0, 0, 0.0f);
        }
        List<Sample> samples = new ArrayList<>();
        int totalLines = 0;
        int corrupted = 0;
        int sessions = 0;
        int outliers = 0;
        int pitchActive = 0;
        boolean nextSessionStart = false;

        try (BufferedReader br = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                if (trimmed.startsWith("#")) {
                    if (trimmed.startsWith("#SESSION") || trimmed.startsWith("#BREAK")) {
                        nextSessionStart = true;
                    }
                    continue;
                }
                totalLines++;
                Sample s = parseValidSample(trimmed, nextSessionStart);
                if (s == null) {
                    corrupted++;
                    continue;
                }
                if (samples.isEmpty() || nextSessionStart) {
                    sessions++;
                }
                nextSessionStart = false;
                if (Math.abs(s.humanStepYaw()) > 60.0f || Math.abs(s.humanStepPitch()) > 45.0f) {
                    outliers++;
                }
                if (Math.abs(s.errPitch()) >= 4.0f) {
                    pitchActive++;
                }
                samples.add(s);
            }
        } catch (Throwable ignored) {
        }
        float pitchCov = samples.isEmpty() ? 0.0f : (float) pitchActive / samples.size();
        return new DatasetReadReport(Collections.unmodifiableList(samples),
                totalLines, samples.size(), corrupted, sessions, outliers, pitchCov);
    }

    private static Sample parseValidSample(String trimmed, boolean sessionStart) {
        String[] p = trimmed.split(",");
        if (p.length != 7) return null;
        try {
            float v0 = Float.parseFloat(p[0].trim());
            float v1 = Float.parseFloat(p[1].trim());
            float v2 = Float.parseFloat(p[2].trim());
            float v3 = Float.parseFloat(p[3].trim());
            float v4 = Float.parseFloat(p[4].trim());
            float v5 = Float.parseFloat(p[5].trim());
            float v6 = Float.parseFloat(p[6].trim());
            if (!Float.isFinite(v0) || !Float.isFinite(v1) || !Float.isFinite(v2) || !Float.isFinite(v3)
                    || !Float.isFinite(v4) || !Float.isFinite(v5) || !Float.isFinite(v6)) {
                return null;
            }
            if (Math.abs(v0) > 180.0f || Math.abs(v1) > 90.0f
                    || v2 < 0.0f || v2 > 16.0f
                    || v3 < 0.0f || v3 > 10.0f
                    || v4 < 0.0f || v4 > 1.0f
                    || Math.abs(v5) > 180.0f || Math.abs(v6) > 180.0f) {
                return null;
            }
            return new Sample(v0, v1, v2, v3, v4, v5, v6, sessionStart);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public boolean isRecording() {
        return recording;
    }

    public synchronized void startRecording() {
        ensureFile();
        recording = true;
        prevYaw = Float.NaN;
        prevPitch = Float.NaN;
        pendingObs = null;
        pendingSessionStart = !buffer.isEmpty();
    }

    public synchronized void stopRecording() {
        recording = false;
        pendingObs = null;
        pendingSaveCount = 0;
        pendingSessionStart = false;
        enqueueSnapshotSave();
    }

    public synchronized int getSampleCount() {
        ensureFile();
        return buffer.size();
    }

    public synchronized List<Sample> getSamples() {
        ensureFile();
        return Collections.unmodifiableList(new ArrayList<>(buffer));
    }

    public synchronized void clear() {
        ensureFile();
        buffer.clear();
        pendingObs = null;
        pendingSaveCount = 0;
        prevYaw = Float.NaN;
        prevPitch = Float.NaN;
        pendingSessionStart = recording;
        flushIoExecutor();
        File target = datasetFile;
        if (target != null) {
            try {
                AtomicFileWriter.writeUtf8(target, w -> {});
            } catch (Throwable t) {
                System.err.println("[OpticumeClient] Failed to clear neuro dataset: " + t.getMessage());
            }
        }
        datasetCacheDirty = true;
    }

    public synchronized void onTick() {
        if (!recording) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            prevYaw = Float.NaN;
            pendingObs = null;
            return;
        }
        float curYaw = mc.player.getYRot();
        float curPitch = mc.player.getXRot();
        LivingEntity nearest = findNearestTarget(mc);

        if (!Float.isNaN(prevYaw) && pendingObs != null) {
            float dYaw = Mth.wrapDegrees(curYaw - prevYaw);
            float dPitch = curPitch - prevPitch;
            if ((Math.abs(dYaw) >= 0.05f || Math.abs(dPitch) >= 0.05f)
                    && nearest != null && nearest.getId() == pendingObs.targetId()) {
                if (buffer.size() >= MAX_SAMPLES) {
                    buffer.remove(0);
                }
                buffer.add(new Sample(
                        pendingObs.errYaw(), pendingObs.errPitch(),
                        pendingObs.dist(), pendingObs.velHoriz(), pendingObs.hurtFrac(),
                        dYaw, dPitch, pendingSessionStart
                ));
                pendingSessionStart = false;
                pendingSaveCount++;
                if (pendingSaveCount >= 40) {
                    pendingSaveCount = 0;
                    enqueueSnapshotSave();
                }
            }
        }

        prevYaw = curYaw;
        prevPitch = curPitch;

        if (nearest == null) {
            pendingObs = null;
            return;
        }

        Vec3 eyes = mc.player.getEyePosition();
        Vec3 targetCenter = nearest.position().add(0.0, nearest.getBbHeight() * 0.6, 0.0);
        Vec3 diff = targetCenter.subtract(eyes);
        double horiz = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float targetYaw = (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0);
        float targetPitch = (float) -Math.toDegrees(Math.atan2(diff.y, horiz));

        float errYaw = Mth.wrapDegrees(targetYaw - curYaw);
        float errPitch = Mth.clamp(targetPitch - curPitch, -90.0f, 90.0f);
        float dist = (float) eyes.distanceTo(targetCenter);
        Vec3 vel = nearest.getDeltaMovement();
        float velH = (float) Math.hypot(vel.x, vel.z);
        float hurt = nearest.hurtTime > 0 ? Math.min(1.0f, nearest.hurtTime / 10.0f) : 0.0f;
        pendingObs = new PreObservation(nearest.getId(), errYaw, errPitch, dist, velH, hurt);
    }

    private static LivingEntity findNearestTarget(Minecraft mc) {
        LivingEntity best = null;
        double bestDistSq = 36.0;
        boolean inSpArena = NeuroArenaGuard.isSingleplayerWorld(mc) && NeuroArenaConfig.getActiveBotUuid() != null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || e == mc.player || !le.isAlive()) continue;
            double d = mc.player.distanceToSqr(le);
            if (inSpArena && NeuroArenaConfig.isActiveArenaBot(le) && d < 36.0) {
                return le;
            }
            if (d < bestDistSq) {
                bestDistSq = d;
                best = le;
            }
        }
        return best;
    }

    private void loadFromDisk() {
        if (datasetFile == null || !datasetFile.exists()) return;
        DatasetReadReport report = readSamplesWithReport(datasetFile);
        buffer.clear();
        List<Sample> loaded = report.samples();
        if (loaded.size() > MAX_SAMPLES) {
            buffer.addAll(loaded.subList(loaded.size() - MAX_SAMPLES, loaded.size()));
        } else {
            buffer.addAll(loaded);
        }
    }

    private void enqueueSnapshotSave() {
        if (datasetFile == null) return;
        final File target = datasetFile;
        final List<Sample> snapshot = new ArrayList<>(buffer);
        SAVE_EXECUTOR.execute(() -> {
            writeSnapshotToDisk(target, snapshot, null);
            invalidateDatasetCache();
        });
    }

    private static void writeSnapshotToDisk(File target, List<Sample> snapshot, String metaHeader) {
        if (target == null) return;
        boolean hasSessionMarkers = false;
        for (Sample s : snapshot) {
            if (s.sessionStart()) {
                hasSessionMarkers = true;
                break;
            }
        }
        final boolean writeMeta = hasSessionMarkers || metaHeader != null;
        try {
            AtomicFileWriter.writeUtf8(target, bw -> {
                if (writeMeta) {
                    bw.write(metaHeader != null ? metaHeader : ("#META schema=1 samples=" + snapshot.size()));
                    bw.newLine();
                }
                int seg = 0;
                for (Sample s : snapshot) {
                    if (s.sessionStart()) {
                        seg++;
                        bw.write("#SESSION seg_" + seg);
                        bw.newLine();
                    }
                    bw.write(String.format(Locale.US, "%.4f,%.4f,%.3f,%.4f,%.3f,%.4f,%.4f%n",
                            s.errYaw(), s.errPitch(), s.dist(), s.velHoriz(), s.hurtFrac(), s.humanStepYaw(), s.humanStepPitch()));
                }
            });
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to save neuro dataset: " + t.getMessage());
        }
    }

    private static boolean writeMergedToDisk(File target, String metaHeader, List<Sample> merged, List<String> sectionHeaders) {
        try {
            AtomicFileWriter.writeUtf8(target, bw -> {
                bw.write(metaHeader);
                bw.newLine();
                for (int i = 0; i < merged.size(); i++) {
                    Sample s = merged.get(i);
                    String label = i < sectionHeaders.size() ? sectionHeaders.get(i) : null;
                    if (s.sessionStart()) {
                        bw.write("#SESSION " + (label != null ? label : "seg_" + (i + 1)));
                        bw.newLine();
                    }
                    bw.write(String.format(Locale.US, "%.4f,%.4f,%.3f,%.4f,%.3f,%.4f,%.4f%n",
                            s.errYaw(), s.errPitch(), s.dist(), s.velHoriz(), s.hurtFrac(), s.humanStepYaw(), s.humanStepPitch()));
                }
            });
            return true;
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to write merged neuro dataset: " + t.getMessage());
            return false;
        }
    }
}
