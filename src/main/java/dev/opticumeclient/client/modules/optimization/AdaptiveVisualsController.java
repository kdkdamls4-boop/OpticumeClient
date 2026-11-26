package dev.opticumeclient.client.modules.optimization;

import net.minecraft.client.Minecraft;

/**
 * Dynamic FPS-budget controller for {@link VideoOptimizerModule}'s Adaptive Visuals mode.
 * Uses time-weighted EMA frame time with hysteresis and cooldowns to step through Tier 0..3
 * without mutating any user-saved {@code Setting}s on other modules.
 */
public final class AdaptiveVisualsController {
    public static final String PROFILE_GENTLE = "Gentle";
    public static final String PROFILE_BALANCED = "Balanced";
    public static final String PROFILE_AGGRESSIVE = "Aggressive";

    private static final long STEP_DOWN_COOLDOWN_NS = 2_000_000_000L; // 2.0s below target * 0.88
    private static final long STEP_UP_COOLDOWN_NS = 5_000_000_000L;   // 5.0s above target * 1.08
    private static final long MAX_FRAME_DT_NS = 250_000_000L;         // Clamp alt-tab/loading spikes to 250ms

    private static final AdaptiveVisualsController INSTANCE = new AdaptiveVisualsController();

    private volatile boolean enabled = false;
    private volatile int targetFps = 60;
    private volatile String profile = PROFILE_BALANCED;

    private volatile int tier = 0;
    private volatile float emaFrameMs = 16.67f;
    private long lastFrameNs = 0L;
    private long belowTargetNs = 0L;
    private long aboveTargetNs = 0L;
    private boolean emaInitialized = false;

    private AdaptiveVisualsController() {
    }

    public static AdaptiveVisualsController getInstance() {
        return INSTANCE;
    }

    public void configure(boolean enabled, int targetFps, String profile) {
        this.targetFps = Math.max(30, Math.min(165, targetFps));
        this.profile = normalizeProfile(profile);
        if (this.enabled != enabled) {
            this.enabled = enabled;
            if (!enabled) {
                reset();
            }
        }
    }

    public void reset() {
        this.tier = 0;
        this.emaFrameMs = 1000.0f / Math.max(30, this.targetFps);
        this.lastFrameNs = 0L;
        this.belowTargetNs = 0L;
        this.aboveTargetNs = 0L;
        this.emaInitialized = false;
    }

