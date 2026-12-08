package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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

/**
 * Renders Square and Pentagram (Type 1 Pentagram / Type 2 Hoop) TargetESP modes.
 */
public final class TargetEspSquarePentagramRenderer {
    private static final Minecraft MC = Minecraft.getInstance();

    private TargetEspSquarePentagramRenderer() {
    }

    public static void renderSquare(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        boolean type2 = "Тип 2".equals(TargetEspSettings.squareType);
        float hurt = target.hurtDuration <= 0 ? 0.0F : Mth.clamp((float) target.hurtTime / target.hurtDuration, 0.0F, 1.0F);
        float size = Mth.lerp(TargetEspState.fade, 2.0F, 1.0F) * (type2 ? 1.5F : 1.2F);
        float spin = (float) Math.sin(TargetEspState.elapsed * 1.667) * 180.0F;
        int col = color;
        if (type2) {
            int r = Mth.clamp((int) (ArgbUtil.red(color) * (1.0F - hurt) + 255.0F * hurt), 0, 255);
            int g = Mth.clamp((int) (ArgbUtil.green(color) * (1.0F - hurt)), 0, 255);
            int b = Mth.clamp((int) (ArgbUtil.blue(color) * (1.0F - hurt)), 0, 255);
            col = ArgbUtil.pack(r, g, b, ArgbUtil.alpha(color));
        }

        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        PoseStack ps = frame.poseStack();
        ps.pushPose();
        ps.translate(rel.x, rel.y + target.getBbHeight() * 0.5, rel.z);
        ps.rotate(MC.gameRenderer.mainCamera().rotation());
        ps.rotate(Axis.ZP.rotationDegrees(spin));
        TargetEspGeometry.emitLightBillboard(buffer, ps.last().pose(), size, TargetEspGeometry.mulAlpha(col, alpha));
        ps.popPose();
        TargetEspGeometry.drawAdditiveQuads(buffer, type2 ? TargetEspGeometry.TEX_TARGET1 : TargetEspGeometry.TEX_TARGET, true);
    }

    public static void renderPentagram(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, float hurt) {
        if ("Тип 2".equals(TargetEspSettings.pentagramType)) {
            renderPentagramHoop(frame, targetPos, target, color, alpha);
        } else {
            renderPentagramStar(frame, targetPos, target, color, alpha, hurt);
        }
    }

    private static void renderPentagramStar(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha, float hurt) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        float ease = TargetEspGeometry.easeOutCubic(alpha);
        if (ease <= 0.01F) return;

        float height = target.getBbHeight();
        float scale = Mth.lerp(ease, 0.52F, 1.0F) * TargetEspGeometry.easeOutBack(TargetEspState.fade);
        scale *= 1.0F + hurt * 0.18F;
        float pulse = 1.0F + 0.04F * (float) Math.sin(TargetEspState.elapsed * 3.1);
        float radius = Math.max(0.68F, target.getBbWidth() * 1.14F + 0.15F) * scale * pulse;

