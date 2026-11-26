package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.opticumeclient.client.modules.visuals.targetesp.SurfaceLightingPass;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspLightning;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspSettings;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Renders Lightning TargetESP modes (Type 1 Strike Arcs, Type 2 Orbiting Bolts, Type 3 Native Lightning).
 */
public final class TargetEspLightningRenderer {
    private static final Minecraft MC = Minecraft.getInstance();

    private TargetEspLightningRenderer() {
    }

    public static void render(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int rawFirst, int hurtFirst,
                              float alpha, float partialTick, long nowMs, boolean alive) {
        try {
            if (!TargetEspState.lastLightningType.equals(TargetEspSettings.lightningType)) {
                if ("Тип 3".equals(TargetEspState.lastLightningType)) {
                    TargetEspLightning.releaseGpuResources();
                }
                TargetEspState.lightningType1Arcs.clear();
                TargetEspState.lightningType2Bolts.clear();
                TargetEspState.lightningType1LastMs = 0L;
                TargetEspState.lightningType2LastMs = 0L;
                TargetEspState.lastLightningType = TargetEspSettings.lightningType;
            }

            if ("Тип 1".equals(TargetEspSettings.lightningType)) {
                renderType1(frame, targetPos, target, hurtFirst, alpha, nowMs, alive);
            } else if ("Тип 3".equals(TargetEspSettings.lightningType)) {
                TargetEspLightning.render(
                        MC.gameRenderer.mainCamera(), partialTick, target, alpha, rawFirst,
                        TargetEspSettings.redOnHit,
                        TargetEspSettings.lightningThroughWalls ? "Never" : "Auto",
                        TargetEspSettings.distortionEnabled, TargetEspSettings.distortionStrength);
            } else {
                renderType2(frame, targetPos, target, hurtFirst, alpha, nowMs, alive);
            }
        } catch (Throwable t) {
            t.printStackTrace();
            TargetEspState.lightningType1Arcs.clear();
            TargetEspState.lightningType2Bolts.clear();
            TargetEspState.lightningType1LastMs = 0L;
            TargetEspState.lightningType2LastMs = 0L;
        }
    }

