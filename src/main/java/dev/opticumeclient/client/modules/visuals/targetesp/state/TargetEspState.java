package dev.opticumeclient.client.modules.visuals.targetesp.state;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Random;

/**
 * Mutable per-frame and per-mode runtime state for TargetESP renderers.
 */
public final class TargetEspState {
    private static final Minecraft MC = Minecraft.getInstance();
    public static final Random RANDOM = new Random();

    public static LivingEntity activeTarget;
    public static float fade;
    public static float elapsed;
    public static long lastFrameMs;
    public static String lastMode = "";
    public static int lastFirstColor = -1;
    public static int lastSecondColor = -11486721;

    public static boolean inWorldFrame;
    public static TargetEspFrame deferredFrame;
    public static LivingEntity deferredTarget;
    public static String deferredMode;
    public static int deferredFirstColor;
    public static int deferredSecondColor;
    public static GpuBufferSlice savedProjBuffer;
    public static ProjectionType savedProjType;

    public static String lastGhostType = "";
    public static String lastCrystalType = "";
    public static String lastLightningType = "";

    public static long crystal4LastMs;
    public static float crystal4Fade;
    public static float crystal4HurtAnim;

    public static float jellyHurtAnim;
    public static long jellyHurtStartMs;
    public static int jellyHurtTargetId = Integer.MIN_VALUE;
    public static int jellyLastHurtTime;

    public static final List<Vector3f> crystalOrbitPts = new ArrayList<>();
    public static int crystalOrbitEntityId = Integer.MIN_VALUE;
    public static float crystalOrbitWidth;
    public static float crystalOrbitHeight;

    public static final List<Vector3f> crystalSwarmPts = new ArrayList<>();
    public static int crystalSwarmEntityId = Integer.MIN_VALUE;

    @SuppressWarnings("unchecked")
    public static final LinkedList<Vec3>[] ghostType2Trails = new LinkedList[]{
            new LinkedList<>(), new LinkedList<>(), new LinkedList<>(), new LinkedList<>(), new LinkedList<>()
    };
    public static final List<Ghost4Node> ghostType4Nodes = new ArrayList<>();
    public static double ghostType4Angle;
    public static long ghostType4LastSpawnMs;

    public static final long ghostType5StartMs = System.currentTimeMillis();
    public static float ghostType5HurtAccum;
    public static long ghostType5LastNanos = System.nanoTime();

    public static final LinkedList<Ghost7Node> ghostType7Nodes = new LinkedList<>();
    public static long ghostType7LastSpawnMs;
    public static int ghostType7EntityId = Integer.MIN_VALUE;

    public static float ghostType8Prog = 1.0F;
    public static float ghostType8Anim;
    public static double ghostType8Phase;
    public static boolean ghostType8Triggered;
    public static int ghostType8EntityId = Integer.MIN_VALUE;

    public static final List<Lightning1Arc> lightningType1Arcs = new ArrayList<>();
    public static long lightningType1LastMs;
    public static final List<Lightning2Bolt> lightningType2Bolts = new ArrayList<>();
    public static long lightningType2LastMs;
    public static TextureTarget bloomTarget;

    private TargetEspState() {
    }

    public static boolean hasActiveTarget() {
        return activeTarget != null && fade > 0.01F;
    }

    public static void clearGhostTrails() {
        for (LinkedList<Vec3> trail : ghostType2Trails) {
            trail.clear();
        }
    }

    public static void resetGhostType8() {
        ghostType8Prog = 1.0F;
        ghostType8Anim = 0.0F;
        ghostType8Phase = 0.0;
        ghostType8Triggered = false;
        ghostType8EntityId = Integer.MIN_VALUE;
    }

    public static void resetModeState() {
        elapsed = 0.0F;
        crystalSwarmPts.clear();
        crystalSwarmEntityId = Integer.MIN_VALUE;
        crystalOrbitPts.clear();
        crystalOrbitEntityId = Integer.MIN_VALUE;
        lightningType1Arcs.clear();
        lightningType1LastMs = 0L;
        lightningType2Bolts.clear();
        lightningType2LastMs = 0L;
        clearGhostTrails();
        ghostType4Nodes.clear();
        ghostType4Angle = 0.0;
        lastGhostType = "";
        lastCrystalType = "";
        lastLightningType = "";
        ghostType7Nodes.clear();
        ghostType7LastSpawnMs = 0L;
        ghostType7EntityId = Integer.MIN_VALUE;
        resetGhostType8();
    }