        Matrix4f pose = frame.poseStack().last().pose();
        BufferBuilder pentagramBuf = TargetEspGeometry.beginQuads();
        Vec3[] groundBasis = TargetEspGeometry.rotateBasis(TargetEspGeometry.upAlignedBasis(new Vec3(0.0, 1.0, 0.0)), -TargetEspState.elapsed * 0.55);
        drawPentagramPlane(pentagramBuf, pose, rel.add(0.0, 0.035, 0.0), groundBasis[0], groundBasis[1], radius * 1.32F,
                TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.18F), ease * 0.4F));

        double orbitYaw = TargetEspState.elapsed * 1.28 + target.getId() * 0.17;
        double tiltRad = Math.toRadians(34.0 + 9.0 * Math.sin(TargetEspState.elapsed * 0.7));
        Vec3 normal = new Vec3(Math.sin(tiltRad) * Math.cos(orbitYaw), Math.cos(tiltRad), Math.sin(tiltRad) * Math.sin(orbitYaw));
        Vec3[] mainBasis = TargetEspGeometry.rotateBasis(TargetEspGeometry.upAlignedBasis(normal), TargetEspState.elapsed * 0.82);
        Vec3 center = rel.add(0.0, height * 0.48, 0.0);
        drawPentagramPlane(pentagramBuf, pose, center, mainBasis[0], mainBasis[1], radius,
                TargetEspGeometry.mulAlpha(color, ease * (0.88F + hurt * 0.12F)));
        TargetEspGeometry.drawUntextured(pentagramBuf, TargetEspGeometry.PIPELINE_PENTAGRAM, true);

        float starR = radius * 0.85365856F;
        BufferBuilder glowBuf = TargetEspGeometry.beginQuads();
        TargetEspGeometry.emitWorldBillboard(glowBuf, pose, center.x, center.y, center.z, radius * (0.55F + hurt * 0.22F),
                TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.42F), ease * (0.16F + hurt * 0.14F)));
        TargetEspGeometry.emitWorldBillboard(glowBuf, pose, center.x, center.y, center.z, radius * 0.22F,
                TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.78F), ease * (0.28F + hurt * 0.2F)));

        for (int i = 0; i < 5; i++) {
            Vec3 v = pentagramVertex(center, mainBasis[0], mainBasis[1], starR, i);
            float pulseV = 0.72F + 0.28F * (float) Math.sin(TargetEspState.elapsed * 4.2 + i * 1.256637);
            TargetEspGeometry.emitWorldBillboard(glowBuf, pose, v.x, v.y, v.z, 0.11F * pulseV,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.88F), ease * 0.9F));
            TargetEspGeometry.emitWorldBillboard(glowBuf, pose, v.x, v.y, v.z, 0.2F * pulseV,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.5F), ease * 0.32F));
        }

        int[] starOrder = {0, 2, 4, 1, 3};
        for (int i = 0; i < 3; i++) {
            float prog = (TargetEspState.elapsed * 0.42F + i / 3.0F) % 1.0F;
            float segPos = prog * 5.0F;
            int idx = Math.min(4, (int) segPos);
            float frac = segPos - idx;
            Vec3 p0 = pentagramVertex(center, mainBasis[0], mainBasis[1], starR, starOrder[idx]);
            Vec3 p1 = pentagramVertex(center, mainBasis[0], mainBasis[1], starR, starOrder[(idx + 1) % 5]);
            Vec3 pt = p0.lerp(p1, frac);
            float sz = 0.09F - i * 0.015F;
            TargetEspGeometry.emitWorldBillboard(glowBuf, pose, pt.x, pt.y, pt.z, sz,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.92F), ease * (0.7F - i * 0.16F)));
            TargetEspGeometry.emitWorldBillboard(glowBuf, pose, pt.x, pt.y, pt.z, sz * 2.1F,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.55F), ease * (0.28F - i * 0.06F)));
        }

        for (int i = 0; i < 5; i++) {
            double ang = TargetEspState.elapsed * 1.55 + i * Math.PI * 2.0 / 5.0;
            Vec3 pt = center.add(mainBasis[0].scale(Math.cos(ang) * radius * 1.04)).add(mainBasis[1].scale(Math.sin(ang) * radius * 1.04));
            TargetEspGeometry.emitWorldBillboard(glowBuf, pose, pt.x, pt.y, pt.z, 0.07F,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.7F), ease * 0.48F));
        }

        TargetEspGeometry.drawAdditiveQuads(glowBuf, TargetEspGeometry.TEX_BLOOM_WORLD, true);
    }

    private static void renderPentagramHoop(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int color, float alpha) {
        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        float ease = TargetEspGeometry.easeOutCubic(alpha);
        float height = target.getBbHeight();
        float scale = Mth.lerp(ease, 0.68F, 1.0F);
        float radius = Math.max(0.72F, target.getBbWidth() * 1.15F + 0.16F) * scale;
        double yaw = TargetEspState.elapsed * 2.0 + target.getId() * 0.17;
        double tilt = Math.toRadians(22.0);
        Vec3 normal = new Vec3(Math.sin(tilt) * Math.cos(yaw), Math.cos(tilt), Math.sin(tilt) * Math.sin(yaw));
        Vec3[] basis = TargetEspGeometry.orthonormalBasis(normal);
        Vec3 center = rel.add(0.0, height * 0.46F, 0.0);
        Matrix4f pose = frame.poseStack().last().pose();

        BufferBuilder ringBuf = TargetEspGeometry.beginQuads();
        TargetEspGeometry.emitPlaneQuad(ringBuf, pose, center, basis[0], basis[1], radius * 2.72F,
                TargetEspGeometry.mulAlpha(color, ease * 0.22F));
        TargetEspGeometry.emitPlaneQuad(ringBuf, pose, center, basis[0], basis[1], radius * 2.6667F,
                TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.48F), ease * 0.94F));
        TargetEspGeometry.drawUntextured(ringBuf, TargetEspGeometry.PIPELINE_RING_DEPTH);

        BufferBuilder cometBuf = TargetEspGeometry.beginQuads();
        double baseAng = TargetEspState.elapsed * 5.0;
        for (int i = 0; i < 13; i++) {
            float fade = 1.0F - i / 13.0F;
            double ang = baseAng - i * 0.075;
            Vec3 pt = center.add(basis[0].scale(Math.cos(ang) * radius)).add(basis[1].scale(Math.sin(ang) * radius));
            float a = ease * fade * fade * 0.42F;
            float sz = 0.07F + fade * 0.105F;
            TargetEspGeometry.emitWorldBillboard(cometBuf, pose, pt.x, pt.y, pt.z, sz,
                    TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(color, 0.72F), a));
        }
        TargetEspGeometry.drawAdditiveQuads(cometBuf, TargetEspGeometry.TEX_BLOOM_WORLD, true);
    }

    private static void drawPentagramPlane(BufferBuilder buffer, Matrix4f pose, Vec3 center, Vec3 axisX, Vec3 axisY, float size, int color) {
        TargetEspGeometry.emitPlaneQuad(buffer, pose, center, axisX, axisY, size * 2.0F / 0.82F, color);
    }

    private static Vec3 pentagramVertex(Vec3 center, Vec3 axisX, Vec3 axisY, float radius, int index) {
        double ang = (Math.PI / 2) + index * Math.PI * 2.0 / 5.0;
        return center.add(axisX.scale(Math.cos(ang) * radius)).add(axisY.scale(Math.sin(ang) * radius));
    }
}
