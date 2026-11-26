package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.opticumeclient.client.modules.visuals.targetesp.ArgbUtil;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspSettings;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.Random;

/**
 * Renders Ghost TargetESP modes (Types 1..8).
 */
public final class TargetEspGhostRenderer {
    private static final Minecraft MC = Minecraft.getInstance();

    private TargetEspGhostRenderer() {
    }

    public static void render(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second,
                              float alpha, float rawFade, float dt, float partialTick, boolean alive) {
        if (!TargetEspState.lastGhostType.equals(TargetEspSettings.ghostType)) {
            TargetEspState.clearGhostTrails();
            TargetEspState.ghostType4Nodes.clear();
            TargetEspState.ghostType4Angle = 0.0;
            TargetEspState.ghostType7Nodes.clear();
            TargetEspState.ghostType7LastSpawnMs = 0L;
            TargetEspState.ghostType7EntityId = Integer.MIN_VALUE;
            TargetEspState.resetGhostType8();
            TargetEspState.lastGhostType = TargetEspSettings.ghostType;
        }

        switch (TargetEspSettings.ghostType) {
            case "Тип 2" -> renderType2(frame, targetPos, target, first, second, alpha);
            case "Тип 3" -> renderType3(frame, targetPos, target, first, second, alpha);
            case "Тип 4" -> renderType4(frame, targetPos, target, first, second, alive);
            case "Тип 5" -> renderType5(frame, targetPos, target, first, second, rawFade, partialTick);
            case "Тип 6" -> renderType6(frame, targetPos, target, first, alpha);
            case "Тип 7" -> renderType7(frame, targetPos, target, first, alpha);
            case "Тип 8" -> renderType8(frame, targetPos, target, first, alpha, dt, alive);
            default -> renderType1(frame, targetPos, first, alpha);
        }
    }

    private static void renderType1(TargetEspFrame frame, Vec3 targetPos, int color, float alpha) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        PoseStack ps = frame.poseStack();
        float speed = TargetEspState.elapsed * 5.0F;
        float smooth = TargetEspGeometry.smoothstep(TargetEspState.fade);

