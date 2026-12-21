package dev.opticumeclient.client.render;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class TextureAssets {
    // Asset textures copied from ThunderHack / CIS reference pack
    public static final Identifier FIREFLY = Identifier.fromNamespaceAndPath("opticumeclient", "textures/firefly.png");
    public static final Identifier STAR = Identifier.fromNamespaceAndPath("opticumeclient", "textures/star.png");
    public static final Identifier HITBUBBLE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/hitbubble.png");
    public static final Identifier THUD = Identifier.fromNamespaceAndPath("opticumeclient", "textures/thud.png");
    public static final Identifier MINI_LOGO = Identifier.fromNamespaceAndPath("opticumeclient", "textures/mini_logo.png");
    public static final Identifier FPS_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "textures/fps.png");
    public static final Identifier PING_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "textures/ping.png");
    public static final Identifier COORDS_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "textures/coords.png");
    public static final Identifier SPEED_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "textures/speedometer.png");

    // Menu & ClickGUI icons (assets/opticumeclient/textures/menu/icons/*.png)
    public static final Identifier MENU_PANORAMA = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/panorama.png");

    // Desire pre-baked PNG icons converted from SVGs (assets/opticumeclient/textures/desire/*)
    public static final Identifier DESIRE_MENU_SINGLEPLAYER = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/title/singleplayer.png");
    public static final Identifier DESIRE_MENU_MULTIPLAYER = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/title/multiplayer.png");
    public static final Identifier DESIRE_MENU_ALTMANAGER = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/title/accounts.png");
    public static final Identifier DESIRE_MENU_SETTINGS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/title/options.png");
    public static final Identifier DESIRE_MENU_QUIT = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/title/quit.png");
    public static final Identifier DESIRE_GUI_CHECK = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/gui/check.png");
    public static final Identifier DESIRE_GUI_INFO = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/gui/info_fill.png");
    public static final Identifier DESIRE_GUI_KEYBOARD_BIG = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/gui/keyboard.png");
    public static final Identifier DESIRE_GUI_PENCIL = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/gui/pencil.png");
    public static final Identifier DESIRE_GUI_SEARCH = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/gui/search.png");
    public static final Identifier DESIRE_GUI_TRASH = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/gui/trash.png");
    public static final Identifier DESIRE_GUI_PALETTE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/clickgui/palette.png");
    public static final Identifier DESIRE_GUI_AUTOBUY = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/clickgui/cart.png");
    public static final Identifier DESIRE_GUI_EVENTS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/events/glyphs/sparkle.png");
    public static final Identifier DESIRE_EVENT_CLOCK = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/events/glyphs/clock.png");
    public static final Identifier DESIRE_EVENT_PIN = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/events/glyphs/pin.png");
    public static final Identifier DESIRE_EVENT_SERVER = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/events/glyphs/server.png");
    public static final Identifier DESIRE_EVENT_SPARKLE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/events/glyphs/sparkle.png");
    public static final Identifier DESIRE_HUD_PIN = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_pin.png");
    public static final Identifier DESIRE_HUD_CROSS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_cross.png");
    public static final Identifier DESIRE_HUD_USER = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_user.png");
    public static final Identifier DESIRE_HUD_GAUGE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_gauge.png");
    public static final Identifier DESIRE_HUD_CLOCK = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_clock.png");
    public static final Identifier DESIRE_HUD_HOME = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_home.png");
    public static final Identifier DESIRE_HUD_GLOBE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_globe.png");
    public static final Identifier DESIRE_HUD_LAYERS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_layers.png");
    public static final Identifier DESIRE_HUD_STAR = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/wm_star.png");
    public static final Identifier DESIRE_HUD_BOLT = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/hud/logo_bolt.png");
    public static final Identifier DESIRE_ICON_COOLDOWNS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/menu/icons/cooldowns.png");
    public static final Identifier DESIRE_GLOW = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/esp/glow.png");
    public static final Identifier DESIRE_GPS_ARROW = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/esp/arrow_gps.png");
    public static final Identifier DESIRE_ARROWS_TRIANGLE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/arrows/triangle.png");
    public static final Identifier DESIRE_NAMETAGS_HEART = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/nametags/heart.png");
    public static final Identifier DESIRE_JUMP_RING = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/other_visuals/jump.png");
    public static final Identifier DESIRE_PARTICLE_GLOW = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/glow.png");
    public static final Identifier DESIRE_PARTICLE_HEX_ORBIZ = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/orbiznew.png");
    public static final Identifier DESIRE_PARTICLE_HEX_STAR = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/star.png");
    public static final Identifier DESIRE_PARTICLE_HEX_HEART = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/heart.png");
    public static final Identifier DESIRE_PARTICLE_HEX_DOLLAR = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/dollar.png");
    public static final Identifier DESIRE_PARTICLE_HEX_SNOWFLAKE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/snowflake.png");
    public static final Identifier DESIRE_PARTICLE_HEX_CROWN = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/crown.png");
    public static final Identifier DESIRE_PARTICLE_HEX_LIGHTNING = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/lightning.png");
    public static final Identifier DESIRE_PARTICLE_HEX_LINE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/line.png");
    public static final Identifier DESIRE_PARTICLE_HEX_POINT = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/point.png");
    public static final Identifier DESIRE_PARTICLE_HEX_RHOMBUS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/rhombus.png");
    public static final Identifier DESIRE_PARTICLE_HEX_SPARK = Identifier.fromNamespaceAndPath("opticumeclient", "textures/desire/images/particles/hex/spark.png");

    public static final Identifier ICON_ALL = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_all.png");
    public static final Identifier ICON_FAVORITES = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_favorites.png");
    public static final Identifier ICON_STAR_FILLED = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/star_filled.png");
    public static final Identifier ICON_COMBAT = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_combat.png");
    public static final Identifier ICON_VISUALS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_visuals.png");
    public static final Identifier ICON_OPTIMIZATION = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_optimization.png");
    public static final Identifier ICON_HUD = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_hud.png");
    public static final Identifier ICON_MOVEMENT = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_movement.png");
    public static final Identifier ICON_FRIENDS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/cat_friends.png");
    public static final Identifier ICON_CONFIGS = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/page_configs.png");
    public static final Identifier ICON_HUD_EDITOR = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/hud_editor.png");
    public static final Identifier ICON_SEARCH = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/search.png");
    public static final Identifier ICON_MOON = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/moon.png");
    public static final Identifier ICON_SUN = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/sun.png");
    public static final Identifier ICON_SIDEBAR = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/sidebar_toggle.png");
    public static final Identifier ICON_COLLAPSE = Identifier.fromNamespaceAndPath("opticumeclient", "textures/menu/icons/collapse.png");

    // Procedurally generated runtime textures (100% guaranteed to exist in TextureManager)
    public static final Identifier GLOW_RADIAL = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/glow_radial");
    public static final Identifier ROUNDED_CORNER_MASK = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/rounded_corner_mask");
    public static final Identifier ROUNDED_OUTLINE_MASK = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/rounded_outline_mask");
    public static final Identifier ROUNDED_INVERSE_CORNER_MASK = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/rounded_inverse_corner_mask");
    public static final Identifier COLOR_HUE_STRIP = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/color_hue_strip");
    public static final Identifier COLOR_SV_SAT_GRAD = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/color_sv_sat_grad");
    public static final Identifier COLOR_SV_VAL_GRAD = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/color_sv_val_grad");
    public static final Identifier COLOR_ALPHA_CHECKER = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/color_alpha_checker");
    public static final Identifier COLOR_ALPHA_GRAD = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/color_alpha_grad");
    public static final Identifier HUD_HEART_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/hud_heart_icon");
    public static final Identifier HUD_HUNGER_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/hud_hunger_icon");
    public static final Identifier SLOT_HELMET_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/slot_helmet_icon");
    public static final Identifier SLOT_CHESTPLATE_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/slot_chestplate_icon");
    public static final Identifier SLOT_LEGGINGS_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/slot_leggings_icon");
    public static final Identifier SLOT_BOOTS_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/slot_boots_icon");
    public static final Identifier SLOT_SHIELD_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/slot_shield_icon");
    public static final Identifier UI_BOOK_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/ui_book_icon");
    public static final Identifier UI_BUG_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/ui_bug_icon");
    public static final Identifier UI_FEEDBACK_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/ui_feedback_icon");
    public static final Identifier UI_REPORT_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/ui_report_icon");
    public static final Identifier UI_ARROW_RIGHT_ICON = Identifier.fromNamespaceAndPath("opticumeclient", "dynamic/ui_arrow_right_icon");

    public static final int CORNER_ATLAS_W = 512;
    public static final int CORNER_ATLAS_H = 64;
    public static final int MAX_ATLAS_RADIUS = 20;
    private static final int[] CORNER_U_OFFSETS = new int[MAX_ATLAS_RADIUS + 1];

    static {
        int u = 0;
        for (int r = 1; r <= MAX_ATLAS_RADIUS; r++) {
            CORNER_U_OFFSETS[r] = u;
            u += r * 2 + 2; // 2px padding between radius cells to prevent UV bleeding
        }
    }

    private static boolean initialized = false;

    private TextureAssets() {}

    public static int clampCornerRadius(int ir) {
        return Math.max(1, Math.min(MAX_ATLAS_RADIUS, ir));
    }

    public static int getCornerAtlasU(int ir) {
        return CORNER_U_OFFSETS[clampCornerRadius(ir)];
    }

    public static void ensureInitialized() {
        if (initialized) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) return;
        try {
            // 1. Generate 128x128 radial Gaussian glow texture
            int size = 128;
            NativeImage glowImg = new NativeImage(size, size, false);
            float center = (size - 1) * 0.5f;
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    float dx = (x - center) / center;
                    float dy = (y - center) / center;
                    float distSq = dx * dx + dy * dy;
                    if (distSq >= 1.0f) {
                        glowImg.setPixel(x, y, 0x00FFFFFF);
                    } else {
                        float falloff = (float) Math.exp(-distSq * 4.2f) * (1.0f - distSq);
                        int alpha = Math.max(0, Math.min(255, (int) (falloff * 255.0f)));
                        glowImg.setPixel(x, y, (alpha << 24) | 0x00FFFFFF);
                    }
                }
            }
            DynamicTexture glowTex = new DynamicTexture(() -> "opticume_glow_radial", glowImg);
            mc.getTextureManager().register(GLOW_RADIAL, glowTex);

            // 2. Generate 512x64 1:1 multi-radius 4x4-supersampled SDF corner & outline atlases (r = 1..20)
            NativeImage cornerImg = new NativeImage(CORNER_ATLAS_W, CORNER_ATLAS_H, false);
            NativeImage outlineImg = new NativeImage(CORNER_ATLAS_W, CORNER_ATLAS_H, false);
            NativeImage invCornerImg = new NativeImage(CORNER_ATLAS_W, CORNER_ATLAS_H, false);
            for (int y = 0; y < CORNER_ATLAS_H; y++) {
                for (int x = 0; x < CORNER_ATLAS_W; x++) {
                    cornerImg.setPixel(x, y, 0x00FFFFFF);
                    outlineImg.setPixel(x, y, 0x00FFFFFF);
                    invCornerImg.setPixel(x, y, 0x00FFFFFF);
                }
            }

            for (int r = 1; r <= MAX_ATLAS_RADIUS; r++) {
                int u0 = CORNER_U_OFFSETS[r];
                int diam = r * 2;
                float rOuter = (float) r;
                float rInner = Math.max(0.0f, r - 1.05f);
                for (int py = 0; py < diam; py++) {
                    for (int px = 0; px < diam; px++) {
                        // 4x4 subpixel supersampling for silky-smooth anti-aliased edges at exact 1:1 pixel scale
                        float fillCov = 0.0f;
                        float outCov = 0.0f;
                        for (int sy = 0; sy < 4; sy++) {
                            float subY = (py + (sy + 0.5f) * 0.25f) - r;
                            for (int sx = 0; sx < 4; sx++) {
                                float subX = (px + (sx + 0.5f) * 0.25f) - r;
                                float dist = (float) Math.hypot(subX, subY);
                                float cFill = Math.max(0.0f, Math.min(1.0f, rOuter - dist + 0.35f));
                                fillCov += cFill;

                                float cOutOuter = Math.max(0.0f, Math.min(1.0f, rOuter - dist + 0.35f));
                                float cOutInner = Math.max(0.0f, Math.min(1.0f, dist - rInner + 0.35f));
                                outCov += Math.min(cOutOuter, cOutInner);
                            }
                        }
                        int fillAlpha = Math.max(0, Math.min(255, Math.round((fillCov / 16.0f) * 255.0f)));
                        int outAlpha = Math.max(0, Math.min(255, Math.round((outCov / 16.0f) * 255.0f)));
                        int invAlpha = 255 - fillAlpha;
                        cornerImg.setPixel(u0 + px, py, (fillAlpha << 24) | 0x00FFFFFF);
                        outlineImg.setPixel(u0 + px, py, (outAlpha << 24) | 0x00FFFFFF);
                        invCornerImg.setPixel(u0 + px, py, (invAlpha << 24) | 0x00FFFFFF);
                    }
                }
            }

            DynamicTexture cornerTex = new DynamicTexture(() -> "opticume_rounded_corner_mask", cornerImg);
            mc.getTextureManager().register(ROUNDED_CORNER_MASK, cornerTex);

            DynamicTexture outlineTex = new DynamicTexture(() -> "opticume_rounded_outline_mask", outlineImg);
            mc.getTextureManager().register(ROUNDED_OUTLINE_MASK, outlineTex);

            DynamicTexture invCornerTex = new DynamicTexture(() -> "opticume_rounded_inverse_corner_mask", invCornerImg);
            mc.getTextureManager().register(ROUNDED_INVERSE_CORNER_MASK, invCornerTex);

            // 6. Generate 24-bit smooth Color Picker gradient textures (with 1px clamped edge padding)
            NativeImage hueImg = new NativeImage(258, 4, false);
            NativeImage satImg = new NativeImage(258, 4, false);
            NativeImage alphaGradImg = new NativeImage(258, 4, false);
            for (int x = 0; x < 258; x++) {
                float t = Math.max(0.0f, Math.min(1.0f, (x - 1) / 255.0f));
                int hueCol = ColorUtils.hsbToRgb(Math.min(0.9999f, t), 1.0f, 1.0f, 255);
                int satAlpha = Math.round((1.0f - t) * 255.0f);
                int satCol = (satAlpha << 24) | 0x00FFFFFF;
                int aGradAlpha = Math.round(t * 255.0f);
                int aGradCol = (aGradAlpha << 24) | 0x00FFFFFF;
                for (int y = 0; y < 4; y++) {
                    hueImg.setPixel(x, y, hueCol);
                    satImg.setPixel(x, y, satCol);
                    alphaGradImg.setPixel(x, y, aGradCol);
                }
            }
            mc.getTextureManager().register(COLOR_HUE_STRIP, new DynamicTexture(() -> "opticume_color_hue_strip", hueImg));
            mc.getTextureManager().register(COLOR_SV_SAT_GRAD, new DynamicTexture(() -> "opticume_color_sv_sat_grad", satImg));
            mc.getTextureManager().register(COLOR_ALPHA_GRAD, new DynamicTexture(() -> "opticume_color_alpha_grad", alphaGradImg));

            NativeImage valImg = new NativeImage(4, 258, false);
            for (int y = 0; y < 258; y++) {
                float t = Math.max(0.0f, Math.min(1.0f, (y - 1) / 255.0f));
                int valAlpha = Math.round(t * 255.0f);
                int valCol = valAlpha << 24; // black with gradient alpha from transparent top to opaque bottom
                for (int x = 0; x < 4; x++) {
                    valImg.setPixel(x, y, valCol);
                }
            }
            mc.getTextureManager().register(COLOR_SV_VAL_GRAD, new DynamicTexture(() -> "opticume_color_sv_val_grad", valImg));

            NativeImage checkerImg = new NativeImage(128, 16, false);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 128; x++) {
                    boolean light = ((x / 4) + (y / 4)) % 2 == 0;
                    checkerImg.setPixel(x, y, light ? 0xFF3E4250 : 0xFF22252F);
                }
            }
            mc.getTextureManager().register(COLOR_ALPHA_CHECKER, new DynamicTexture(() -> "opticume_color_alpha_checker", checkerImg));

            // 7. Generate 64x64 4x4-supersampled SDF status icons for CustomHotbarHud (Hearts & Hunger)
            final int iconSize = 64;
            NativeImage heartImg = new NativeImage(iconSize, iconSize, false);
            NativeImage hungerImg = new NativeImage(iconSize, iconSize, false);
            for (int py = 0; py < iconSize; py++) {
                for (int px = 0; px < iconSize; px++) {
                    float heartCov = 0.0f;
                    float hungerCov = 0.0f;
                    for (int sy = 0; sy < 4; sy++) {
                        float fy = py + (sy + 0.5f) * 0.25f;
                        for (int sx = 0; sx < 4; sx++) {
                            float fx = px + (sx + 0.5f) * 0.25f;

                            // Heart SDF (centered at x=32, bottom tip at y=56)
                            float hx = Math.abs((fx - 32.0f) / 44.0f);
                            float hy = (56.0f - fy) / 44.0f;
                            float hSd;
                            if (hy + hx > 1.0f) {
                                hSd = (float) Math.hypot(hx - 0.25f, hy - 0.75f) - 0.35355339f;
                            } else {
                                float d1 = (float) Math.hypot(hx, hy - 1.0f);
                                float m = 0.5f * Math.max(hx + hy, 0.0f);
                                float d2 = (float) Math.hypot(hx - m, hy - m);
                                hSd = Math.min(d1, d2) * Math.signum(hx - hy);
                            }
                            heartCov += Math.max(0.0f, Math.min(1.0f, -hSd * 44.0f + 0.5f));

                            // Drumstick SDF (meat top-right, bone bottom-left)
                            float dx = (fx - 30.0f) / 34.0f;
                            float dy = (fy - 34.0f) / 34.0f;
                            float dMeat1 = (float) Math.hypot(dx - 0.24f, dy + 0.24f) - 0.42f;
                            float dMeat2 = (float) Math.hypot(dx - 0.02f, dy + 0.02f) - 0.28f;
                            float k = 0.08f;
                            float hSmooth = Math.max(k - Math.abs(dMeat1 - dMeat2), 0.0f) / k;
                            float dMeat = Math.min(dMeat1, dMeat2) - hSmooth * hSmooth * k * 0.25f;

                            float ax = -0.12f, ay = 0.12f, bx = -0.46f, by = 0.46f;
                            float pax = dx - ax, pay = dy - ay;
                            float bax = bx - ax, bay = by - ay;
                            float t = Math.max(0.0f, Math.min(1.0f, (pax * bax + pay * bay) / (bax * bax + bay * bay)));
                            float dBone = (float) Math.hypot(pax - bax * t, pay - bay * t) - 0.095f;
                            float dKnob1 = (float) Math.hypot(dx + 0.50f, dy - 0.34f) - 0.125f;
                            float dKnob2 = (float) Math.hypot(dx + 0.34f, dy - 0.50f) - 0.125f;
                            float fSd = Math.min(dMeat, Math.min(dBone, Math.min(dKnob1, dKnob2)));
                            hungerCov += Math.max(0.0f, Math.min(1.0f, -fSd * 34.0f + 0.5f));
                        }
                    }
                    int heartAlpha = Math.max(0, Math.min(255, Math.round((heartCov / 16.0f) * 255.0f)));
                    int hungerAlpha = Math.max(0, Math.min(255, Math.round((hungerCov / 16.0f) * 255.0f)));
                    heartImg.setPixel(px, py, (heartAlpha << 24) | 0x00FFFFFF);
                    hungerImg.setPixel(px, py, (hungerAlpha << 24) | 0x00FFFFFF);
                }
            }
            mc.getTextureManager().register(HUD_HEART_ICON, new DynamicTexture(() -> "opticume_hud_heart_icon", heartImg));
            mc.getTextureManager().register(HUD_HUNGER_ICON, new DynamicTexture(() -> "opticume_hud_hunger_icon", hungerImg));

            // 8. Generate 64x64 4x4-supersampled SDF icons for inventory empty slots, recipe book & pause menu
            registerSdfIcon(mc, SLOT_HELMET_ICON, "opticume_slot_helmet_icon", TextureAssets::sdHelmet);
            registerSdfIcon(mc, SLOT_CHESTPLATE_ICON, "opticume_slot_chestplate_icon", TextureAssets::sdChestplate);
            registerSdfIcon(mc, SLOT_LEGGINGS_ICON, "opticume_slot_leggings_icon", TextureAssets::sdLeggings);
            registerSdfIcon(mc, SLOT_BOOTS_ICON, "opticume_slot_boots_icon", TextureAssets::sdBoots);
            registerSdfIcon(mc, SLOT_SHIELD_ICON, "opticume_slot_shield_icon", TextureAssets::sdShield);
            registerSdfIcon(mc, UI_BOOK_ICON, "opticume_ui_book_icon", TextureAssets::sdBook);
            registerSdfIcon(mc, UI_BUG_ICON, "opticume_ui_bug_icon", TextureAssets::sdBug);
            registerSdfIcon(mc, UI_FEEDBACK_ICON, "opticume_ui_feedback_icon", TextureAssets::sdFeedback);
            registerSdfIcon(mc, UI_REPORT_ICON, "opticume_ui_report_icon", TextureAssets::sdReport);
            registerSdfIcon(mc, UI_ARROW_RIGHT_ICON, "opticume_ui_arrow_right_icon", TextureAssets::sdArrowRight);

            initialized = true;
        } catch (Throwable ignored) {
        }
    }

    @FunctionalInterface
    private interface SdfShape {
        float dist(float x, float y);
    }

    private static void registerSdfIcon(Minecraft mc, Identifier id, String name, SdfShape shape) {
        final int size = 64;
        NativeImage img = new NativeImage(size, size, false);
        for (int py = 0; py < size; py++) {
            for (int px = 0; px < size; px++) {
                float cov = 0.0f;
                for (int sy = 0; sy < 4; sy++) {
                    float ny = ((py + (sy + 0.5f) * 0.25f) / size) * 2.0f - 1.0f;
                    for (int sx = 0; sx < 4; sx++) {
                        float nx = ((px + (sx + 0.5f) * 0.25f) / size) * 2.0f - 1.0f;
                        float sd = shape.dist(nx, ny);
                        cov += Math.max(0.0f, Math.min(1.0f, -sd * 32.0f + 0.5f));
                    }
                }
                int alpha = Math.max(0, Math.min(255, Math.round((cov / 16.0f) * 255.0f)));
                img.setPixel(px, py, (alpha << 24) | 0x00FFFFFF);
            }
        }
        mc.getTextureManager().register(id, new DynamicTexture(() -> name, img));
    }

    private static float sdCircle(float x, float y, float cx, float cy, float r) {
        return (float) Math.hypot(x - cx, y - cy) - r;
    }

    private static float sdBox(float x, float y, float cx, float cy, float hw, float hh, float r) {
        float qx = Math.abs(x - cx) - hw + r;
        float qy = Math.abs(y - cy) - hh + r;
        float ox = Math.max(qx, 0.0f);
        float oy = Math.max(qy, 0.0f);
        return (float) Math.hypot(ox, oy) + Math.min(Math.max(qx, qy), 0.0f) - r;
    }

    private static float sdSegment(float x, float y, float ax, float ay, float bx, float by, float r) {
        float pax = x - ax, pay = y - ay;
        float bax = bx - ax, bay = by - ay;
        float denom = bax * bax + bay * bay;
        float t = denom > 1e-6f ? Math.max(0.0f, Math.min(1.0f, (pax * bax + pay * bay) / denom)) : 0.0f;
        return (float) Math.hypot(pax - bax * t, pay - bay * t) - r;
    }

    private static float sdHelmet(float x, float y) {
        float dome = Math.max(sdCircle(x, y, 0.0f, -0.02f, 0.64f), y - 0.14f);
        float rim = sdBox(x, y, 0.0f, 0.24f, 0.64f, 0.26f, 0.10f);
        float base = Math.min(dome, rim);
        float visor = sdBox(x, y, 0.0f, 0.16f, 0.38f, 0.15f, 0.05f);
        float noseCut = sdBox(x, y, 0.0f, 0.42f, 0.24f, 0.18f, 0.04f);
        float brow = sdBox(x, y, 0.0f, 0.02f, 0.10f, 0.16f, 0.04f);
        float cut = Math.min(visor, noseCut);
        return Math.min(Math.max(base, -cut), brow);
    }

    private static float sdChestplate(float x, float y) {
        float torso = sdBox(x, y, 0.0f, 0.10f, 0.44f, 0.58f, 0.12f);
        float shoulders = sdBox(x, y, 0.0f, -0.26f, 0.72f, 0.24f, 0.14f);
        float sleeveCut = sdBox(Math.abs(x), y, 0.72f, 0.18f, 0.26f, 0.36f, 0.06f);
        float base = Math.max(Math.min(torso, shoulders), -sleeveCut);
        float collar = sdCircle(x, y, 0.0f, -0.56f, 0.26f);
        return Math.max(base, -collar);
    }

    private static float sdLeggings(float x, float y) {
        float waist = sdBox(x, y, 0.0f, -0.44f, 0.52f, 0.18f, 0.08f);
        float legL = sdBox(x, y, -0.31f, 0.14f, 0.21f, 0.52f, 0.07f);
        float legR = sdBox(x, y, 0.31f, 0.14f, 0.21f, 0.52f, 0.07f);
        return Math.min(waist, Math.min(legL, legR));
    }

    private static float sdBoots(float x, float y) {
        float ax = Math.abs(x);
        float shaft = sdBox(ax, y, 0.34f, -0.02f, 0.19f, 0.42f, 0.07f);
        float foot = sdBox(ax, y, 0.44f, 0.36f, 0.29f, 0.18f, 0.09f);
        return Math.min(shaft, foot);
    }

    private static float sdShield(float x, float y) {
        float ax = Math.abs(x);
        // Clip top and innerTop at y <= 0 and normalize taper gradient (hypot(0.92, 0.68) = 1.144028).
        float top = Math.max(sdBox(x, y, 0.0f, -0.22f, 0.56f, 0.38f, 0.10f), y);
        float taper = (ax * 0.8042f + Math.max(y, 0.0f) * 0.5944f) - 0.4503f;
        float bottom = Math.max(taper, -y);
        float outer = Math.min(top, Math.max(bottom, y - 0.72f));
        outer = Math.max(outer, -(y + 0.64f));
        float innerTop = Math.max(sdBox(x, y, 0.0f, -0.20f, 0.36f, 0.24f, 0.06f), y);
        float innerBot = Math.max((ax * 0.8042f + Math.max(y, 0.0f) * 0.5944f) - 0.2895f, -y);
        float inner = Math.min(innerTop, Math.max(innerBot, y - 0.50f));
        inner = Math.max(inner, -(y + 0.44f));
        float centerLine = sdBox(x, y, 0.0f, 0.04f, 0.085f, 0.48f, 0.035f);
        return Math.min(Math.max(outer, -inner), centerLine);
    }

    private static float sdBook(float x, float y) {
        float leftPage = sdBox(x, y, -0.35f, -0.04f, 0.30f, 0.44f, 0.07f);
        float rightPage = sdBox(x, y, 0.35f, -0.04f, 0.30f, 0.44f, 0.07f);
        float spine = sdBox(x, y, 0.0f, 0.06f, 0.06f, 0.36f, 0.03f);
        float cover = sdBox(x, y, 0.0f, 0.40f, 0.70f, 0.10f, 0.05f);
        float body = Math.min(Math.min(leftPage, rightPage), Math.min(spine, cover));
        float lineL1 = sdBox(x, y, -0.35f, -0.18f, 0.16f, 0.055f, 0.025f);
        float lineL2 = sdBox(x, y, -0.35f, 0.04f, 0.16f, 0.055f, 0.025f);
        float lineR1 = sdBox(x, y, 0.35f, -0.18f, 0.16f, 0.055f, 0.025f);
        float lineR2 = sdBox(x, y, 0.35f, 0.04f, 0.16f, 0.055f, 0.025f);
        float lines = Math.min(Math.min(lineL1, lineL2), Math.min(lineR1, lineR2));
        return Math.max(body, -lines);
    }

    private static float sdBug(float x, float y) {
        float ax = Math.abs(x);
        float body = (float) Math.hypot(x / 0.38f, (y - 0.14f) / 0.48f) * 0.38f - 0.38f;
        float head = sdCircle(x, y, 0.0f, -0.38f, 0.21f);
        float leg1 = sdSegment(ax, y, 0.26f, -0.06f, 0.68f, -0.24f, 0.055f);
        float leg2 = sdSegment(ax, y, 0.32f, 0.16f, 0.74f, 0.16f, 0.055f);
        float leg3 = sdSegment(ax, y, 0.26f, 0.38f, 0.68f, 0.56f, 0.055f);
        float ant = sdSegment(ax, y, 0.10f, -0.52f, 0.32f, -0.76f, 0.048f);
        float split = sdBox(x, y, 0.0f, 0.20f, 0.055f, 0.40f, 0.02f);
        float legs = Math.min(Math.min(leg1, leg2), Math.min(leg3, ant));
        return Math.min(Math.max(Math.min(body, head), -split), legs);
    }

    private static float sdFeedback(float x, float y) {
        float bubble = sdBox(x, y, 0.0f, -0.10f, 0.68f, 0.50f, 0.20f);
        float tail = sdSegment(x, y, -0.38f, 0.26f, -0.52f, 0.60f, 0.10f);
        float base = Math.min(bubble, tail);
        float line1 = sdBox(x, y, -0.02f, -0.22f, 0.36f, 0.055f, 0.03f);
        float line2 = sdBox(x, y, -0.12f, 0.02f, 0.26f, 0.055f, 0.03f);
        return Math.max(base, -Math.min(line1, line2));
    }

    /**
     * Public pure-math upward-pointing rounded equilateral warning triangle with exclamation cutout.
     */
    public static float sdReport(float x, float y) {
        // Exact Euclidean rounded equilateral triangle pointing UP (apex near y=-0.58, base near y=+0.56)
        float px = Math.abs(x);
        float py = -(y - 0.14f); // flip so +py is upward
        float r = 0.52f;
        float k = 1.7320508f; // sqrt(3)
        px = px - r;
        py = py + r / k;
        if (px + k * py > 0.0f) {
            float nx = (px - k * py) * 0.5f;
            float ny = (-k * px - py) * 0.5f;
            px = nx;
            py = ny;
        }
        px -= Math.max(-2.0f * r, Math.min(0.0f, px));
        float tri = -(float) Math.hypot(px, py) * Math.signum(py) - 0.12f;
        float bar = sdBox(x, y, 0.0f, -0.08f, 0.085f, 0.20f, 0.045f);
        float dot = sdCircle(x, y, 0.0f, 0.33f, 0.085f);
        return Math.max(tri, -Math.min(bar, dot));
    }

    private static float sdArrowRight(float x, float y) {
        float shaft = sdSegment(x, y, -0.62f, 0.0f, 0.50f, 0.0f, 0.13f);
        float headTop = sdSegment(x, y, 0.06f, -0.44f, 0.54f, 0.0f, 0.13f);
        float headBot = sdSegment(x, y, 0.06f, 0.44f, 0.54f, 0.0f, 0.13f);
        return Math.min(shaft, Math.min(headTop, headBot));
    }
}
