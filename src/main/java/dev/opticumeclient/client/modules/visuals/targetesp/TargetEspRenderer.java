package dev.opticumeclient.client.modules.visuals.targetesp;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspCardsRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspCrystalRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspGhostRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspLightningRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspPredictionRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspRingRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.modes.TargetEspSquarePentagramRenderer;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspGeometry;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspSettings;
import dev.opticumeclient.client.modules.visuals.targetesp.state.TargetEspState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Public facade and frame/dispatch coordinator for TargetESP &amp; Prediction 3D visuals.
 * Delegates state, settings, shared geometry, and per-mode rendering to
 * {@code targetesp.state} and {@code targetesp.modes}.
 */
public final class TargetEspRenderer {
    private TargetEspRenderer() {
    }

    public static boolean hasActiveTarget() {
        return TargetEspState.hasActiveTarget();
    }

    public static void beginWorldFrame() {
        SurfaceLightingPass.resetFrame();
        TargetEspState.inWorldFrame = true;
        TargetEspState.deferredFrame = null;
        TargetEspState.deferredTarget = null;
        TargetEspState.deferredMode = null;
        TargetEspState.savedProjBuffer = RenderSystem.getProjectionMatrixBuffer();
        TargetEspState.savedProjType = RenderSystem.getProjectionType();
    }

    public static void renderDeferred() {
        TargetEspState.inWorldFrame = false;
        if (TargetEspState.deferredFrame != null && TargetEspState.deferredMode != null) {
            GpuBufferSlice prevProj = RenderSystem.getProjectionMatrixBuffer();
            ProjectionType prevType = RenderSystem.getProjectionType();
            TargetEspFrame frame = TargetEspState.deferredFrame;
            LivingEntity target = TargetEspState.deferredTarget;
            String mode = TargetEspState.deferredMode;
            int first = TargetEspState.deferredFirstColor;
            int second = TargetEspState.deferredSecondColor;
            TargetEspState.deferredFrame = null;
            TargetEspState.deferredTarget = null;
            TargetEspState.deferredMode = null;

            try {
                RenderSystem.setProjectionMatrix(TargetEspState.savedProjBuffer, TargetEspState.savedProjType);
                render(frame, target, mode, first, second);
            } finally {
                RenderSystem.setProjectionMatrix(prevProj, prevType);
            }
        }
    }

    public static void renderFadeOut(TargetEspFrame frame) {
        if (TargetEspState.activeTarget != null && TargetEspState.fade > 0.01F) {
            render(frame, null, TargetEspState.lastMode, TargetEspState.lastFirstColor, TargetEspState.lastSecondColor);
        }
    }

