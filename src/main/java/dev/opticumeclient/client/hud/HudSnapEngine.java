package dev.opticumeclient.client.hud;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Pure-Java magnetic HUD snapping and guide-line fade state engine.
 * Supports screen margins, screen centers, and neighbor alignment with an 8px gap.
 */
public final class HudSnapEngine {
    public static final float SNAP_DISTANCE = 5.5f;
    public static final float SCREEN_MARGIN = 6.0f;
    public static final float NEIGHBOR_GAP = 8.0f;

    public record RectBounds(String id, float x, float y, float w, float h) {
    }

    public record SnapGuide(float x1, float y1, float x2, float y2, boolean vertical, float coord) {
    }

    public static final class GuideState {
        private SnapGuide guide;
        private float alpha;
        private boolean active;

        public GuideState(SnapGuide guide, float alpha, boolean active) {
            this.guide = guide;
            this.alpha = alpha;
            this.active = active;
        }

        public SnapGuide getGuide() {
            return guide;
        }

        public float getAlpha() {
            return alpha;
        }

        public boolean isActive() {
            return active;
        }
    }

    public record SnapOutcome(float x, float y, boolean xSnapped, boolean ySnapped, List<SnapGuide> matchedGuides) {
    }

    private HudSnapEngine() {
    }

    public static SnapOutcome computeSnap(RectBounds target, List<RectBounds> others, float screenW, float screenH) {
        if (target == null) {
            return new SnapOutcome(0.0f, 0.0f, false, false, List.of());
        }
        float curX = target.x();
        float curY = target.y();
        float w = Math.max(1.0f, target.w());
        float h = Math.max(1.0f, target.h());

        float bestXDist = SNAP_DISTANCE + 0.0001f;
        float snappedX = curX;
        boolean xSnapped = false;
        SnapGuide bestXGuide = null;

        // 1. Screen Margins & Center (X)
        float dLeft = Math.abs(curX - SCREEN_MARGIN);
        if (dLeft < bestXDist) {
            bestXDist = dLeft;
            snappedX = SCREEN_MARGIN;
            xSnapped = true;
            bestXGuide = new SnapGuide(SCREEN_MARGIN, 0.0f, SCREEN_MARGIN, screenH, true, SCREEN_MARGIN);
        }

        float dRight = Math.abs((curX + w) - (screenW - SCREEN_MARGIN));
        if (dRight < bestXDist) {
            bestXDist = dRight;
            snappedX = screenW - w - SCREEN_MARGIN;
            xSnapped = true;
            float lx = screenW - SCREEN_MARGIN;
            bestXGuide = new SnapGuide(lx, 0.0f, lx, screenH, true, lx);
        }

        float dCenterX = Math.abs((curX + w * 0.5f) - (screenW * 0.5f));
        if (dCenterX < bestXDist) {
            bestXDist = dCenterX;
            snappedX = (screenW - w) * 0.5f;
            xSnapped = true;
            float lx = screenW * 0.5f;
            bestXGuide = new SnapGuide(lx, 0.0f, lx, screenH, true, lx);
        }

        // 2. Screen Margins & Center (Y)
        float bestYDist = SNAP_DISTANCE + 0.0001f;
        float snappedY = curY;
        boolean ySnapped = false;
        SnapGuide bestYGuide = null;

        float dTop = Math.abs(curY - SCREEN_MARGIN);
        if (dTop < bestYDist) {
            bestYDist = dTop;
            snappedY = SCREEN_MARGIN;
            ySnapped = true;
            bestYGuide = new SnapGuide(0.0f, SCREEN_MARGIN, screenW, SCREEN_MARGIN, false, SCREEN_MARGIN);
        }

        float dBot = Math.abs((curY + h) - (screenH - SCREEN_MARGIN));
        if (dBot < bestYDist) {
            bestYDist = dBot;
            snappedY = screenH - h - SCREEN_MARGIN;
            ySnapped = true;
            float ly = screenH - SCREEN_MARGIN;
            bestYGuide = new SnapGuide(0.0f, ly, screenW, ly, false, ly);
        }

        float dCenterY = Math.abs((curY + h * 0.5f) - (screenH * 0.5f));
        if (dCenterY < bestYDist) {
            bestYDist = dCenterY;
            snappedY = (screenH - h) * 0.5f;
            ySnapped = true;
            float ly = screenH * 0.5f;
            bestYGuide = new SnapGuide(0.0f, ly, screenW, ly, false, ly);
        }

        // 3. Neighbor Widget Snapping (best minimum distance wins)
        RectBounds bestYNeighbor = null;
        float bestYCoord = 0.0f;

        if (others != null) {
            for (int i = 0, n = others.size(); i < n; i++) {
                RectBounds other = others.get(i);
                if (other == null || (target.id() != null && target.id().equals(other.id()))) {
                    continue;
                }
                float ox = other.x();
                float oy = other.y();
                float ow = Math.max(1.0f, other.w());
                float oh = Math.max(1.0f, other.h());

                float spanMinY = Math.min(curY, oy) - 6.0f;
                float spanMaxY = Math.max(curY + h, oy + oh) + 6.0f;

                // Left-to-Left
                float dLL = Math.abs(curX - ox);
                if (dLL < bestXDist) {
                    bestXDist = dLL;
                    snappedX = ox;
                    xSnapped = true;
                    bestXGuide = new SnapGuide(ox, spanMinY, ox, spanMaxY, true, ox);
                }

                // Right-to-Right
                float dRR = Math.abs((curX + w) - (ox + ow));
                if (dRR < bestXDist) {
                    bestXDist = dRR;
                    snappedX = ox + ow - w;
                    xSnapped = true;
                    float lx = ox + ow;
                    bestXGuide = new SnapGuide(lx, spanMinY, lx, spanMaxY, true, lx);
                }

                // CenterX-to-CenterX
                float dCX = Math.abs((curX + w * 0.5f) - (ox + ow * 0.5f));
                if (dCX < bestXDist) {
                    bestXDist = dCX;
                    snappedX = ox + ow * 0.5f - w * 0.5f;
                    xSnapped = true;
                    float lx = ox + ow * 0.5f;
                    bestXGuide = new SnapGuide(lx, spanMinY, lx, spanMaxY, true, lx);
                }

                // Left-to-Right with 8px gap
                float candLR = ox + ow + NEIGHBOR_GAP;
                float dLR = Math.abs(curX - candLR);
                if (dLR < bestXDist) {
                    bestXDist = dLR;
                    snappedX = candLR;
                    xSnapped = true;
                    float lx = ox + ow + NEIGHBOR_GAP * 0.5f;
                    bestXGuide = new SnapGuide(lx, spanMinY, lx, spanMaxY, true, lx);
                }

                // Right-to-Left with 8px gap
                float candRL = ox - w - NEIGHBOR_GAP;
                float dRL = Math.abs((curX + w) - (ox - NEIGHBOR_GAP));
                if (dRL < bestXDist) {
                    bestXDist = dRL;
                    snappedX = candRL;
                    xSnapped = true;
                    float lx = ox - NEIGHBOR_GAP * 0.5f;
                    bestXGuide = new SnapGuide(lx, spanMinY, lx, spanMaxY, true, lx);
                }

                // Top-to-Top
                float dTT = Math.abs(curY - oy);
                if (dTT < bestYDist) {
                    bestYDist = dTT;
                    snappedY = oy;
                    ySnapped = true;
                    bestYNeighbor = other;
                    bestYCoord = oy;
                    bestYGuide = null;
                }

                // Bottom-to-Bottom
                float dBB = Math.abs((curY + h) - (oy + oh));
                if (dBB < bestYDist) {
                    bestYDist = dBB;
                    snappedY = oy + oh - h;
                    ySnapped = true;
                    bestYNeighbor = other;
                    bestYCoord = oy + oh;
                    bestYGuide = null;
                }

                // CenterY-to-CenterY
                float dCY = Math.abs((curY + h * 0.5f) - (oy + oh * 0.5f));
                if (dCY < bestYDist) {
                    bestYDist = dCY;
                    snappedY = oy + oh * 0.5f - h * 0.5f;
                    ySnapped = true;
                    bestYNeighbor = other;
                    bestYCoord = oy + oh * 0.5f;
                    bestYGuide = null;
                }

                // Top-to-Bottom with 8px gap
                float candTB = oy + oh + NEIGHBOR_GAP;
                float dTB = Math.abs(curY - candTB);
                if (dTB < bestYDist) {
                    bestYDist = dTB;
                    snappedY = candTB;
                    ySnapped = true;
                    bestYNeighbor = other;
                    bestYCoord = oy + oh + NEIGHBOR_GAP * 0.5f;
                    bestYGuide = null;
                }

                // Bottom-to-Top with 8px gap
                float candBT = oy - h - NEIGHBOR_GAP;
                float dBT = Math.abs((curY + h) - (oy - NEIGHBOR_GAP));
                if (dBT < bestYDist) {
                    bestYDist = dBT;
                    snappedY = candBT;
                    ySnapped = true;
                    bestYNeighbor = other;
                    bestYCoord = oy - NEIGHBOR_GAP * 0.5f;
                    bestYGuide = null;
                }
            }
        }

        float maxX = Math.max(2.0f, screenW - w - 2.0f);
        float maxY = Math.max(2.0f, screenH - h - 2.0f);
        float finalX = Math.max(2.0f, Math.min(maxX, snappedX));
        float finalY = Math.max(2.0f, Math.min(maxY, snappedY));

        if (bestYNeighbor != null) {
            float minX = Math.min(finalX, bestYNeighbor.x()) - 6.0f;
            float maxSpanX = Math.max(finalX + w, bestYNeighbor.x() + Math.max(1.0f, bestYNeighbor.w())) + 6.0f;
            bestYGuide = new SnapGuide(minX, bestYCoord, maxSpanX, bestYCoord, false, bestYCoord);
        }

        List<SnapGuide> matched = new ArrayList<>(2);
        if (xSnapped && bestXGuide != null) {
            matched.add(bestXGuide);
        }
        if (ySnapped && bestYGuide != null) {
            matched.add(bestYGuide);
        }
        return new SnapOutcome(finalX, finalY, xSnapped, ySnapped, matched);
    }

