package dev.opticumeclient.client.autobuy;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages subtle anti-AFK head rotation and micro-jitter state for {@link AutoBuyEngine}.
 */
final class AutoBuyAfkController {
    private static final Random RNG = ThreadLocalRandom.current();

    private float targetAfkYaw = Float.NaN;
    private float targetAfkPitch = Float.NaN;
    private int afkRotateTicks = 0;
    private int afkPauseTicks = 0;
    private boolean isAfkRotating = false;
    private boolean afkInitDone = false;
    private float currentAfkSpeed = 8.0F;
    private float speedJitterMultiplier = 1.0F;
    private int speedJitterTimer = 0;

    void tickSpeedJitter() {
        this.speedJitterTimer++;
        if (this.speedJitterTimer >= 3) {
            this.speedJitterTimer = 0;
            this.speedJitterMultiplier = 0.9F + RNG.nextFloat() * 0.3F;
        }
    }

    void update(Minecraft mc, boolean enabled) {
        if (enabled) {
            if (!this.afkInitDone) {
                this.afkPauseTicks = AutoBuyFilter.randomBetween(2, 20);
                this.currentAfkSpeed = 8.0F * (0.9F + RNG.nextFloat() * 0.2F) * this.speedJitterMultiplier;
                this.afkInitDone = true;
            }
            tickAfkCamera(mc);
        } else if (this.afkInitDone) {
            this.isAfkRotating = false;
            this.targetAfkYaw = Float.NaN;
            this.targetAfkPitch = Float.NaN;
            this.afkInitDone = false;
        }
    }

    private void tickAfkCamera(Minecraft mc) {
        if (mc.player == null) return;
        if (RNG.nextInt(4) == 0) {
            this.currentAfkSpeed = 8.0F * (0.8F + RNG.nextFloat() * 0.4F) * this.speedJitterMultiplier;
        }
        if (this.isAfkRotating) {
            if (this.afkRotateTicks > 0) {
                this.afkRotateTicks--;
                float curYaw = mc.player.getYRot();
                float curPitch = mc.player.getXRot();
                float deltaYaw = Mth.wrapDegrees(this.targetAfkYaw - curYaw);
                float deltaPitch = Mth.wrapDegrees(this.targetAfkPitch - curPitch);
                float speedMod = 0.9F + RNG.nextFloat() * 0.2F;
                float stepYaw = Math.min(Math.abs(deltaYaw), this.currentAfkSpeed * speedMod) * Math.signum(deltaYaw);
                float stepPitch = Math.min(Math.abs(deltaPitch), this.currentAfkSpeed * 0.9F * speedMod) * Math.signum(deltaPitch);
                if (Math.abs(deltaYaw) < 0.5F && Math.abs(deltaPitch) < 0.5F) {
                    this.isAfkRotating = false;
                    this.afkPauseTicks = AutoBuyFilter.randomBetween(2, 30);
                } else {
                    mc.player.setYRot(curYaw + stepYaw);
                    mc.player.setXRot(curPitch + stepPitch);
                }
            } else {
                this.isAfkRotating = false;
                this.afkPauseTicks = AutoBuyFilter.randomBetween(2, 30);
            }
        } else if (this.afkPauseTicks > 0) {
            this.afkPauseTicks--;
        } else {
            this.targetAfkYaw = mc.player.getYRot() + (RNG.nextFloat() * 160.0F - 80.0F);
            this.targetAfkPitch = Mth.clamp(mc.player.getXRot() + (RNG.nextFloat() * 60.0F - 30.0F), -80.0F, 80.0F);
            this.afkRotateTicks = AutoBuyFilter.randomBetween(1, 10);
            this.isAfkRotating = true;
            this.currentAfkSpeed = 8.0F * (0.8F + RNG.nextFloat() * 0.4F) * this.speedJitterMultiplier;
        }
    }
}