    public static void render(TargetEspFrame frame, LivingEntity target, String mode, int first, int second) {
        if (TargetEspState.inWorldFrame && TargetEspSettings.surfaceLighting
                && ("Призраки".equals(mode) || "Кристалики".equals(mode) || "Молнии".equals(mode))
                && (target != null && target.isAlive() || hasActiveTarget())) {
            SurfaceLightingPass.captureScene();
        }

        if (TargetEspState.inWorldFrame && shouldDeferMode(mode)) {
            TargetEspState.deferredFrame = frame;
            TargetEspState.deferredTarget = target;
            TargetEspState.deferredMode = mode;
            TargetEspState.deferredFirstColor = first;
            TargetEspState.deferredSecondColor = second;
            return;
        }

        long nowMs = System.currentTimeMillis();
        float dt = TargetEspState.lastFrameMs == 0L ? 0.0F : Math.min(0.1F, (float) (nowMs - TargetEspState.lastFrameMs) / 1000.0F);
        TargetEspState.lastFrameMs = nowMs;
        boolean alive = target != null && target.isAlive();
        if (alive) {
            TargetEspState.lastFirstColor = first;
            TargetEspState.lastSecondColor = second;
        }

        boolean isJelly = "Кольцо".equals(mode) && "Тип 3".equals(TargetEspSettings.ringType);
        float fadeTime = isJelly ? 1.0F : 0.3F;
        TargetEspState.fade = TargetEspGeometry.moveTowards(TargetEspState.fade, alive ? 1.0F : 0.0F, dt / fadeTime);
        if (alive) {
            TargetEspState.activeTarget = target;
        }

        if (!TargetEspState.lastMode.equals(mode)) {
            if ("Молнии".equals(TargetEspState.lastMode) && "Тип 3".equals(TargetEspState.lastLightningType)) {
                TargetEspLightning.releaseGpuResources();
            }
            TargetEspState.resetModeState();
            TargetEspState.lastMode = mode;
        }

        boolean isCrystal4 = "Кристалики".equals(mode) && "Тип 4".equals(TargetEspSettings.crystalType);
        float crystal4Delta = TargetEspState.crystal4LastMs == 0L ? 0.0F : (float) (nowMs - TargetEspState.crystal4LastMs) / 1000.0F;
        if (isCrystal4) {
            TargetEspState.crystal4Fade += ((alive ? 1.0F : 0.0F) - TargetEspState.crystal4Fade)
                    * (float) Math.sin(Math.min(crystal4Delta / 0.15F, 1.0F) * Math.PI / 2.0);
            TargetEspState.fade = TargetEspState.crystal4Fade;
            TargetEspState.crystal4LastMs = nowMs;
        } else {
            TargetEspState.crystal4LastMs = 0L;
            TargetEspState.crystal4Fade = 0.0F;
            TargetEspState.crystal4HurtAnim = 0.0F;
        }

        if (TargetEspState.activeTarget != null && TargetEspState.fade > (isCrystal4 ? 0.001F : 0.01F)) {
            TargetEspState.elapsed += dt;
            float partialTick = frame.deltaTracker().getGameTimeDeltaPartialTick(true);
            LivingEntity active = TargetEspState.activeTarget;
            Vec3 targetPos = new Vec3(
                    Mth.lerp(partialTick, active.xOld, active.getX()),
                    Mth.lerp(partialTick, active.yOld, active.getY()),
                    Mth.lerp(partialTick, active.zOld, active.getZ()));
            float hurt = active.hurtDuration <= 0 ? 0.0F : Mth.clamp((float) active.hurtTime / active.hurtDuration, 0.0F, 1.0F);
            int hurtFirst = TargetEspSettings.redOnHit ? ArgbUtil.lerpVec(first, -65536, hurt) : first;
            int hurtSecond = TargetEspSettings.redOnHit ? ArgbUtil.lerpVec(second, -65536, hurt) : second;
            float alpha = isCrystal4 ? TargetEspState.fade : TargetEspGeometry.smoothstep(TargetEspState.fade);
            boolean useSurfaceLight = TargetEspSettings.surfaceLighting
                    && ("Призраки".equals(mode) || "Кристалики".equals(mode) || "Молнии".equals(mode));
            SurfaceLightingPass.begin(useSurfaceLight, frame.poseStack().last().pose());

            try {
                switch (mode) {
                    case "Кольцо" -> TargetEspRingRenderer.render(
                            frame, targetPos, active, first, second, hurtFirst, alpha, partialTick, dt, nowMs, alive);
                    case "Призраки" -> TargetEspGhostRenderer.render(
                            frame, targetPos, active, hurtFirst, hurtSecond, alpha, TargetEspState.fade, dt, partialTick, alive);
                    case "Кристалики" -> TargetEspCrystalRenderer.render(
                            frame, targetPos, active, first, second, hurtFirst, alpha, crystal4Delta, nowMs);
                    case "Карты" -> TargetEspCardsRenderer.render(
                            frame, targetPos, active, hurtFirst, hurtSecond, alpha, hurt);
                    case "Молнии" -> TargetEspLightningRenderer.render(
                            frame, targetPos, active, first, hurtFirst, alpha, partialTick, nowMs, alive);
                    case "Квадрат" -> TargetEspSquarePentagramRenderer.renderSquare(
                            frame, targetPos, active, hurtFirst, alpha);
                    case "Пентограмма" -> TargetEspSquarePentagramRenderer.renderPentagram(
                            frame, targetPos, active, hurtFirst, alpha, hurt);
                    default -> {
                    }
                }
            } finally {
                SurfaceLightingPass.flush(frame.projection());
            }
        } else {
            if (!alive) {
                TargetEspState.activeTarget = null;
            }
            TargetEspState.clearGhostTrails();
            TargetEspState.ghostType4Nodes.clear();
            TargetEspState.ghostType7Nodes.clear();
        }
    }

    private static boolean shouldDeferMode(String mode) {
        if ("Молнии".equals(mode)) return TargetEspSettings.lightningThroughWalls;
        if ("Кристалики".equals(mode)) return TargetEspSettings.crystalsThroughWalls;
        return true;
    }

    public static void releaseGpuResources() {
        TargetEspState.releaseAll();
        GlowDistortionPass.INSTANCE.close();
        EspBloomPass.releaseGpuResources();
        SurfaceLightingPass.releaseGpuResources();
        TargetEspLightning.releaseGpuResources();
    }

    public static void setSettings(
            float speed, String ring, int souls, boolean hitRed, String ghost,
            String crystal, boolean crystalWalls, String lightning, boolean lightningWalls,
            boolean lighting, String square
    ) {
        TargetEspSettings.setSettings(speed, ring, souls, hitRed, ghost, crystal, crystalWalls, lightning, lightningWalls, lighting, square);
    }

    public static void setDistortionSettings(boolean enabled, float strength) {
        TargetEspSettings.setDistortionSettings(enabled, strength);
    }

    public static void setGhostSettings(boolean glow, boolean throughWalls) {
        TargetEspSettings.setGhostSettings(glow, throughWalls);
    }

    public static void setJellySettings(boolean throughWalls, float particleSize, int layers) {
        TargetEspSettings.setJellySettings(throughWalls, particleSize, layers);
    }

    public static void setExtraSettings(String pentagram, int cards, float speed, boolean throughWalls) {
        TargetEspSettings.setExtraSettings(pentagram, cards, speed, throughWalls);
    }

    public static void renderPredictionVisuals(
            TargetEspFrame frame,
            List<List<Vec3>> worldPaths,
            List<Integer> pathColors,
            List<Vec3> landingCenters,
            List<Integer> landingColors,
            List<Vec3> pearlCenters,
            List<Integer> pearlColors,
            float beamWidth,
            boolean throughWalls
    ) {
        TargetEspPredictionRenderer.renderPredictionVisuals(
                frame, worldPaths, pathColors, landingCenters, landingColors,
                pearlCenters, pearlColors, beamWidth, throughWalls);
    }
}
