package dev.opticumeclient.client.modules.visuals.targetesp.modes;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.opticumeclient.client.modules.visuals.targetesp.ArgbUtil;
import dev.opticumeclient.client.modules.visuals.targetesp.EspResources;
import dev.opticumeclient.client.modules.visuals.targetesp.PipelineBuilder;
import dev.opticumeclient.client.modules.visuals.targetesp.TargetEspFrame;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspSettings;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders Playing Cards TargetESP mode with procedural suits and depth-sorted front/back faces.
 */
public final class TargetEspCardsRenderer {
    private static final Minecraft MC = Minecraft.getInstance();

    private static final RenderPipeline CARD_PIPELINE = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_cards")
            .vertexShader(EspResources.shader("target_esp_crystal"))
            .fragmentShader(EspResources.shader("target_esp_crystal"))
            .depthTest(CompareOp.GREATER_THAN_OR_EQUAL)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.TRANSLUCENT)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();
    private static final RenderPipeline CARD_PIPELINE_NO_DEPTH = PipelineBuilder.create(PipelineBuilder.PROJECTION_SNIPPET)
            .location("opticumeclient/target_esp_cards_no_depth")
            .vertexShader(EspResources.shader("target_esp_crystal"))
            .fragmentShader(EspResources.shader("target_esp_crystal"))
            .depthTest(CompareOp.ALWAYS_PASS)
            .writeDepth(false)
            .cull(false)
            .blend(BlendFunction.TRANSLUCENT)
            .vertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
            .build();

    private static final int SUIT_SPADES = 0;
    private static final int SUIT_HEARTS = 1;
    private static final int SUIT_DIAMONDS = 2;
    private static final int SUIT_CLUBS = 3;
    private static final float CARD_HALF_W = 0.31F;
    private static final float CARD_HALF_H = 0.44F;
    private static final float CARD_CORNER = 0.06F;
    private static final int CARD_FACE = 0xFFF7F3EA;
    private static final int SUIT_RED = 0xFFD8263A;
    private static final int SUIT_BLACK = 0xFF16161C;

    private static final float HEART_CENTER_Y = 0.156F;
    private static final float SPADE_CENTER_Y = 0.1F;
    private static final float[] HEART_OUTLINE = buildHeartOutline(1.0F, 1.0F, HEART_CENTER_Y, false);
    private static final float[] SPADE_OUTLINE = buildHeartOutline(0.9F, 0.85F, SPADE_CENTER_Y, true);

    private record CardState(int index, int suit, Vec3 pos, Quaternionf rotation, double distSq) {
    }

    private TargetEspCardsRenderer() {
    }

    public static void render(TargetEspFrame frame, Vec3 targetPos, LivingEntity target, int accent, int second, float alpha, float hurt) {
        if (alpha <= 0.01F) {
            return;
        }

        Vec3 rel = targetPos.subtract(MC.gameRenderer.mainCamera().position());
        float appear = TargetEspGeometry.easeOutCubic(alpha);
        float time = TargetEspState.elapsed * TargetEspSettings.cardSpeed;
        float height = target.getBbHeight();
        float size = Mth.clamp(height / 1.8F, 0.6F, 1.6F) * (0.55F + 0.45F * appear);
        double radius = (target.getBbWidth() * 0.9F + 0.55F) * (0.7F + 0.3F * appear);
        float hitSpin = hurt * hurt * 360.0F;

        int cardCount = TargetEspSettings.cardCount;
        List<CardState> cards = new ArrayList<>(cardCount);
        for (int i = 0; i < cardCount; i++) {
            float phase = (float) i / cardCount;
            double angle = time * 0.9F + phase * Math.PI * 2.0;
            double bob = Math.sin(time * 2.1F + i * 1.7F) * 0.12 * height / 1.8F;
            double y = height * 0.55 + bob + Math.sin(angle * 2.0 + i) * 0.05;
            Vec3 pos = rel.add(Math.cos(angle) * radius, y, Math.sin(angle) * radius);

            float yaw = (float) Math.atan2(Math.cos(angle), Math.sin(angle));
            float wobble = (float) Math.toRadians(Math.sin(time * 1.3F + i * 2.3F) * 22.0F + hitSpin);
            float tilt = (float) Math.toRadians(Math.sin(time * 1.7F + i * 0.9F) * 12.0F - 8.0F);
            float roll = (float) Math.toRadians(Math.sin(time * 1.1F + i * 1.3F) * 14.0F);
            Quaternionf rotation = new Quaternionf().rotateY(yaw + wobble).rotateX(tilt).rotateZ(roll);
            cards.add(new CardState(i, i % 4, pos, rotation, pos.lengthSqr()));
        }

        cards.sort((a, b) -> Double.compare(b.distSq(), a.distSq()));

        PoseStack poseStack = frame.poseStack();
        BufferBuilder glow = TargetEspGeometry.beginQuads();
        for (CardState card : cards) {
            int glowColor = TargetEspGeometry.mulAlpha(
                    card.suit() == SUIT_HEARTS || card.suit() == SUIT_DIAMONDS ? ArgbUtil.lerp(accent, SUIT_RED, 0.35F) : accent,
                    appear * 0.55F);
            TargetEspGeometry.emitPoseBillboard(glow, poseStack, card.pos().x, card.pos().y, card.pos().z, size * 1.25F, glowColor);
        }
        TargetEspGeometry.drawAdditiveQuads(glow, TargetEspGeometry.TEX_BLOOM_WORLD, true);

        BufferBuilder buffer = TargetEspGeometry.beginQuads();
        Vector3f normal = new Vector3f();
        for (CardState card : cards) {
            poseStack.pushPose();
            poseStack.translate(card.pos().x, card.pos().y, card.pos().z);
            poseStack.rotate(card.rotation());
            poseStack.scale(size, size, size);
            Matrix4f pose = poseStack.last().pose();

            card.rotation().transform(normal.set(0.0F, 0.0F, 1.0F));
            boolean facing = normal.x * -card.pos().x + normal.y * -card.pos().y + normal.z * -card.pos().z > 0.0;
            if (facing) {
                drawCardFace(buffer, pose, card.suit(), accent, appear);
            } else {
                poseStack.rotate(Axis.YP.rotationDegrees(180.0F));
                drawCardBack(buffer, poseStack.last().pose(), card.suit(), accent, second, appear);
            }
            poseStack.popPose();
        }
        TargetEspGeometry.drawUntextured(buffer, TargetEspSettings.cardsThroughWalls ? CARD_PIPELINE_NO_DEPTH : CARD_PIPELINE);
    }

    private static void drawCardFace(BufferBuilder buffer, Matrix4f pose, int suit, int accent, float alpha) {
        int suitColor = TargetEspGeometry.mulAlpha(suit == SUIT_HEARTS || suit == SUIT_DIAMONDS ? SUIT_RED : SUIT_BLACK, alpha);
        cardRoundRect(buffer, pose, 0.0F, 0.0F, CARD_HALF_W, CARD_HALF_H, CARD_CORNER, TargetEspGeometry.mulAlpha(accent, alpha * 0.95F));
        cardRoundRect(buffer, pose, 0.0F, 0.0F, CARD_HALF_W - 0.018F, CARD_HALF_H - 0.018F, CARD_CORNER - 0.012F, TargetEspGeometry.mulAlpha(CARD_FACE, alpha * 0.96F));
        cardRoundRect(buffer, pose, 0.0F, 0.0F, CARD_HALF_W - 0.045F, CARD_HALF_H - 0.045F, CARD_CORNER - 0.03F,
                TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(accent, 0.82F), alpha * 0.35F));
        cardRoundRect(buffer, pose, 0.0F, 0.0F, CARD_HALF_W - 0.052F, CARD_HALF_H - 0.052F, CARD_CORNER - 0.034F, TargetEspGeometry.mulAlpha(CARD_FACE, alpha * 0.96F));
        drawSuit(buffer, pose, suit, 0.0F, 0.0F, 0.13F, false, suitColor);
        drawSuit(buffer, pose, suit, -CARD_HALF_W + 0.085F, CARD_HALF_H - 0.1F, 0.042F, false, suitColor);
        drawSuit(buffer, pose, suit, CARD_HALF_W - 0.085F, -CARD_HALF_H + 0.1F, 0.042F, true, suitColor);
    }

    private static void drawCardBack(BufferBuilder buffer, Matrix4f pose, int suit, int accent, int second, float alpha) {
        int dark = TargetEspGeometry.mulAlpha(ArgbUtil.lerp(accent, 0xFF000000, 0.55F), alpha * 0.95F);
        int light = TargetEspGeometry.mulAlpha(TargetEspGeometry.lerpWhite(accent, 0.75F), alpha * 0.9F);
        cardRoundRect(buffer, pose, 0.0F, 0.0F, CARD_HALF_W, CARD_HALF_H, CARD_CORNER, TargetEspGeometry.mulAlpha(CARD_FACE, alpha * 0.95F));
        cardGradientRect(buffer, pose, CARD_HALF_W - 0.03F, CARD_HALF_H - 0.03F,
                TargetEspGeometry.mulAlpha(accent, alpha * 0.95F), TargetEspGeometry.mulAlpha(second, alpha * 0.95F));
        float cell = 0.075F;
        for (float y = -CARD_HALF_H + 0.07F; y <= CARD_HALF_H - 0.069F; y += cell) {
            for (float x = -CARD_HALF_W + 0.07F; x <= CARD_HALF_W - 0.069F; x += cell) {
                cardQuad(buffer, pose, x, y + 0.022F, x + 0.016F, y, x, y - 0.022F, x - 0.016F, y, TargetEspGeometry.mulAlpha(light, 0.3F));
            }
        }
        cardEllipse(buffer, pose, 0.0F, 0.0F, 0.135F, 0.135F, light);
        cardEllipse(buffer, pose, 0.0F, 0.0F, 0.115F, 0.115F, dark);
        drawSuit(buffer, pose, suit, 0.0F, 0.0F, 0.07F, false, light);
    }

    private static float[] buildHeartOutline(float scaleX, float scaleY, float shiftY, boolean invert) {
        int n = 96;
        float[] pts = new float[n * 2];
        for (int i = 0; i <= n / 2; i++) {
            double t = Math.PI * 2.0 * i / n;
            double sin = Math.sin(t);
            double x = sin * sin * sin;
            double y = (13.0 * Math.cos(t) - 5.0 * Math.cos(2.0 * t) - 2.0 * Math.cos(3.0 * t) - Math.cos(4.0 * t)) / 16.0;
            float px = (float) (x * scaleX);
            float py = (float) ((invert ? -y : y) * scaleY + shiftY);
            pts[i * 2] = px;
            pts[i * 2 + 1] = py;
            int mirror = (n - i) % n;
            pts[mirror * 2] = -px;
            pts[mirror * 2 + 1] = py;
        }
        pts[0] = 0.0F;
        pts[n] = 0.0F;
        return pts;
    }

    private static void drawSuit(BufferBuilder buffer, Matrix4f pose, int suit, float cx, float cy, float s, boolean flip, int color) {
        float d = flip ? -1.0F : 1.0F;
        switch (suit) {
            case SUIT_HEARTS -> fillOutline(buffer, pose, HEART_OUTLINE, HEART_CENTER_Y, cx, cy, s, d, color);
            case SUIT_DIAMONDS -> cardQuad(buffer, pose, cx, cy + s, cx + 0.72F * s, cy, cx, cy - s, cx - 0.72F * s, cy, color);
            case SUIT_CLUBS -> {
                cardEllipse(buffer, pose, cx, cy + 0.44F * s * d, 0.36F * s, 0.36F * s, color);
                cardEllipse(buffer, pose, cx - 0.42F * s * d, cy - 0.1F * s * d, 0.36F * s, 0.36F * s, color);
                cardEllipse(buffer, pose, cx + 0.42F * s * d, cy - 0.1F * s * d, 0.36F * s, 0.36F * s, color);
                cardEllipse(buffer, pose, cx, cy + 0.08F * s * d, 0.22F * s, 0.22F * s, color);
                suitStem(buffer, pose, cx, cy, s, d, -0.1F, color);
            }
            default -> {
                fillOutline(buffer, pose, SPADE_OUTLINE, SPADE_CENTER_Y, cx, cy, s, d, color);
                suitStem(buffer, pose, cx, cy, s, d, -0.2F, color);
            }
        }
    }

    private static void fillOutline(BufferBuilder buffer, Matrix4f pose, float[] outline, float centerY, float cx, float cy, float s, float d, int color) {
        int n = outline.length / 2;
        float oy = cy + centerY * s * d;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            cardTriangle(buffer, pose, cx, oy,
                    cx + outline[i * 2] * s * d, cy + outline[i * 2 + 1] * s * d,
                    cx + outline[j * 2] * s * d, cy + outline[j * 2 + 1] * s * d, color);
        }
    }

    private static void suitStem(BufferBuilder buffer, Matrix4f pose, float cx, float cy, float s, float d, float top, int color) {
        int slices = 8;
        for (int i = 0; i < slices; i++) {
            float k0 = (float) i / slices;
            float k1 = (float) (i + 1) / slices;
            float y0 = Mth.lerp(k0, top, -1.0F);
            float y1 = Mth.lerp(k1, top, -1.0F);
            float w0 = 0.05F + 0.31F * k0 * k0;
            float w1 = 0.05F + 0.31F * k1 * k1;
            cardQuad(buffer, pose,
                    cx - w0 * s, cy + y0 * s * d,
                    cx - w1 * s, cy + y1 * s * d,
                    cx + w1 * s, cy + y1 * s * d,
                    cx + w0 * s, cy + y0 * s * d, color);
        }
    }

    private static void cardRoundRect(BufferBuilder buffer, Matrix4f pose, float cx, float cy, float hw, float hh, float r, int color) {
        r = Mth.clamp(r, 0.0F, Math.min(hw, hh));
        cardQuad(buffer, pose, cx - hw + r, cy - hh, cx + hw - r, cy - hh, cx + hw - r, cy + hh, cx - hw + r, cy + hh, color);
        cardQuad(buffer, pose, cx - hw, cy - hh + r, cx - hw + r, cy - hh + r, cx - hw + r, cy + hh - r, cx - hw, cy + hh - r, color);
        cardQuad(buffer, pose, cx + hw - r, cy - hh + r, cx + hw, cy - hh + r, cx + hw, cy + hh - r, cx + hw - r, cy + hh - r, color);
        if (r > 0.0F) {
            cardArc(buffer, pose, cx + hw - r, cy + hh - r, r, 0.0F, color);
            cardArc(buffer, pose, cx - hw + r, cy + hh - r, r, 90.0F, color);
            cardArc(buffer, pose, cx - hw + r, cy - hh + r, r, 180.0F, color);
            cardArc(buffer, pose, cx + hw - r, cy - hh + r, r, 270.0F, color);
        }
    }

    private static void cardGradientRect(BufferBuilder buffer, Matrix4f pose, float hw, float hh, int top, int bottom) {
        Vector4f t = ArgbUtil.toVector4f(top);
        Vector4f b = ArgbUtil.toVector4f(bottom);
        TargetEspGeometry.putVertex(buffer, pose, -hw, -hh, 0.0F, 0.0F, 0.0F, b);
        TargetEspGeometry.putVertex(buffer, pose, hw, -hh, 0.0F, 0.0F, 0.0F, b);
        TargetEspGeometry.putVertex(buffer, pose, hw, hh, 0.0F, 0.0F, 0.0F, t);
        TargetEspGeometry.putVertex(buffer, pose, -hw, hh, 0.0F, 0.0F, 0.0F, t);
    }

    private static void cardArc(BufferBuilder buffer, Matrix4f pose, float cx, float cy, float r, float startDeg, int color) {
        int segments = 4;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.toRadians(startDeg + 90.0 * i / segments);
            double a1 = Math.toRadians(startDeg + 90.0 * (i + 1) / segments);
            cardTriangle(buffer, pose, cx, cy,
                    cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r,
                    cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r, color);
        }
    }

    private static void cardEllipse(BufferBuilder buffer, Matrix4f pose, float cx, float cy, float rx, float ry, int color) {
        int segments = 40;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            cardTriangle(buffer, pose, cx, cy,
                    cx + (float) Math.cos(a0) * rx, cy + (float) Math.sin(a0) * ry,
                    cx + (float) Math.cos(a1) * rx, cy + (float) Math.sin(a1) * ry, color);
        }
    }

    private static void cardTriangle(BufferBuilder buffer, Matrix4f pose, float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        cardQuad(buffer, pose, x0, y0, x1, y1, x2, y2, x2, y2, color);
    }

    private static void cardQuad(BufferBuilder buffer, Matrix4f pose,
                                 float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        Vector4f c = ArgbUtil.toVector4f(color);
        TargetEspGeometry.putVertex(buffer, pose, x0, y0, 0.0F, 0.0F, 0.0F, c);
        TargetEspGeometry.putVertex(buffer, pose, x1, y1, 0.0F, 0.0F, 0.0F, c);
        TargetEspGeometry.putVertex(buffer, pose, x2, y2, 0.0F, 0.0F, 0.0F, c);
        TargetEspGeometry.putVertex(buffer, pose, x3, y3, 0.0F, 0.0F, 0.0F, c);
    }
}