    public static void releaseAll() {
        crystal4LastMs = 0L;
        crystal4Fade = 0.0F;
        crystal4HurtAnim = 0.0F;
        activeTarget = null;
        fade = 0.0F;
        lastFrameMs = 0L;
        lastMode = "";
        resetModeState();
        if (bloomTarget != null) {
            bloomTarget.destroyBuffers();
            bloomTarget = null;
        }
    }

    public static TextureTarget getOrCreateBloomTarget(int width, int height) {
        if (bloomTarget == null) {
            RenderTarget mainTarget = MC.gameRenderer.mainRenderTarget();
            GpuFormat depthFormat = mainTarget != null && mainTarget.getDepthTexture() != null
                    ? mainTarget.getDepthTexture().getFormat()
                    : GpuFormat.D32_FLOAT;
            bloomTarget = new TextureTarget("target-esp-lightning-glow-mask", width, height, GpuFormat.RGBA8_UNORM, depthFormat);
        } else if (bloomTarget.width != width || bloomTarget.height != height) {
            bloomTarget.resize(width, height);
        }
        return bloomTarget;
    }

    public static final class Ghost7Node {
        public final Vec3 pos;
        public final long spawnMs;
        public final float radius;
        public final float alpha;

        public Ghost7Node(Vec3 pos, long spawnMs, float radius, float alpha) {
            this.pos = pos;
            this.spawnMs = spawnMs;
            this.radius = radius;
            this.alpha = alpha;
        }
    }

    public record CrystalNode(float x, float y, float z, float size, float spin) {
    }

    public static final class Ghost4Node {
        public final double x;
        public final double y;
        public final double z;
        public final long spawnMs;
        public final int color;
        public float alpha;
        public float prevAlpha;
        public float targetAlpha = 1.0F;
        public long lastMs;
        public long stepMs;

        public Ghost4Node(double x, double y, double z, long spawnMs, int color) {
            this.stepMs = 100L;
            this.x = x;
            this.y = y;
            this.z = z;
            this.spawnMs = spawnMs;
            this.color = color;
            this.lastMs = spawnMs;
        }

        public void update(long now) {
            float t = Mth.clamp((float) (now - this.lastMs) / (float) this.stepMs, 0.0F, 1.0F);
            this.alpha = Mth.lerp(t, this.prevAlpha, this.targetAlpha);
            this.prevAlpha = this.alpha;
            this.targetAlpha = now - this.spawnMs < 200L ? 1.0F : 0.0F;
            this.lastMs = now;
            this.stepMs = 50L;
        }
    }

    public static final class LightningBranch {
        public final List<Vec3> points;
        public final float thickness;
        public final float startFrac;

        public LightningBranch(List<Vec3> points, float thickness, float startFrac) {
            this.points = points;
            this.thickness = thickness;
            this.startFrac = startFrac;
        }
    }

    public static final class Lightning2Bolt {
        public final List<Vec3> points;
        public final long spawnMs;
        public final long spawnNanos;
        public final long lifeMs;
        public final float seed;
        public final float scale;
        public final int dir;
        public final float speed;

        public Lightning2Bolt(List<Vec3> points, long spawnMs, long spawnNanos, long lifeMs, float seed, float scale, int dir, float speed) {
            this.points = points;
            this.spawnMs = spawnMs;
            this.spawnNanos = spawnNanos;
            this.lifeMs = lifeMs;
            this.seed = seed;
            this.scale = scale;
            this.dir = dir;
            this.speed = speed;
        }
    }

    public static final class Lightning1Arc {
        public final List<LightningBranch> branches;
        public final Vec3 originOffset;
        public final Vec3 anchorPos;
        public final long spawnMs;
        public final long lifeMs;
        public final float seed;

        public Lightning1Arc(List<LightningBranch> branches, Vec3 originOffset, Vec3 anchorPos, long spawnMs, long lifeMs, float seed) {
            this.branches = branches;
            this.originOffset = originOffset;
            this.anchorPos = anchorPos;
            this.spawnMs = spawnMs;
            this.lifeMs = lifeMs;
            this.seed = seed;
        }
    }
}