    private static void renderType1(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, long nowMs, boolean alive) {
        if (alive && nowMs - TargetEspState.lightningType1LastMs >= 80L && TargetEspState.lightningType1Arcs.size() < 5) {
            TargetEspState.lightningType1Arcs.add(spawnArc(target, targetPos, nowMs));
            if (TargetEspState.RANDOM.nextFloat() < 0.4F && TargetEspState.lightningType1Arcs.size() < 5) {
                TargetEspState.lightningType1Arcs.add(spawnArc(target, targetPos, nowMs + 30L));
            }
            TargetEspState.lightningType1LastMs = nowMs;
        }

        Iterator<TargetEspState.Lightning1Arc> it = TargetEspState.lightningType1Arcs.iterator();
        while (it.hasNext()) {
            TargetEspState.Lightning1Arc arc = it.next();
            if (nowMs - arc.spawnMs > arc.lifeMs) {
                it.remove();
            }
        }

        if (!TargetEspState.lightningType1Arcs.isEmpty()) {
            int light1 = TargetEspGeometry.lerpWhite(color, 0.35F);
            int light2 = TargetEspGeometry.lerpWhite(color, 0.85F);
            BufferBuilder maskBuf = TargetEspGeometry.beginQuads();
            BufferBuilder coreBuf = TargetEspGeometry.beginQuads();
            Matrix4f pose = frame.poseStack().last().pose();
            Vec3 camPos = MC.gameRenderer.mainCamera().position();

            for (TargetEspState.Lightning1Arc arc : TargetEspState.lightningType1Arcs) {
                float lifeFrac = (float) (nowMs - arc.spawnMs) / (float) arc.lifeMs;
                if (lifeFrac < 0.0F) continue;
                float reveal = TargetEspGeometry.easeOutCubic(Mth.clamp(lifeFrac / 0.2F, 0.0F, 1.0F));
                float fadeOut = 1.0F - TargetEspGeometry.smoothstep(Mth.clamp((lifeFrac - 0.4F) / 0.6F, 0.0F, 1.0F));
                float flash = 1.0F - TargetEspGeometry.smoothstep(Mth.clamp(lifeFrac / 0.07F, 0.0F, 1.0F));
                float flicker = 0.8F + 0.2F * (float) Math.sin(nowMs * 0.05 + arc.seed);
                float arcAlpha = alpha * fadeOut * flicker;
                if (arcAlpha <= 0.015F) continue;

                Vec3 delta = targetPos.subtract(arc.anchorPos);
                for (TargetEspState.LightningBranch br : arc.branches) {
                    float brProg = Mth.clamp((reveal - br.startFrac) / Math.max(0.001F, 1.0F - br.startFrac), 0.0F, 1.0F);
                    if (brProg <= 0.001F) continue;

                    List<Vec3> pts = new ArrayList<>(br.points.size());
                    for (Vec3 p : br.points) {
                        pts.add(p.add(delta).subtract(camPos));
                    }

                    float brAlpha = arcAlpha * (0.5F + br.thickness * 0.5F);
                    for (int l = 1; l <= 2; l++) {
                        float posF = (pts.size() - 1) * brProg * l * 0.5F;
                        int idx = Math.min((int) posF, pts.size() - 1);
                        Vec3 lPos = pts.get(idx).lerp(pts.get(Math.min(idx + 1, pts.size() - 1)), posF - idx);
                        SurfaceLightingPass.addLight((float) lPos.x, (float) lPos.y, (float) lPos.z,
                                0.5F * br.thickness, TargetEspGeometry.mulAlpha(color, brAlpha));
                    }

                    TargetEspGeometry.drawTube(maskBuf, pose, pts, brProg, br.thickness * 0.045F,
                            TargetEspGeometry.mulAlpha(light1, brAlpha * (0.6F + flash * 0.5F)), arc.seed, 0.0F);
                    TargetEspGeometry.drawTube(coreBuf, pose, pts, brProg, br.thickness * 0.024F,
                            TargetEspGeometry.mulAlpha(light2, Math.min(1.0F, brAlpha * (1.0F + flash))), arc.seed + 11.0F, 0.0F);
                    TargetEspGeometry.drawTube(maskBuf, pose, pts, brProg, br.thickness * 0.012F,
                            TargetEspGeometry.mulAlpha(-1, Math.min(1.0F, brAlpha * (0.55F + flash * 0.45F))), arc.seed + 23.0F, 0.0F);
                }
            }
            TargetEspGeometry.renderLightningCoreBloom(maskBuf, coreBuf, TargetEspGeometry.PIPELINE_LIGHTNING, color);
        }
    }