        for (int i = 0; i < 9; i += 3) {
            for (int j = 0; j < 12; j++) {
                float ang = speed + j * 0.1F;
                int off = i * i;
                double x = rel.x + 0.8F * Mth.sin(ang + off);
                double y = rel.y + 0.5 + 0.3F * Mth.sin(speed + j * 0.2F) + 0.2F * i;
                double z = rel.z + 0.8F * Mth.cos(ang - off);
                float sz = 50.0F * smooth * (0.005F + j / 1800.0F);
                TargetEspGeometry.emitPoseBillboard(buffer, ps, x, y, z, sz, TargetEspGeometry.mulAlpha(color, alpha));
            }
        }
        TargetEspGeometry.drawAdditiveQuads(buffer, TargetEspGeometry.TEX_FIREPART2, true);
    }

    private static void renderType2(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, float alpha) {
        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        Vec3 center = targetPos.add(0.0, target.getBbHeight() * 0.5, 0.0).subtract(camPos);
        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        PoseStack ps = frame.poseStack();
        ps.pushPose();
        ps.translate(center.x, center.y, center.z);
        ps.scale(1.5F, 1.5F, 1.5F);
        double elapsed = (System.currentTimeMillis() - TargetEspState.ghostType5StartMs) / 4.0;

        for (int arm = 0; arm < 4; arm++) {
            for (int i = 0; i < 9; i++) {
                ps.pushPose();
                float k = i / 8.0F;
                float size = (0.55F * (1.0F - k) + 0.2F * k) * 0.5F;
                double t = elapsed - arm * 125.0;
                double phase = 0.2 * (t - i * 10.0) / 15.0;
                double y = 0.0;
                double x = -Math.cos(phase) * 0.45;
                double z = Math.sin(phase) * 0.45;
                switch (arm) {
                    case 0 -> {
                        y += i * 0.045F;
                        ps.translate(x, y + 0.35F, z);
                    }
                    case 1, 3 -> {
                        y -= i * 0.045F;
                        ps.translate(x, y - 0.35F, z);
                    }
                    default -> {
                        y += i * 0.045F;
                        ps.translate(x, y, z);
                    }
                }

                int col = TargetEspGeometry.mulAlpha(TargetEspGeometry.waveCycleColor(first, second, i * 25, false), alpha);
                ps.rotate(MC.gameRenderer.mainCamera().rotation());
                Matrix4f pose = ps.last().pose();
                TargetEspGeometry.emitCenteredLightBillboard(buffer, pose, size, TargetEspGeometry.packBrightGlow(col));
                if (TargetEspSettings.ghostGlow) {
                    int glow = TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(col, 0.2F), 0.35F);
                    TargetEspGeometry.emitCenteredLightBillboard(buffer, pose, size * 1.5F, TargetEspGeometry.packBrightGlow(glow));
                    TargetEspGeometry.emitCenteredLightBillboard(buffer, pose, size * 2.25F, TargetEspGeometry.packBrightGlow(TargetEspGeometry.mulAlpha(glow, 0.2F)));
                }
                ps.popPose();
            }
        }
        ps.popPose();
        TargetEspGeometry.drawGhostQuads(buffer, TargetEspGeometry.TEX_ZENITH_GHOST);
    }

    private static void renderType3(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, float alpha) {
        if (alpha <= 0.01F) {
            TargetEspState.clearGhostTrails();
            return;
        }
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        long now = System.currentTimeMillis();
        PoseStack ps = frame.poseStack();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        LinkedList<Vec3>[] trails = TargetEspState.ghostType2Trails;

        for (int i = 0; i < trails.length; i++) {
            double t = now * 0.004;
            double off = i * ((Math.PI * 2) / trails.length);
            double r = target.getBbWidth() + 0.15;
            double px = Math.sin(t + off) * r;
            double pz = Math.cos(t + off) * r;
            double dir = i % 2 == 0 ? 1.0 : -1.0;
            double wave = Math.sin((t + off) * 0.8) * dir;
            double py = wave * (target.getBbHeight() * 0.55) + target.getBbHeight() * 0.5;
            LinkedList<Vec3> trail = trails[i];
            Vec3 nextPt = new Vec3(px, py, pz);
            if (!trail.isEmpty()) {
                Vec3 prev = trail.getFirst();
                double dist = prev.distanceTo(nextPt);
                int steps = Mth.clamp((int) Math.ceil(dist / 0.04), 1, 6);
                for (int s = 1; s <= steps; s++) {
                    trail.addFirst(prev.lerp(nextPt, (double) s / steps));
                }
            } else {
                trail.addFirst(nextPt);
            }
            while (trail.size() > 34) {
                trail.removeLast();
            }

            int idx = 0;
            int total = trail.size();
            for (Vec3 pt : trail) {
                float k = 1.0F - (float) idx / total;
                float x = (float) (rel.x + pt.x);
                float y = (float) (rel.y + pt.y);
                float z = (float) (rel.z + pt.z);
                int col = ArgbUtil.lerpVec(first, second, k);
                float baseSz = idx == 0 ? 0.34F : 0.21F;
                float sz = baseSz * k * alpha;
                float a = (float) (Math.pow(k, 1.8) * alpha);
                TargetEspGeometry.emitPoseBillboard(buffer, ps, x, y, z, sz, TargetEspGeometry.mulAlpha(col, a));
                if (idx == 0) {
                    TargetEspGeometry.emitPoseBillboard(buffer, ps, x, y, z, 0.2F * alpha, TargetEspGeometry.mulAlpha(-1, alpha));
                }
                idx++;
            }
        }
        TargetEspGeometry.drawAdditiveQuads(buffer, TargetEspGeometry.TEX_BLOOM_PARTICLE, false);
    }

    private static void renderType4(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, boolean alive) {
        long now = System.currentTimeMillis();
        if (alive && now - TargetEspState.ghostType4LastSpawnMs >= 16L) {
            TargetEspState.ghostType4LastSpawnMs = now;
            TargetEspState.ghostType4Angle += 4.0;
            double ang = TargetEspState.ghostType4Angle % 360.0;
            float r = 0.6F + target.getBbWidth() * 0.5F;
            float halfH = target.getBbHeight() / 2.0F;
            for (int i = 0; i < 4; i++) {
                float arm = (i - 1) * 0.4F;
                double rad = Math.toRadians(-(ang + arm * 360.0));
                double dy = Math.sin(rad + 2.0) * arm;
                double dx = Math.cos(rad) * r;
                double dz = Math.sin(rad) * r;
                int col = TargetEspGeometry.waveCycleColor(first, second, (int) ang + 90 * i, false);
                TargetEspState.ghostType4Nodes.add(new TargetEspState.Ghost4Node(targetPos.x + dx, targetPos.y + halfH + dy, targetPos.z + dz, now, col));
            }
        }

        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        PoseStack ps = frame.poseStack();
        Iterator<TargetEspState.Ghost4Node> it = TargetEspState.ghostType4Nodes.iterator();
        while (it.hasNext()) {
            TargetEspState.Ghost4Node node = it.next();
            float age = (float) (now - node.spawnMs);
            node.update(now);
            if (age > 100.0F && node.alpha < 0.01F) {
                it.remove();
            } else {
                float scale;
                if (age < 400.0F) scale = 1.0F - age / 400.0F;
                else if (age < 800.0F) scale = age / 400.0F - 1.0F;
                else scale = 1.0F;
                scale = Mth.clamp(scale, 0.0F, 1.0F);
                if (node.alpha > 0.01F) {
                    ps.pushPose();
                    ps.translate(node.x - camPos.x, node.y - camPos.y, node.z - camPos.z);
                    ps.rotate(MC.gameRenderer.mainCamera().rotation());
                    TargetEspGeometry.emitCenteredLightBillboard(buffer, ps.last().pose(), 0.4F * scale,
                            TargetEspGeometry.packBrightGlow(TargetEspGeometry.mulAlpha(node.color, node.alpha)));
                    ps.popPose();
                }
            }
        }
        TargetEspGeometry.drawGhostQuads(buffer, TargetEspGeometry.TEX_ZENITH_GHOST);
    }

    private static void renderType5(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int first, int second, float rawFade, float partialTick) {
        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        float height = target.getBbHeight();
        long period = 1500L;
        double mod = System.currentTimeMillis() % period;
        boolean up = mod > period / 2.0;
        float t = (float) (mod / (period / 2.0));
        t = up ? t - 1.0F : 1.0F - t;
        t = t < 0.5F ? 2.0F * t * t : (float) (1.0 - Math.pow(-2.0 * t + 2.0, 2.0) / 2.0);
        double yShift = height / 2.0 * (t > 0.5F ? 1.0 - t : t) * (up ? -1 : 1);

        long nowNs = System.nanoTime();
        float deltaMs = (float) (nowNs - TargetEspState.ghostType5LastNanos) / 2000000.0F;
        TargetEspState.ghostType5LastNanos = nowNs;
        float hurtBoost = target.hurtTime <= 0 ? 0.0F : (target.hurtTime - partialTick) / 10.0F;
        TargetEspState.ghostType5HurtAccum += Math.max(0.0F, hurtBoost) * deltaMs;
        float anim = (float) (System.currentTimeMillis() - TargetEspState.ghostType5StartMs) / 2.5F + TargetEspState.ghostType5HurtAccum;

        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        PoseStack ps = frame.poseStack();
        ps.pushPose();
        ps.translate(targetPos.x - camPos.x, targetPos.y - camPos.y + height * t + yShift, targetPos.z - camPos.z);

        for (int arm = 0; arm < 4; arm++) {
            for (int i = 0; i < 15; i++) {
                ps.pushPose();
                float k = i / 14.0F;
                float size = (0.5F * (1.0F - k) + 0.5F * k) * rawFade * 0.5F;
                float phase = 0.2F * (anim - i * 3.5F) / 15.0F;
                float tri = k < 0.5F ? k * 2.0F : (1.0F - k) * 2.0F;
                double spread = Math.sin(tri * Math.PI) * 2.0;
                Random rnd = new Random(i * 12345L);
                double jx = ((rnd.nextDouble() - 0.5) * spread) * rawFade - ((rnd.nextDouble() - 0.5) * spread);
                double jy = ((rnd.nextDouble() - 0.5) * spread) * rawFade - ((rnd.nextDouble() - 0.5) * spread);
                double jz = ((rnd.nextDouble() - 0.5) * spread) * rawFade - ((rnd.nextDouble() - 0.5) * spread);
                switch (arm) {
                    case 0 -> ps.translate(Math.cos(phase) * 0.7F + jx, jy, Math.sin(phase) * 0.7F + jz);
                    case 1 -> ps.translate(-Math.sin(phase) * 0.7F + jx, jy, Math.cos(phase) * 0.7F + jz);
                    case 2 -> ps.translate(-Math.cos(phase) * 0.7F + jx, jy, -Math.sin(phase) * 0.7F + jz);
                    default -> ps.translate(Math.sin(phase) * 0.7F + jx, jy, -Math.cos(phase) * 0.7F + jz);
                }

                int col = TargetEspGeometry.lerpWhite(TargetEspGeometry.waveTimeColor(first, second, i * 10.0F), 0.15F);
                int faded = TargetEspGeometry.mulAlpha(col, rawFade * 0.5882353F);
                ps.rotate(MC.gameRenderer.mainCamera().rotation());
                TargetEspGeometry.emitCenteredLightBillboard(buffer, ps.last().pose(), size, TargetEspGeometry.packBrightGlow(faded));
                ps.popPose();
            }
        }
        ps.popPose();
        TargetEspGeometry.drawGhostQuads(buffer, TargetEspGeometry.TEX_ZENITH_GHOST);
    }

    private static void renderType6(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        float radius = target.getBbWidth() * 1.4F;
        float spin = (float) (System.currentTimeMillis() % 100000L) / 1.5F;
        int souls = Mth.clamp(TargetEspSettings.soulsCount, 2, 4);
        float segSpan = 360.0F / souls;
        float activeLen = 80.0F;
        float gapLen = segSpan - activeLen;
        byte stepCount = 0;
        int gapRem = 0;
        int soulIdx = 0;
        Matrix4f pose = frame.poseStack().last().pose();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();

        for (int deg = 0; deg < 360; deg += 2) {
            if (gapRem > 0) {
                gapRem -= 2;
                if (gapRem <= 0) soulIdx++;
            } else {
                float szCore = 0.08F + 0.002F * stepCount;
                float szGlow = 0.3F + 0.007F * stepCount;
                stepCount += 2;
                if (stepCount > activeLen) {
                    gapRem = (int) gapLen;
                    stepCount = 0;
                } else {
                    float scale = Math.max(0.5F, 1.2F - 0.5F * alpha);
                    float ang = (float) Math.toRadians(deg + spin);
                    float px = (float) (rel.x + Math.sin(ang) * radius * scale);
                    float pz = (float) (rel.z + Math.cos(ang) * radius * scale);
                    float alt = (soulIdx % 2 == 0 ? 0.15F : -0.15F) * target.getBbHeight();
                    float wave = (float) Math.sin(Math.toRadians(deg / 2.0F + spin / 5.0F));
                    float py = (float) (rel.y + target.getBbHeight() * 0.62F + target.getBbHeight() / 6.0F * wave + alt);
                    TargetEspGeometry.emitWorldBillboard(buffer, pose, px, py, pz, szGlow, TargetEspGeometry.mulAlpha(color, alpha * 0.05F));
                    TargetEspGeometry.emitWorldBillboard(buffer, pose, px, py, pz, szCore, TargetEspGeometry.mulAlpha(color, alpha));
                }
            }
        }
        TargetEspGeometry.drawAdditiveQuads(buffer, TargetEspGeometry.TEX_GLOW, true);
    }

    private static void renderType7(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha) {
        if (TargetEspState.ghostType7EntityId != target.getId()) {
            TargetEspState.ghostType7Nodes.clear();
            TargetEspState.ghostType7LastSpawnMs = 0L;
            TargetEspState.ghostType7EntityId = target.getId();
        }
        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        double wx = targetPos.x;
        double wy = targetPos.y + target.getBbHeight() / 2.0;
        double wz = targetPos.z;
        double rx = wx - camPos.x;
        double ry = wy - camPos.y;
        double rz = wz - camPos.z;
        long now = System.currentTimeMillis();
        PoseStack ps = frame.poseStack();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();

        Iterator<TargetEspState.Ghost7Node> it = TargetEspState.ghostType7Nodes.iterator();
        while (it.hasNext()) {
            TargetEspState.Ghost7Node node = it.next();
            long age = now - node.spawnMs;
            if (age > 900L) {
                it.remove();
            } else {
                float life = 1.0F - (float) age / 900.0F;
                if (life <= 0.0F) {
                    it.remove();
                } else {
                    float a = Mth.clamp(alpha * node.alpha * life * 1.25F, 0.0F, 1.0F);
                    float r = node.radius * (1.05F + 0.4F * life);
                    ps.pushPose();
                    ps.translate(node.pos.x - camPos.x, node.pos.y - camPos.y, node.pos.z - camPos.z);
                    ps.rotate(MC.gameRenderer.mainCamera().rotation());
                    Matrix4f pose = ps.last().pose();
                    TargetEspGeometry.emitLightBillboard(buffer, pose, r * 2.1F, TargetEspGeometry.mulAlpha(color, a * 0.48F));
                    TargetEspGeometry.emitLightBillboard(buffer, pose, r, TargetEspGeometry.mulAlpha(color, a));
                    ps.popPose();
                }
            }
        }

        for (int i = 0; i < 20; i++) {
            float decay = 1.0F - i / 20.0F * 0.7F;
            double t = 0.15 * (now - i * 10.0) / 25.0;
            float sz = (float) (0.285 * decay);
            emitType7Orb(ps, buffer, rx, ry, rz, t, 1.0, 1.0, -1.0, sz, alpha, color);
            emitType7Orb(ps, buffer, rx, ry, rz, t, -1.0, 1.0, -1.0, sz, alpha, color);
            emitType7Orb(ps, buffer, rx, ry, rz, t, -1.0, -1.0, 1.0, sz, alpha, color);
        }

        if (now - TargetEspState.ghostType7LastSpawnMs >= 25L) {
            TargetEspState.ghostType7LastSpawnMs = now;
            double t = 0.15 * now / 25.0;
            spawnType7Node(wx, wy, wz, t, 1.0, 1.0, -1.0, alpha);
            spawnType7Node(wx, wy, wz, t, -1.0, 1.0, -1.0, alpha);
            spawnType7Node(wx, wy, wz, t, -1.0, -1.0, 1.0, alpha);
        }
        TargetEspGeometry.drawAdditiveQuads(buffer, TargetEspGeometry.TEX_FIREPART2, true);
    }

    private static void emitType7Orb(PoseStack ps, BufferBuilder buf, double rx, double ry, double rz,
                                     double t, double sx, double sy, double sz, float radius, float alpha, int color) {
        Vec3 p0 = type7Orbit(t, sx, sy, sz);
        Vec3 p1 = type7Orbit(t + 0.14, sx, sy, sz);
        double dx = p1.x - p0.x;
        double dy = p1.y - p0.y;
        double dz = p1.z - p0.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double inv = dist > 1.0E-5 ? 1.0 / dist : 0.0;
        float speedScale = (float) Mth.clamp(dist * 5.0, 0.5, 1.5);
        ps.pushPose();
        ps.translate(
                rx + p0.x - dx * inv * (0.1 + radius * 0.65),
                ry + p0.y - dy * inv * (0.1 + radius * 0.65),
                rz + p0.z - dz * inv * (0.1 + radius * 0.65));
        ps.rotate(MC.gameRenderer.mainCamera().rotation());
        Matrix4f pose = ps.last().pose();
        TargetEspGeometry.emitLightBillboard(buf, pose, radius * (2.1F + 0.7F * speedScale),
                TargetEspGeometry.mulAlpha(color, alpha * (0.24F + 0.14F * speedScale)));
        TargetEspGeometry.emitLightBillboard(buf, pose, radius, TargetEspGeometry.mulAlpha(color, alpha));
        ps.popPose();
    }

    private static void spawnType7Node(double wx, double wy, double wz, double t, double sx, double sy, double sz, float alpha) {
        Vec3 off = type7Orbit(t, sx, sy, sz);
        TargetEspState.ghostType7Nodes.addLast(new TargetEspState.Ghost7Node(
                new Vec3(wx + off.x, wy + off.y, wz + off.z), System.currentTimeMillis(), 0.2F, alpha));
        while (TargetEspState.ghostType7Nodes.size() > 130) {
            TargetEspState.ghostType7Nodes.pollFirst();
        }
    }

    private static Vec3 type7Orbit(double t, double sx, double sy, double sz) {
        double s = Math.sin(t) * 0.7;
        double c = Math.cos(t) * 0.7;
        if (sx == 1.0 && sy == 1.0 && sz == -1.0) return new Vec3(s, c, -c);
        return sx == -1.0 && sy == 1.0 && sz == -1.0 ? new Vec3(-s, s, -c) : new Vec3(-s, -s, c);
    }

    private static void renderType8(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, float dt, boolean alive) {
        if (alpha <= 0.01F) return;
        if (TargetEspState.ghostType8EntityId != target.getId()) {
            TargetEspState.ghostType8EntityId = target.getId();
            TargetEspState.ghostType8Prog = 1.0F;
            TargetEspState.ghostType8Anim = 0.0F;
            TargetEspState.ghostType8Triggered = false;
        }
        boolean hit = alive && target.hurtTime > 7;
        if (hit && !TargetEspState.ghostType8Triggered) {
            TargetEspState.ghostType8Prog = 0.0F;
            TargetEspState.ghostType8Triggered = true;
        } else if (!hit) {
            TargetEspState.ghostType8Triggered = false;
        }
        if (TargetEspState.ghostType8Prog < 1.0F) {
            TargetEspState.ghostType8Prog = Math.min(1.0F, TargetEspState.ghostType8Prog + dt);
        }
        float bell = (TargetEspState.ghostType8Prog <= 0.0F || TargetEspState.ghostType8Prog >= 1.0F) ? 0.0F
                : (TargetEspState.ghostType8Prog < 0.22F
                ? TargetEspGeometry.smoothstep(TargetEspState.ghostType8Prog / 0.22F)
                : TargetEspGeometry.smoothstep(1.0F - (TargetEspState.ghostType8Prog - 0.22F) / 0.78F));
        TargetEspState.ghostType8Anim = TargetEspGeometry.moveTowards(TargetEspState.ghostType8Anim, bell, dt / 0.12F);
        float pulse = TargetEspState.ghostType8Anim;
        TargetEspState.ghostType8Phase += dt * pulse * 9.0;

        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        double cx = rel.x;
        double cy = rel.y + target.getBbHeight() * 0.5;
        double cz = rel.z;
        long now = System.currentTimeMillis();
        int col = ArgbUtil.lerpVec(color, -1, pulse * 0.65F);
        int bright = TargetEspGeometry.mulAlpha(col, Math.min(1.0F, alpha * (1.0F + pulse)));
        int dim = TargetEspGeometry.mulAlpha(col, alpha * 0.45F);
        double rad = 0.7 * (1.0 + 1.15 * pulse);
        float scale = 1.0F + 0.18F * pulse;
        Matrix4f pose = frame.poseStack().last().pose();
        BufferBuilder buffer = TargetEspGeometry.beginQuads();

        double trailStep = 0.1 * (1.0 + 1.7 * pulse);
        float trailFade = 0.7F + 0.25F * pulse;
        for (int arm = 0; arm < 3; arm++) {
            for (int i = 0; i < 20; i++) {
                float k = 1.0F - i / 20.0F * trailFade;
                double ang = now * 0.0035 - i * trailStep + TargetEspState.ghostType8Phase;
                double s = Math.sin(ang) * rad;
                double c = Math.cos(ang) * rad;
                double px = cx, py = cy, pz = cz;
                switch (arm) {
                    case 0 -> { px += s; py += c; pz -= c; }
                    case 1 -> { px -= s; py += s; pz -= c; }
                    default -> { px -= s; py -= s; pz += c; }
                }
                float sz = 4.0F * k * scale;
                TargetEspGeometry.emitWorldBillboard(buffer, pose, px, py, pz, sz * 0.12F, bright);
                TargetEspGeometry.emitWorldBillboard(buffer, pose, px, py, pz, sz * 0.21F, dim);
            }
        }

        if (pulse > 0.001F) {
            float ringAlpha = alpha * pulse;
            float ringSmooth = TargetEspGeometry.smoothstep(TargetEspState.ghostType8Prog);
            double ringR = 3.1 * ringSmooth;
            int ringCore = TargetEspGeometry.mulAlpha(col, ringAlpha);
            int ringGlow = TargetEspGeometry.mulAlpha(col, ringAlpha * 0.4F);
            float pSz = 0.12F + 0.24F * (1.0F - ringSmooth);
            double pAmp = 0.55 * ringSmooth;
            for (int i = 0; i < 26; i++) {
                double a = (Math.PI * 2) * i / 26.0 + TargetEspState.ghostType8Phase * 0.15;
                double px = cx + Math.cos(a) * ringR;
                double pz = cz + Math.sin(a) * ringR;
                double py = cy + Math.sin(a * 3.0 + TargetEspState.ghostType8Prog * 6.0F) * pAmp * 0.35;
                TargetEspGeometry.emitWorldBillboard(buffer, pose, px, py, pz, pSz, ringCore);
                TargetEspGeometry.emitWorldBillboard(buffer, pose, px, py, pz, pSz * 1.5F, ringGlow);
            }
            TargetEspGeometry.emitWorldBillboard(buffer, pose, cx, cy, cz, 0.8F * pulse,
                    TargetEspGeometry.mulAlpha(col, alpha * pulse * 0.5F));
        }

        TargetEspGeometry.drawAdditiveQuads(buffer, TargetEspGeometry.TEX_GLOW, true);
    }
}
