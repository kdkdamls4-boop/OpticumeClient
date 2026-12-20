package dev.opticumeclient.client.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

/**
 * Shared Yandex-Music "My Vibe"-inspired organic plasma / Fire Ring renderer using pure float-SDF
 * glow lobes and soft radial light streaks (zero legacy OpenGL, safe inside HUD and Main Menu).
 */
public final class FireRingRenderer {
    private FireRingRenderer() {
    }

    public static void renderFireRing(GuiGraphicsExtractor context, float cx, float cy, float baseRadius,
                                      float time, float[] bands4, int c1, int c2, float alpha, boolean compact) {
        if (baseRadius <= 0.5f || alpha <= 0.01f) return;

        float bass = bands4 != null && bands4.length > 0 ? clamp01(bands4[0]) : 0.0f;
        float mid = bands4 != null && bands4.length > 1 ? clamp01(bands4[1]) : bass * 0.7f;
        float hiMid = bands4 != null && bands4.length > 2 ? clamp01(bands4[2]) : mid * 0.7f;
        float treble = bands4 != null && bands4.length > 3 ? clamp01(bands4[3]) : hiMid * 0.6f;

        float energy = bass * 0.55f + mid * 0.30f + treble * 0.15f;
        int warmCore = ColorUtils.interpolateColor(c1, 0xFFFF9A1F, 0.35f);
        int hotTint = ColorUtils.interpolateColor(c2, 0xFFFF2E6E, 0.32f);
        int brightHighlight = ColorUtils.interpolateColor(c1, 0xFFFFE57F, 0.52f);

        // 1. Soft radial light-ray streaks (behind plasma lobes)
        int rayCount = compact ? 6 : 10;
        float rayLenBase = baseRadius * (compact ? 0.55f : 0.65f);
        float rayThickness = Math.max(1.1f, baseRadius * (compact ? 0.24f : 0.14f));
        Matrix3x2fStack pose = context.pose();
        for (int i = 0; i < rayCount; i++) {
            float band = (i % 4 == 0) ? bass : (i % 4 == 1 ? mid : (i % 4 == 2 ? hiMid : treble));
            float phase = (float) (i * (Math.PI * 2.0 / rayCount)) + time * (i % 2 == 0 ? 0.22f : -0.17f);
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 2.1f + i * 1.7f);
            float len = rayLenBase * (0.45f + 0.45f * pulse + 1.15f * band);
            float startR = baseRadius * (compact ? 0.38f : 0.62f);
            int rayCol = ColorUtils.interpolateColor(warmCore, hotTint, (i / (float) rayCount));
            int rayAlpha = Math.round((22.0f + 58.0f * band) * alpha);
            if (rayAlpha < 2) continue;

            pose.pushMatrix();
            try {
                pose.translate(cx, cy);
                pose.rotate(phase);
                Render2DHelper.drawGradientRoundedRectFloat(
                        context,
                        startR,
                        -rayThickness * 0.5f,
                        len,
                        rayThickness,
                        rayThickness * 0.5f,
                        ColorUtils.withAlpha(rayCol, rayAlpha),
                        ColorUtils.withAlpha(rayCol, rayAlpha),
                        ColorUtils.withAlpha(rayCol, 0),
                        ColorUtils.withAlpha(rayCol, 0)
                );
            } finally {
                pose.popMatrix();
            }
        }

        // 2. Rotating blurred plasma lobes creating organic liquid aura
        int lobeCount = compact ? 5 : 6;
        float glowPad = compact ? (baseRadius * 0.55f) : (baseRadius * 0.42f);
        for (int i = 0; i < lobeCount; i++) {
            float band = switch (i % 4) {
                case 0 -> bass;
                case 1 -> mid;
                case 2 -> hiMid;
                default -> treble;
            };
            float speed = (i % 2 == 0 ? 0.65f : -0.48f) + energy * 0.35f;
            float angle = (float) (i * (Math.PI * 2.0 / lobeCount)) + time * speed;
            float wobble = (float) Math.sin(time * (1.25f + i * 0.22f) + i * 1.9f);
            float dist = baseRadius * (compact ? (0.14f + 0.14f * band) : (0.16f + 0.18f * band + 0.05f * wobble));
            float lx = cx + (float) Math.cos(angle) * dist;
            float ly = cy + (float) Math.sin(angle) * dist;
            float lobeR = baseRadius * (compact ? (0.64f + 0.28f * band) : (0.82f + 0.24f * band + 0.06f * wobble));

            int baseCol = switch (i % 3) {
                case 0 -> warmCore;
                case 1 -> hotTint;
                default -> brightHighlight;
            };
            int lobeGlowA = Math.round((34.0f + 56.0f * band) * alpha);
            int lobeCoreA = Math.round((28.0f + 46.0f * band) * alpha);
            Render2DHelper.drawGlow(context, lx - lobeR, ly - lobeR, lobeR * 2.0f, lobeR * 2.0f, glowPad,
                    ColorUtils.withAlpha(baseCol, lobeGlowA));
            Render2DHelper.drawCircle(context, lx, ly, lobeR * (compact ? 0.72f : 0.80f),
                    ColorUtils.withAlpha(baseCol, lobeCoreA));
        }

        // 3. Pulsing center energy core
        float coreR = baseRadius * (compact ? (0.42f + 0.18f * bass) : (0.62f + 0.14f * bass));
        Render2DHelper.drawCircle(context, cx, cy, coreR,
                ColorUtils.withAlpha(brightHighlight, Math.round((compact ? 110.0f : 56.0f + 48.0f * energy) * alpha)));
        if (compact) {
            Render2DHelper.drawCircle(context, cx, cy, coreR * 0.48f,
                    ColorUtils.withAlpha(0xFFFFFFFF, Math.round((150.0f + 95.0f * treble) * alpha)));
        }
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) return 0.0f;
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