    private static void renderType2(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, long nowMs, boolean alive) {
        double timeSec = System.nanoTime() * 1.0E-9;
        float angleBase = (float) (timeSec * 0.75);
        if (alive && nowMs - TargetEspState.lightningType2LastMs >= 60L && TargetEspState.lightningType2Bolts.size() < 18) {
            for (int i = 0; i < 2 && TargetEspState.lightningType2Bolts.size() < 18; i++) {
                TargetEspState.lightningType2Bolts.add(spawnBolt(target, targetPos, nowMs, angleBase));
            }
            TargetEspState.lightningType2LastMs = nowMs;
        }

        TargetEspState.lightningType2Bolts.removeIf(b -> nowMs - b.spawnMs > b.lifeMs);
        if (!TargetEspState.lightningType2Bolts.isEmpty() && alpha > 0.01F) {
            Vec3 camPos = MC.gameRenderer.mainCamera().position();
            Matrix4f pose = frame.poseStack().last().pose();
            PoseStack ps = frame.poseStack();
            int light1 = TargetEspGeometry.lerpWhite(color, 0.4F);
            int light2 = TargetEspGeometry.lerpWhite(color, 0.9F);
            BufferBuilder glowBuf = TargetEspGeometry.beginQuads();
            BufferBuilder ribbonBuf = TargetEspGeometry.beginQuads();

            for (TargetEspState.Lightning2Bolt bolt : TargetEspState.lightningType2Bolts) {
                float lifeFrac = (float) (nowMs - bolt.spawnMs) / (float) bolt.lifeMs;
                if (lifeFrac < 0.0F || lifeFrac > 1.0F) continue;
                float pulse = TargetEspGeometry.smoothstep((float) Math.sin(Math.PI * Mth.clamp(lifeFrac, 0.0F, 1.0F)));
                float boltAlpha = alpha * pulse;
                if (boltAlpha <= 0.02F) continue;

                double ageSec = (System.nanoTime() - bolt.spawnNanos) * 1.0E-9;
                float spin = (float) (ageSec * bolt.speed * bolt.dir);
                float cos = (float) Math.cos(spin);
                float sin = (float) Math.sin(spin);
                List<Vec3> pts = new ArrayList<>(bolt.points.size());
                for (Vec3 p : bolt.points) {
                    double rx = p.x * cos - p.z * sin;
                    double rz = p.x * sin + p.z * cos;
                    pts.add(targetPos.add(rx, p.y, rz).subtract(camPos));
                }

                if (pts.size() >= 2) {
                    for (int i = 0; i < pts.size(); i++) {
                        Vec3 pt = pts.get(i);
                        float taper = 1.0F - (float) i / Math.max(1, pts.size() - 1) * 0.3F;
                        TargetEspGeometry.emitPoseBillboard(glowBuf, ps, pt.x, pt.y, pt.z,
                                0.34F * taper * bolt.scale, TargetEspGeometry.mulAlpha(color, boltAlpha * 0.18F));
                        TargetEspGeometry.emitPoseBillboard(glowBuf, ps, pt.x, pt.y, pt.z,
                                0.18F * taper * bolt.scale, TargetEspGeometry.mulAlpha(light1, boltAlpha * 0.3F));
                        TargetEspGeometry.emitPoseBillboard(glowBuf, ps, pt.x, pt.y, pt.z,
                                0.09F * taper * bolt.scale, TargetEspGeometry.mulAlpha(light2, boltAlpha * 0.42F));
                    }
                    TargetEspGeometry.drawRibbon(ribbonBuf, pose, pts, 0.05F * bolt.scale, TargetEspGeometry.mulAlpha(color, boltAlpha * 0.6F));
                    TargetEspGeometry.drawRibbon(ribbonBuf, pose, pts, 0.028F * bolt.scale, TargetEspGeometry.mulAlpha(light1, boltAlpha * 0.85F));
                    TargetEspGeometry.drawRibbon(ribbonBuf, pose, pts, 0.014F * bolt.scale, TargetEspGeometry.mulAlpha(light2, boltAlpha));
                    TargetEspGeometry.drawRibbon(ribbonBuf, pose, pts, 0.006F * bolt.scale, TargetEspGeometry.mulAlpha(-1, boltAlpha));
                }
            }
            TargetEspGeometry.drawTextured(glowBuf, TargetEspGeometry.TEX_BLOOM_WORLD, false, TargetEspGeometry.PIPELINE_LIGHTNING_ARC);
            TargetEspGeometry.drawTextured(ribbonBuf, TargetEspGeometry.TEX_GLOW, false, TargetEspGeometry.PIPELINE_LIGHTNING_ARC);
        }
    }

