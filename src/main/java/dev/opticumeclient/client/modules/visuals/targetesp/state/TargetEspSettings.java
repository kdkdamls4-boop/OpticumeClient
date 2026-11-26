package dev.opticumeclient.client.modules.visuals.targetesp.state;

import net.minecraft.util.Mth;

/**
 * Configuration state for TargetESP modes and visual effects.
 */
public final class TargetEspSettings {
    public static float ringSpeed = 1.2F;
    public static String ringType = "Тип 1";
    public static String squareType = "Тип 1";
    public static int soulsCount = 3;
    public static boolean redOnHit = true;

    public static String ghostType = "Тип 1";
    public static boolean ghostGlow = false;
    public static boolean ghostThroughWalls = true;

    public static String crystalType = "Тип 1";
    public static boolean crystalsThroughWalls = false;

    public static String lightningType = "Тип 2";
    public static boolean lightningThroughWalls = false;
    public static boolean surfaceLighting = true;

    public static boolean distortionEnabled = false;
    public static float distortionStrength = 12.0F;

    public static boolean jellyThroughWalls = true;
    public static float jellyParticleSize = 0.2F;
    public static int jellyLayers = 14;

    public static String pentagramType = "Тип 1";
    public static int cardCount = 4;
    public static float cardSpeed = 1.0F;
    public static boolean cardsThroughWalls = false;

    private TargetEspSettings() {
    }

    public static void setSettings(
            float speed, String ring, int souls, boolean hitRed, String ghost,
            String crystal, boolean crystalWalls, String lightning, boolean lightningWalls,
            boolean lighting, String square
    ) {
        ringSpeed = Float.isFinite(speed) ? Mth.clamp(speed, 0.1F, 5.0F) : 1.2F;
        ringType = ring != null && !ring.isEmpty() ? ring : "Тип 1";
        squareType = square != null && !square.isEmpty() ? square : "Тип 1";
        soulsCount = Mth.clamp(souls, 2, 4);
        redOnHit = hitRed;
        ghostType = ghost != null && !ghost.isEmpty() ? ghost : "Тип 1";
        crystalType = crystal != null && !crystal.isEmpty() ? crystal : "Тип 1";
        crystalsThroughWalls = crystalWalls;
        lightningType = lightning != null && !lightning.isEmpty() ? lightning : "Тип 2";
        lightningThroughWalls = lightningWalls;
        surfaceLighting = lighting;
    }

    public static void setDistortionSettings(boolean enabled, float strength) {
        distortionEnabled = enabled;
        distortionStrength = Float.isFinite(strength) ? strength : 12.0F;
    }

    public static void setGhostSettings(boolean glow, boolean throughWalls) {
        ghostGlow = glow;
        ghostThroughWalls = throughWalls;
    }

    public static void setJellySettings(boolean throughWalls, float particleSize, int layers) {
        jellyThroughWalls = throughWalls;
        jellyParticleSize = Float.isFinite(particleSize) ? particleSize : 0.2F;
        jellyLayers = layers;
    }

    public static void setExtraSettings(String pentagram, int cards, float speed, boolean throughWalls) {
        pentagramType = pentagram != null && !pentagram.isEmpty() ? pentagram : "Тип 1";
        cardCount = Mth.clamp(cards, 2, 12);
        cardSpeed = Float.isFinite(speed) ? Mth.clamp(speed, 0.1F, 5.0F) : 1.0F;
        cardsThroughWalls = throughWalls;
    }
}