    public void onFrameEnd() {
        if (!this.enabled) {
            if (this.tier != 0) {
                reset();
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            this.lastFrameNs = 0L;
            this.belowTargetNs = 0L;
            this.aboveTargetNs = 0L;
            this.tier = 0;
            this.emaInitialized = false;
            return;
        }
        long now = System.nanoTime();
        if (this.lastFrameNs == 0L) {
            this.lastFrameNs = now;
            return;
        }
        long dtNs = now - this.lastFrameNs;
        this.lastFrameNs = now;
        recordFrameDeltaNs(dtNs);
    }

    public void recordFrameDeltaNs(long dtNs) {
        if (!this.enabled) {
            this.tier = 0;
            return;
        }
        long clampedNs = Math.max(500_000L, Math.min(MAX_FRAME_DT_NS, dtNs));
        float frameMs = clampedNs / 1_000_000.0f;
        if (!this.emaInitialized) {
            this.emaFrameMs = frameMs;
            this.emaInitialized = true;
        } else {
            float dtSec = clampedNs / 1.0e9f;
            float alpha = 1.0f - (float) Math.exp(-dtSec / 0.35f);
            this.emaFrameMs += (frameMs - this.emaFrameMs) * alpha;
        }

        float emaFps = getEmaFps();
        float lowThreshold = this.targetFps * 0.88f;
        float highThreshold = this.targetFps * 1.08f;

        if (emaFps < lowThreshold) {
            this.aboveTargetNs = 0L;
            this.belowTargetNs += clampedNs;
            if (this.belowTargetNs >= STEP_DOWN_COOLDOWN_NS) {
                if (this.tier < 3) {
                    this.tier++;
                }
                this.belowTargetNs = 0L;
            }
        } else if (emaFps > highThreshold) {
            this.belowTargetNs = 0L;
            this.aboveTargetNs += clampedNs;
            if (this.aboveTargetNs >= STEP_UP_COOLDOWN_NS) {
                if (this.tier > 0) {
                    this.tier--;
                }
                this.aboveTargetNs = 0L;
            }
        } else {
            this.belowTargetNs = 0L;
            this.aboveTargetNs = 0L;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getTier() {
        return enabled ? tier : 0;
    }

    public int getTargetFps() {
        return targetFps;
    }

    public String getProfile() {
        return profile;
    }

    public float getEmaFps() {
        return 1000.0f / Math.max(0.5f, emaFrameMs);
    }

    public int getBlurPassesCap() {
        int t = getTier();
        if (t <= 0) return Integer.MAX_VALUE;
        return switch (profile) {
            case PROFILE_GENTLE -> switch (t) {
                case 1 -> 3;
                case 2 -> 2;
                default -> 1;
            };
            case PROFILE_AGGRESSIVE -> 1;
            default -> t == 1 ? 2 : 1;
        };
    }

    public boolean isLiquidGlassAllowed() {
        int t = getTier();
        if (t <= 1) return true;
        return switch (profile) {
            case PROFILE_GENTLE -> true;
            case PROFILE_AGGRESSIVE -> false;
            default -> t < 3;
        };
    }

    public int getAtmosphereQualityCap() {
        int t = getTier();
        if (t <= 0) return 2;
        if (PROFILE_AGGRESSIVE.equals(profile)) return 0;
        if (PROFILE_GENTLE.equals(profile)) return t == 1 ? 1 : 0;
        return t == 1 ? 1 : 0;
    }

    public boolean allowAtmosphereDda() {
        int t = getTier();
        if (t <= 0) return true;
        return switch (profile) {
            case PROFILE_GENTLE -> t <= 2;
            case PROFILE_AGGRESSIVE -> false;
            default -> t <= 1;
        };
    }

    public boolean allowFogBlur() {
        int t = getTier();
        if (t <= 0) return true;
        return switch (profile) {
            case PROFILE_GENTLE -> t <= 2;
            case PROFILE_AGGRESSIVE -> false;
            default -> t <= 1;
        };
    }

    public boolean allowWetWorld() {
        int t = getTier();
        if (t <= 0) return true;
        return switch (profile) {
            case PROFILE_GENTLE -> t <= 2;
            case PROFILE_AGGRESSIVE -> false;
            default -> t <= 1;
        };
    }

    public int getMotionBlurSamplesCap() {
        int t = getTier();
        if (t <= 0) return Integer.MAX_VALUE;
        return switch (profile) {
            case PROFILE_GENTLE -> switch (t) {
                case 1 -> 12;
                case 2 -> 8;
                default -> 0;
            };
            case PROFILE_AGGRESSIVE -> t == 1 ? 6 : 0;
            default -> switch (t) {
                case 1 -> 8;
                case 2 -> 4;
                default -> 0;
            };
        };
    }

    public boolean allowEspDualBlur() {
        int t = getTier();
        if (t <= 0) return true;
        return switch (profile) {
            case PROFILE_GENTLE -> t <= 1;
            case PROFILE_AGGRESSIVE -> false;
            default -> t <= 1;
        };
    }

    public boolean allowJumpPostFx() {
        int t = getTier();
        if (t <= 1) return true;
        return PROFILE_GENTLE.equals(profile) && t == 2;
    }

    public float getParticleBudgetMultiplier() {
        int t = getTier();
        if (t <= 0) return 1.0f;
        return switch (profile) {
            case PROFILE_GENTLE -> switch (t) {
                case 1 -> 0.85f;
                case 2 -> 0.65f;
                default -> 0.45f;
            };
            case PROFILE_AGGRESSIVE -> switch (t) {
                case 1 -> 0.50f;
                case 2 -> 0.25f;
                default -> 0.15f;
            };
            default -> switch (t) {
                case 1 -> 0.70f;
                case 2 -> 0.45f;
                default -> 0.25f;
            };
        };
    }

    public float getTrailBudgetMultiplier() {
        int t = getTier();
        if (t <= 0) return 1.0f;
        return switch (profile) {
            case PROFILE_GENTLE -> switch (t) {
                case 1 -> 0.85f;
                case 2 -> 0.70f;
                default -> 0.50f;
            };
            case PROFILE_AGGRESSIVE -> switch (t) {
                case 1 -> 0.55f;
                case 2 -> 0.30f;
                default -> 0.20f;
            };
            default -> switch (t) {
                case 1 -> 0.75f;
                case 2 -> 0.50f;
                default -> 0.30f;
            };
        };
    }

    public int getHandsBloomLevelsCap() {
        int t = getTier();
        if (t <= 0) return 2;
        if (PROFILE_AGGRESSIVE.equals(profile)) return 1;
        return t >= 2 ? 1 : 2;
    }

    public boolean allowHandsMirror() {
        int t = getTier();
        if (t <= 1) return true;
        return PROFILE_GENTLE.equals(profile) && t == 2;
    }

    private static String normalizeProfile(String raw) {
        if (PROFILE_GENTLE.equalsIgnoreCase(raw)) return PROFILE_GENTLE;
        if (PROFILE_AGGRESSIVE.equalsIgnoreCase(raw)) return PROFILE_AGGRESSIVE;
        return PROFILE_BALANCED;
    }
}