    private static TargetEspState.Lightning1Arc spawnArc(LivingEntity target, Vec3 targetPos, long nowMs) {
        Random rnd = TargetEspState.RANDOM;
        double h = Math.max(target.getBbHeight(), 0.55);
        double w = Math.max(target.getBbWidth() * 0.5, 0.18);
        double yaw = rnd.nextDouble() * Math.PI * 2.0;
        double rIn = w * (0.2 + rnd.nextDouble() * 0.55);
        double yIn = h * (0.2 + rnd.nextDouble() * 0.55);
        Vec3 hitPt = targetPos.add(Math.cos(yaw) * rIn, yIn, Math.sin(yaw) * rIn);
        double skyYaw = yaw + (rnd.nextDouble() - 0.5) * 1.25;
        double rSky = w + 0.9 + rnd.nextDouble() * 1.6;
        double ySky = h + 2.4 + rnd.nextDouble() * 2.6;
        Vec3 skyPt = targetPos.add(Math.cos(skyYaw) * rSky, ySky, Math.sin(skyYaw) * rSky);

        List<TargetEspState.LightningBranch> branches = new ArrayList<>();
        List<Vec3> trunk = subdivideBolt(skyPt, hitPt, 4, 0.55 + rnd.nextDouble() * 0.35);
        branches.add(new TargetEspState.LightningBranch(trunk, 1.0F, 0.0F));
        int forks = 1 + rnd.nextInt(3);
        for (int i = 0; i < forks; i++) {
            int splitIdx = 3 + rnd.nextInt(Math.max(1, trunk.size() - 6));
            Vec3 splitPt = trunk.get(splitIdx);
            Vec3 dir = hitPt.subtract(skyPt);
            if (dir.lengthSqr() < 1.0E-6) dir = new Vec3(0.0, -1.0, 0.0);
            dir = dir.normalize();
            Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
            if (side.lengthSqr() < 1.0E-8) side = new Vec3(1.0, 0.0, 0.0);
            side = side.normalize();
            Vec3 forkDir = side.scale(rnd.nextBoolean() ? 1.0 : -1.0).add(0.0, rnd.nextDouble() * 0.5 - 0.35, 0.0).normalize();
            double forkLen = 0.55 + rnd.nextDouble();
            Vec3 forkEnd = splitPt.add(forkDir.scale(forkLen)).add(dir.scale(0.15 + rnd.nextDouble() * 0.4));
            float startFrac = Mth.clamp((float) splitIdx / (trunk.size() - 1) * 0.5F, 0.05F, 0.5F);
            branches.add(new TargetEspState.LightningBranch(
                    subdivideBolt(splitPt, forkEnd, 3, 0.22 + rnd.nextDouble() * 0.18),
                    0.45F + rnd.nextFloat() * 0.3F, startFrac));
        }

        if (rnd.nextFloat() < 0.5F) {
            double tailYaw = yaw + Math.PI * (0.4 + rnd.nextDouble() * 0.35) * (rnd.nextBoolean() ? 1 : -1);
            Vec3 tailEnd = targetPos.add(Math.cos(tailYaw) * w, h * (0.3 + rnd.nextDouble() * 0.4), Math.sin(tailYaw) * w);
            branches.add(new TargetEspState.LightningBranch(subdivideBolt(hitPt, tailEnd, 3, 0.16 + rnd.nextDouble() * 0.12), 0.35F, 0.3F));
        }

        return new TargetEspState.Lightning1Arc(branches, hitPt, targetPos, nowMs, 560 + rnd.nextInt(340), rnd.nextFloat() * 100.0F);
    }

    private static TargetEspState.Lightning2Bolt spawnBolt(LivingEntity target, Vec3 targetPos, long nowMs, float angleBase) {
        Random rnd = TargetEspState.RANDOM;
        double h = Math.max(target.getBbHeight(), 0.6);
        double r = Math.max(target.getBbWidth() * 0.5, 0.2) + 0.22 + rnd.nextDouble() * 0.18;
        int dir = rnd.nextBoolean() ? 1 : -1;
        float pitch = 1.6F + rnd.nextFloat() * 1.2F;
        float yaw = angleBase * (0.85F + rnd.nextFloat() * 0.9F) + rnd.nextFloat() * ((float) Math.PI) * 2.0F;
        float t0 = rnd.nextFloat() * 0.82F;
        float t1 = Math.min(1.0F, t0 + 0.1F + rnd.nextFloat() * 0.18F);
        Vec3 p0 = helixPoint(targetPos, h, r, yaw, pitch, dir, t0);
        Vec3 p1 = helixPoint(targetPos, h, r, yaw, pitch, dir, t1);
        double dist = p0.distanceTo(p1);
        List<Vec3> worldPts = subdivideArc(p0, p1, 3, Math.max(0.06, dist * 0.4));
        List<Vec3> relPts = new ArrayList<>(worldPts.size());
        for (Vec3 p : worldPts) {
            relPts.add(p.subtract(targetPos));
        }
        float speed = 0.55F + rnd.nextFloat() * 0.35F;
        return new TargetEspState.Lightning2Bolt(relPts, nowMs, System.nanoTime(), 520 + rnd.nextInt(260),
                rnd.nextFloat() * 100.0F, 0.85F + rnd.nextFloat() * 0.55F, dir, speed);
    }