    public static void updateGuideStates(List<GuideState> states, List<SnapGuide> activeNow, float dt) {
        if (states == null) return;
        for (int i = 0, n = states.size(); i < n; i++) {
            states.get(i).active = false;
        }
        if (activeNow != null) {
            for (int i = 0, n = activeNow.size(); i < n; i++) {
                SnapGuide g = activeNow.get(i);
                if (g == null) continue;
                GuideState existing = null;
                for (int j = 0, m = states.size(); j < m; j++) {
                    GuideState s = states.get(j);
                    if (s.guide.vertical() == g.vertical() && Math.abs(s.guide.coord() - g.coord()) < 0.5f) {
                        existing = s;
                        break;
                    }
                }
                if (existing != null) {
                    existing.guide = g;
                    existing.active = true;
                } else {
                    states.add(new GuideState(g, 0.0f, true));
                }
            }
        }

        float safeDt = Float.isFinite(dt) && dt > 0.0f ? Math.min(0.1f, dt) : 0.0f;
        float rateIn = safeDt > 0.0f ? 1.0f - (float) Math.exp(-18.0f * safeDt) : 0.0f;
        float rateOut = safeDt > 0.0f ? 1.0f - (float) Math.exp(-10.0f * safeDt) : 0.0f;

        Iterator<GuideState> it = states.iterator();
        while (it.hasNext()) {
            GuideState s = it.next();
            if (s.active) {
                s.alpha += (1.0f - s.alpha) * rateIn;
                if (s.alpha > 0.995f) s.alpha = 1.0f;
            } else {
                s.alpha += (0.0f - s.alpha) * rateOut;
                if (s.alpha <= 0.01f) {
                    it.remove();
                }
            }
        }
    }
}
