package tools.design_sandbox;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.opticumeclient.client.gui.ClickGuiStyle;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.render.ColorUtils;
import dev.opticumeclient.client.render.Theme;
import dev.opticumeclient.client.render.ThemeManager;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Headless Design Sandbox for OpticumeClient.
 * Renders real {@link ThemeManager} + {@link SystemTheme#computePalette} themes into PNG contact sheets,
 * HUD layout previews, and ClickGUI mockups with automated WCAG contrast and overlap audits.
 * Zero Minecraft / Vulkan window startup required.
 */
public final class DesignSandboxMain {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Font FONT_REGULAR = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final Font FONT_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 12);
    private static final Font FONT_SMALL = new Font(Font.SANS_SERIF, Font.PLAIN, 10);

    private record HudBox(String name, int x, int y, int w, int h) {
    }

    private DesignSandboxMain() {
    }

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of("tools/design_sandbox/out");
        String targetTheme = null;
        boolean renderAll = false;
        for (int i = 0; i < args.length; i++) {
            if ("--out".equals(args[i]) && i + 1 < args.length) {
                outDir = Path.of(args[++i]);
            } else if ("--theme".equals(args[i]) && i + 1 < args.length) {
                targetTheme = args[++i];
            } else if ("--all".equals(args[i])) {
                renderAll = true;
            }
        }
        Files.createDirectories(outDir);

        // Isolate MenuConfigStore/ThemeManager writes in a temporary gameDir so repo stays clean
        Path tempGameDir = Files.createTempDirectory("opticume_sandbox_");
        System.setProperty("opticume.gameDir", tempGameDir.toString());

        List<Theme> themes = ThemeManager.getInstance().getThemes();
        JsonObject report = new JsonObject();
        report.addProperty("themeCount", themes.size());
        JsonArray themeResults = new JsonArray();
        int criticalCount = 0;
        int warnCount = 0;

        // 1. Render full matrix of ALL built-in themes (Dark + Light, Opticume style)
        renderThemeMatrix(themes, outDir.resolve("theme_matrix.png"));

        for (Theme t : themes) {
            for (boolean dark : new boolean[]{true, false}) {
                for (ClickGuiStyle style : new ClickGuiStyle[]{ClickGuiStyle.OPTICUME, ClickGuiStyle.SYSTEM}) {
                    SystemTheme.PaletteSnapshot pal = computeFor(t, style, dark);
                    double fgBg = SystemTheme.wcagContrast(pal.foreground(), pal.bg());
                    double mutedBg = SystemTheme.wcagContrast(pal.mutedFg(), pal.bg());
                    double primSurf = SystemTheme.wcagContrast(pal.primary(), pal.surface());
                    double onPrim = SystemTheme.wcagContrast(pal.onPrimary(), pal.primary());

                    String status = "PASS";
                    if (fgBg < 4.5 || onPrim < 4.5) {
                        status = "FAIL";
                        criticalCount++;
                    } else if (mutedBg < 2.8 || primSurf < 2.5) {
                        status = "WARN";
                        warnCount++;
                    }

                    JsonObject entry = new JsonObject();
                    entry.addProperty("theme", t.getName());
                    entry.addProperty("tone", t.getTone().name());
                    entry.addProperty("style", style.name());
                    entry.addProperty("mode", dark ? "DARK" : "LIGHT");
                    entry.addProperty("fgBg", round2(fgBg));
                    entry.addProperty("mutedBg", round2(mutedBg));
                    entry.addProperty("primarySurface", round2(primSurf));
                    entry.addProperty("onPrimaryPrimary", round2(onPrim));
                    entry.addProperty("status", status);
                    themeResults.add(entry);
                }
            }
        }
        report.add("themes", themeResults);
        report.addProperty("criticalContrastFailures", criticalCount);
        report.addProperty("contrastWarnings", warnCount);

        // 2. Render detailed HUD & ClickGUI previews for selected theme(s)
        List<Theme> previewThemes = new ArrayList<>();
        if (targetTheme != null && !targetTheme.isBlank()) {
            for (Theme t : themes) {
                if (t.getName().equalsIgnoreCase(targetTheme.trim())) {
                    previewThemes.add(t);
                    break;
                }
            }
        }
        if (previewThemes.isEmpty()) {
            // Default representative pair: first dark + first light theme
            Theme firstDark = null;
            Theme firstLight = null;
            for (Theme t : themes) {
                if (firstDark == null && t.getTone() == Theme.ThemeTone.DARK) firstDark = t;
                if (firstLight == null && t.getTone() == Theme.ThemeTone.LIGHT) firstLight = t;
            }
            if (firstDark != null) previewThemes.add(firstDark);
            if (firstLight != null && firstLight != firstDark) previewThemes.add(firstLight);
        }
        if (renderAll && previewThemes.size() > 2) {
            previewThemes = previewThemes.subList(0, 2);
        }

        List<String> hudOverlaps = new ArrayList<>();
        for (Theme t : previewThemes) {
            String slug = slugify(t.getName());
            for (boolean dark : new boolean[]{true, false}) {
                SystemTheme.PaletteSnapshot optPal = computeFor(t, ClickGuiStyle.OPTICUME, dark);
                String mode = dark ? "dark" : "light";
                List<String> ov = renderHudPreview(t, optPal, dark, outDir.resolve("hud_preview_" + slug + "_" + mode + ".png"));
                if (hudOverlaps.isEmpty()) {
                    hudOverlaps.addAll(ov);
                }
                renderClickGuiPreview(t, optPal, ClickGuiStyle.OPTICUME, dark,
                        outDir.resolve("clickgui_preview_" + slug + "_" + mode + "_opticume.png"));
                if (renderAll && t == previewThemes.get(0)) {
                    SystemTheme.PaletteSnapshot sysPal = computeFor(t, ClickGuiStyle.SYSTEM, dark);
                    renderClickGuiPreview(t, sysPal, ClickGuiStyle.SYSTEM, dark,
                            outDir.resolve("clickgui_preview_" + slug + "_" + mode + "_system.png"));
                }
            }
        }

        JsonArray ovArr = new JsonArray();
        hudOverlaps.forEach(ovArr::add);
        report.add("hudOverlaps", ovArr);

        Files.writeString(outDir.resolve("audit_report.json"), GSON.toJson(report), StandardCharsets.UTF_8);

        System.out.printf(Locale.US,
                "DesignSandbox complete: %d themes audited, %d FAIL, %d WARN, %d HUD overlaps -> %s%n",
                themes.size(), criticalCount, warnCount, hudOverlaps.size(), outDir.toAbsolutePath());

        // Cleanup temp gameDir best-effort
        try (var walk = Files.walk(tempGameDir)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }

        if (criticalCount > 0) {
            System.exit(1);
        }
    }

    private static SystemTheme.PaletteSnapshot computeFor(Theme t, ClickGuiStyle style, boolean dark) {
        return SystemTheme.computePalette(
                style,
                dark ? 1.0f : 0.0f,
                t.getPrimaryColor(),
                t.getSecondaryColor(),
                t.getBackgroundColor(),
                t.getCardColor(),
                t.getTextColor(),
                t.getMutedTextColor(),
                t.getTone(),
                t.hasUserModifiedText()
        );
    }

    private static void renderThemeMatrix(List<Theme> themes, Path out) throws IOException {
        int cols = 4;
        int cellW = 340;
        int cellH = 128;
        int pad = 16;
        int headerH = 52;
        int rows = (int) Math.ceil(themes.size() / (double) cols);
        int imgW = pad + cols * (cellW + pad);
        int imgH = headerH + pad + rows * (cellH + pad);

        BufferedImage img = new BufferedImage(imgW, imgH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setupGraphics(img);
        g.setColor(new Color(0x0E1016));
        g.fillRect(0, 0, imgW, imgH);

        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        g.setColor(new Color(0xF4F6FF));
        g.drawString("OpticumeClient Theme Matrix (" + themes.size() + " themes · Dark & Light WCAG Audit)", pad, 34);

        for (int i = 0; i < themes.size(); i++) {
            Theme t = themes.get(i);
            int col = i % cols;
            int row = i / cols;
            int x = pad + col * (cellW + pad);
            int y = headerH + pad + row * (cellH + pad);

            g.setColor(new Color(0x161922));
            g.fill(new RoundRectangle2D.Float(x, y, cellW, cellH, 12, 12));
            g.setColor(new Color(0x282E3E));
            g.draw(new RoundRectangle2D.Float(x, y, cellW, cellH, 12, 12));

            // Header name + accent bar
            g.setColor(toAwt(t.getPrimaryColor(), 255));
            g.fill(new RoundRectangle2D.Float(x + 12, y + 10, 8, 16, 4, 4));
            g.setFont(FONT_BOLD);
            g.setColor(new Color(0xF4F6FF));
            g.drawString(t.getName() + " (" + t.getTone().name() + ")", x + 26, y + 22);

            drawThemeHalf(g, t, true, x + 10, y + 34, (cellW - 28) / 2, 82);
            drawThemeHalf(g, t, false, x + 18 + (cellW - 28) / 2, y + 34, (cellW - 28) / 2, 82);
        }

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }

    private static void drawThemeHalf(Graphics2D g, Theme t, boolean dark, int x, int y, int w, int h) {
        SystemTheme.PaletteSnapshot pal = computeFor(t, ClickGuiStyle.OPTICUME, dark);
        double fgBg = SystemTheme.wcagContrast(pal.foreground(), pal.bg());
        double primSurf = SystemTheme.wcagContrast(pal.primary(), pal.surface());
        double onPrim = SystemTheme.wcagContrast(pal.onPrimary(), pal.primary());
        boolean fail = fgBg < 4.5 || onPrim < 4.5;
        boolean warn = !fail && primSurf < 2.5;

        g.setColor(toAwt(pal.bg(), 255));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, 8, 8));
        g.setColor(toAwt(pal.border(), 220));
        g.draw(new RoundRectangle2D.Float(x, y, w, h, 8, 8));

        // Surface card
        g.setColor(toAwt(pal.surface(), 255));
        g.fill(new RoundRectangle2D.Float(x + 6, y + 20, w - 12, 34, 6, 6));

        // Primary button
        g.setColor(toAwt(pal.primary(), 255));
        g.fill(new RoundRectangle2D.Float(x + 12, y + 28, 56, 18, 5, 5));
        g.setFont(FONT_SMALL);
        g.setColor(toAwt(pal.onPrimary(), 255));
        g.drawString("Active", x + 22, y + 40);

        // Text sample on bg & surface
        g.setColor(toAwt(pal.foreground(), 255));
        g.drawString(dark ? "DARK" : "LIGHT", x + 8, y + 14);
        g.setColor(toAwt(pal.mutedFg(), 255));
        g.drawString("Muted", x + 76, y + 40);

        String badge = fail ? "FAIL" : (warn ? "WARN" : "PASS");
        Color badgeCol = fail ? new Color(0xEF4444) : (warn ? new Color(0xF59E0B) : new Color(0x22C55E));
        g.setColor(badgeCol);
        g.fill(new RoundRectangle2D.Float(x + w - 40, y + 4, 34, 13, 4, 4));
        g.setColor(Color.WHITE);
        g.drawString(badge, x + w - 36, y + 14);

        g.setColor(toAwt(pal.foreground(), 235));
        g.drawString(String.format(Locale.US, "fg %.1f · onP %.1f", fgBg, onPrim), x + 8, y + 72);
    }

    private static List<String> renderHudPreview(Theme t, SystemTheme.PaletteSnapshot pal, boolean dark, Path out) throws IOException {
        int W = 1440;
        int H = 900;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setupGraphics(img);

        // MC-like atmospheric sky + grass horizon backdrop
        g.setPaint(dark
                ? new GradientPaint(0, 0, new Color(0x0E1629), 0, H, new Color(0x1E293B))
                : new GradientPaint(0, 0, new Color(0x7CB7F7), 0, H, new Color(0xDDECFB)));
        g.fillRect(0, 0, W, H);
        g.setColor(dark ? new Color(0x142419) : new Color(0x4E8E43));
        g.fillRect(0, H - 230, W, 230);

        // Scaled HUD boxes matching logical 960x540 -> 1.5x (1440x810)
        List<HudBox> boxes = List.of(
                new HudBox("DynamicIsland", 597, 12, 246, 36),
                new HudBox("Watermark", 591, 64, 258, 54),
                new HudBox("ArrayList", 1210, 14, 210, 210),
                new HudBox("Keystrokes", 14, 190, 112, 134),
                new HudBox("BPS", 14, 342, 102, 32),
                new HudBox("ArmorHUD", 14, 392, 152, 190),
                new HudBox("PotionHUD", 14, 606, 210, 88),
                new HudBox("Cooldowns", 240, 260, 216, 92),
                new HudBox("Hotkeys", 920, 300, 206, 86),
                new HudBox("TargetHUD", 780, 480, 262, 88),
                new HudBox("TotemCounter", 570, 652, 208, 40),
                new HudBox("Coordinates", 14, 706, 154, 32),
                new HudBox("Notifications", 1160, 570, 260, 48)
        );

        List<String> overlaps = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            HudBox a = boxes.get(i);
            for (int j = i + 1; j < boxes.size(); j++) {
                HudBox b = boxes.get(j);
                int ox = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x);
                int oy = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
                if (ox > 8 && oy > 8) {
                    overlaps.add(a.name + " <-> " + b.name);
                }
            }
        }

        int accent = pal.primary();
        for (HudBox b : boxes) {
            drawGlassPanel(g, b.x, b.y, b.w, b.h, pal, accent, 10);
            g.setFont(FONT_BOLD);
            g.setColor(toAwt(pal.foreground(), 255));
            if (b.name.equals("DynamicIsland")) {
                g.drawString("13:33  |  172 FPS  |  24 ms", b.x + 44, b.y + 22);
            } else if (b.name.equals("BPS")) {
                g.drawString("0.0 BPS", b.x + 14, b.y + 21);
            } else if (b.name.equals("Coordinates")) {
                g.drawString("XYZ: 20, 67, 4 [N]", b.x + 14, b.y + 21);
            } else if (b.name.equals("TotemCounter")) {
                g.drawString("Totems: 9   GApples: 9", b.x + 28, b.y + 24);
            } else {
                g.drawString(b.name, b.x + 12, b.y + 22);
                g.setFont(FONT_SMALL);
                g.setColor(toAwt(pal.mutedFg(), 255));
                if (b.name.equals("TargetHUD")) {
                    g.setColor(toAwt(accent, 255));
                    g.fill(new RoundRectangle2D.Float(b.x + 12, b.y + 52, b.w - 24, 16, 6, 6));
                    g.setColor(toAwt(pal.onPrimary(), 255));
                    g.drawString("20.0 HP", b.x + 98, b.y + 64);
                } else {
                    g.drawString("Sample · Привет 144", b.x + 12, b.y + Math.min(b.h - 10, 42));
                }
            }
        }

        // Top-left banner
        g.setColor(new Color(0, 0, 0, 145));
        g.fill(new RoundRectangle2D.Float(14, 14, 420, 32, 8, 8));
        g.setFont(FONT_BOLD);
        g.setColor(Color.WHITE);
        g.drawString("HUD Preview: " + t.getName() + " (" + (dark ? "Dark" : "Light") + ") · Overlaps: " + overlaps.size(), 26, 35);

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
        return overlaps;
    }

    private static void renderClickGuiPreview(Theme t, SystemTheme.PaletteSnapshot pal, ClickGuiStyle style,
                                              boolean dark, Path out) throws IOException {
        int W = 1440;
        int H = 900;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setupGraphics(img);

        g.setPaint(dark
                ? new GradientPaint(0, 0, new Color(0x0B0E17), W, H, new Color(0x161D2E))
                : new GradientPaint(0, 0, new Color(0xDCE6F5), W, H, new Color(0xEFF4FC)));
        g.fillRect(0, 0, W, H);

        int wx = 120, wy = 75, ww = 1200, wh = 750;
        drawGlassPanel(g, wx, wy, ww, wh, pal, pal.border(), 16);

        // Top bar
        g.setColor(toAwt(pal.surface(), 255));
        g.fill(new RoundRectangle2D.Float(wx + 12, wy + 12, ww - 24, 52, 10, 10));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g.setColor(toAwt(pal.foreground(), 255));
        g.drawString("OpticumeClient · Themes (" + style.name() + " / " + (dark ? "Dark" : "Light") + ")", wx + 28, wy + 44);

        // Sidebar
        g.setColor(toAwt(pal.surface(), 255));
        g.fill(new RoundRectangle2D.Float(wx + 12, wy + 76, 180, wh - 88, 10, 10));
        String[] cats = {"Combat", "Movement", "Visuals", "Optimization", "Themes", "AutoBuy", "Neuro", "Configs"};
        for (int i = 0; i < cats.length; i++) {
            int cy = wy + 92 + i * 42;
            boolean active = "Themes".equals(cats[i]);
            if (active) {
                g.setColor(toAwt(pal.primary(), 255));
                g.fill(new RoundRectangle2D.Float(wx + 22, cy, 160, 32, 7, 7));
                g.setColor(toAwt(pal.onPrimary(), 255));
            } else {
                g.setColor(toAwt(pal.mutedFg(), 255));
            }
            g.setFont(FONT_BOLD);
            g.drawString(cats[i], wx + 36, cy + 20);
        }

        // Right editor with [Colors | Shimmer | Font]
        int ex = wx + 820, ey = wy + 76, ew = 368, eh = wh - 88;
        drawGlassPanel(g, ex, ey, ew, eh, pal, pal.border(), 12);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.setColor(toAwt(pal.foreground(), 255));
        g.drawString(t.getName(), ex + 16, ey + 30);

        String[] subTabs = {"Colors", "Shimmer", "Font"};
        int tabW = (ew - 32 - 12) / 3;
        for (int i = 0; i < 3; i++) {
            int tx = ex + 16 + i * (tabW + 6);
            boolean sel = i == 2;
            g.setColor(sel ? toAwt(pal.primary(), 255) : toAwt(pal.elevated(), 255));
            g.fill(new RoundRectangle2D.Float(tx, ey + 52, tabW, 28, 6, 6));
            g.setColor(sel ? toAwt(pal.onPrimary(), 255) : toAwt(pal.foreground(), 255));
            g.setFont(FONT_BOLD);
            g.drawString(subTabs[i], tx + 24, ey + 70);
        }

        String[] fonts = {"SF Pro", "Product Sans", "Inter", "Dreamline SF", "Vanilla"};
        for (int i = 0; i < fonts.length; i++) {
            int fy = ey + 96 + i * 44;
            boolean sel = i == 0;
            g.setColor(sel ? toAwt(pal.primary(), 255) : toAwt(pal.surface(), 255));
            g.fill(new RoundRectangle2D.Float(ex + 16, fy, ew - 32, 36, 7, 7));
            g.setColor(sel ? toAwt(pal.primary(), 255) : toAwt(pal.border(), 220));
            g.draw(new RoundRectangle2D.Float(ex + 16, fy, ew - 32, 36, 7, 7));
            g.setFont(FONT_BOLD);
            g.setColor(sel ? toAwt(pal.onPrimary(), 255) : toAwt(pal.foreground(), 255));
            g.drawString(fonts[i] + "  ·  Привет 144", ex + 28, fy + 22);
        }

        // Module cards showcase in center area
        String[] mods = {"MemoryCleaner", "EntityCulling", "FrameSync", "VideoOptimizer"};
        for (int i = 0; i < mods.length; i++) {
            int mx = wx + 208 + (i % 2) * 300;
            int my = wy + 92 + (i / 2) * 90;
            drawGlassPanel(g, mx, my, 284, 72, pal, pal.primary(), 10);
            g.setFont(FONT_BOLD);
            g.setColor(toAwt(pal.foreground(), 255));
            g.drawString(mods[i], mx + 16, my + 30);
            g.setFont(FONT_SMALL);
            g.setColor(toAwt(pal.mutedFg(), 255));
            g.drawString("Active · Safe backup ON", mx + 16, my + 50);
            g.setColor(toAwt(pal.primary(), 255));
            g.fill(new RoundRectangle2D.Float(mx + 220, my + 24, 48, 22, 11, 11));
            g.setColor(toAwt(pal.onPrimary(), 255));
            g.drawString("ON", mx + 236, my + 39);
        }

        g.dispose();
        ImageIO.write(img, "PNG", out.toFile());
    }

    private static void drawGlassPanel(Graphics2D g, int x, int y, int w, int h,
                                       SystemTheme.PaletteSnapshot pal, int borderCol, int r) {
        g.setColor(toAwt(pal.bg(), 230));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r, r));
        g.setStroke(new BasicStroke(1.2f));
        g.setColor(toAwt(borderCol, 190));
        g.draw(new RoundRectangle2D.Float(x, y, w, h, r, r));
    }

    private static Graphics2D setupGraphics(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private static Color toAwt(int argb, int overrideAlpha) {
        int r = (argb >>> 16) & 0xFF;
        int gr = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return new Color(r, gr, b, Math.max(0, Math.min(255, overrideAlpha)));
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String slugify(String raw) {
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }
}