    private static Vec3 helixPoint(Vec3 center, double h, double r, float yaw, float turns, int dir, float t) {
        double ang = yaw + dir * turns * Math.PI * 2.0 * t + (TargetEspState.RANDOM.nextDouble() - 0.5) * 0.35;
        double rad = r * (0.92 + TargetEspState.RANDOM.nextDouble() * 0.16);
        double y = h * (0.06 + t * 0.88) + (TargetEspState.RANDOM.nextDouble() - 0.5) * h * 0.05;
        return center.add(Math.cos(ang) * rad, y, Math.sin(ang) * rad);
    }

    private static List<Vec3> subdivideBolt(Vec3 start, Vec3 end, int depth, double jitter) {
        int count = (1 << depth) + 1;
        Vec3[] pts = new Vec3[count];
        pts[0] = start;
        pts[count - 1] = end;
        midpointDisplace(pts, 0, count - 1, jitter, TargetEspState.RANDOM);
        List<Vec3> out = new ArrayList<>(count);
        for (Vec3 p : pts) out.add(p);
        return out;
    }

    private static void midpointDisplace(Vec3[] pts, int lo, int hi, double jitter, Random rnd) {
        if (hi - lo <= 1) return;
        int mid = lo + hi >>> 1;
        Vec3 a = pts[lo];
        Vec3 b = pts[hi];
        Vec3 avg = a.add(b).scale(0.5);
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1.0E-8) {
            pts[mid] = avg;
            return;
        }
        Vec3 s1 = dir.cross(new Vec3(0.0, 1.0, 0.0));
        if (s1.lengthSqr() < 1.0E-8) s1 = dir.cross(new Vec3(1.0, 0.0, 0.0));
        if (s1.lengthSqr() < 1.0E-8) s1 = new Vec3(1.0, 0.0, 0.0);
        s1 = s1.normalize();
        Vec3 s2 = dir.cross(s1);
        s2 = s2.lengthSqr() < 1.0E-8 ? new Vec3(0.0, 1.0, 0.0) : s2.normalize();
        double d1 = (rnd.nextDouble() - 0.5) * 2.0 * jitter;
        double d2 = (rnd.nextDouble() - 0.5) * jitter * 0.55;
        pts[mid] = avg.add(s1.scale(d1)).add(s2.scale(d2));
        midpointDisplace(pts, lo, mid, jitter * 0.52, rnd);
        midpointDisplace(pts, mid, hi, jitter * 0.52, rnd);
    }

    private static List<Vec3> subdivideArc(Vec3 a, Vec3 b, int depth, double jitter) {
        if (depth <= 0) {
            List<Vec3> out = new ArrayList<>(2);
            out.add(a);
            out.add(b);
            return out;
        }
        Vec3 diff = b.subtract(a);
        Vec3 mid = a.add(diff.scale(0.5));
        Vec3 perp = randomPerp(diff);
        Vec3 displaced = mid.add(perp.scale((TargetEspState.RANDOM.nextDouble() - 0.5) * 2.0 * jitter));
        List<Vec3> left = subdivideArc(a, displaced, depth - 1, jitter * 0.5);
        List<Vec3> right = subdivideArc(displaced, b, depth - 1, jitter * 0.5);
        left.remove(left.size() - 1);
        left.addAll(right);
        return left;
    }

    private static Vec3 randomPerp(Vec3 dir) {
        Vec3 norm = dir.normalize();
        Vec3 up = Math.abs(norm.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
        Vec3 u = norm.cross(up).normalize();
        Vec3 v = norm.cross(u).normalize();
        double ang = TargetEspState.RANDOM.nextDouble() * Math.PI * 2.0;
        return u.scale(Math.cos(ang)).add(v.scale(Math.sin(ang)));
    }
}
