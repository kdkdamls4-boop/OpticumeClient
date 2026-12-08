package dev.opticumeclient.tests;

import dev.opticumeclient.client.render.font.MsdfFontData;
import dev.opticumeclient.client.render.font.MsdfFontFace;

import java.io.StringReader;
import java.util.Random;

public final class MsdfFontFaceCacheTest {
    private static final String SAMPLE_FONT_JSON = """
            {
              "atlas": { "distanceRange": 8.0, "size": 32.0, "width": 256.0, "height": 256.0, "yOrigin": "bottom" },
              "metrics": { "lineHeight": 1.2, "ascender": 0.9, "descender": -0.25 },
              "glyphs": [
                { "unicode": 32, "advance": 0.30 },
                { "unicode": 46, "advance": 0.25 },
                { "unicode": 65, "advance": 0.70 },
                { "unicode": 86, "advance": 0.70 },
                { "unicode": 120, "advance": 0.50 },
                { "unicode": 1071, "advance": 0.65 }
              ],
              "kerning": [
                { "unicode1": 65, "unicode2": 86, "advance": -0.15 },
                { "unicode1": 86, "unicode2": 65, "advance": 0.05 }
              ]
            }
            """;

    private MsdfFontFaceCacheTest() {
    }

    private static MsdfFontFace createTestFace() {
        MsdfFontData data = MsdfFontData.parse(new StringReader(SAMPLE_FONT_JSON));
        return new MsdfFontFace("test", null, null, data);
    }

    public static void runAll() {
        TestSupport.test("MsdfFontFace loads ASCII, Cyrillic, fallback glyphs, and supportsText ignores MC codes", () -> {
            MsdfFontFace face = createTestFace();
            TestSupport.assertNotNull(face.getGlyph('A'), "ASCII glyph present");
            TestSupport.assertNotNull(face.getGlyph('\u042F'), "Cyrillic extra glyph Я present");
            TestSupport.assertNotNull(face.getGlyph('\u00D7'), "Fallback × -> x works");
            TestSupport.assertNotNull(face.getGlyph('\u00B7'), "Fallback · -> . works");

            TestSupport.assertTrue(face.supportsText("\u00A7aAV \u042F\u00D7"), "supported text with § codes");
            TestSupport.assertFalse(face.supportsText("AVZ"), "missing glyph Z returns false");
        });

        TestSupport.test("MsdfFontFace FastUtil kerning, tab expansion, and §-stripping compute accurate widths", () -> {
            MsdfFontFace face = createTestFace();
            // A (0.70) + V (0.70) + kern(-0.15) = 1.25 * 10 = 12.5
            TestSupport.assertNear(12.5, face.getWidth("AV", 10.0f), 1.0e-4, "AV negative kerning");
            // V (0.70) + A (0.70) + kern(+0.05) = 1.45 * 10 = 14.5
            TestSupport.assertNear(14.5, face.getWidth("VA", 10.0f), 1.0e-4, "VA positive kerning");
            // §a is skipped without breaking kerning between A and V
            TestSupport.assertNear(12.5, face.getWidth("\u00A7aAV", 10.0f), 1.0e-4, "color code does not alter width");
            // Tab = 4 * space(0.30) = 1.20 * 10 = 12.0
            TestSupport.assertNear(12.0, face.getWidth("\t", 10.0f), 1.0e-4, "tab width");
        });

        TestSupport.test("MsdfFontFace trimToWidth runs linearly, preserves § pairs, and caches bounded widths", () -> {
            MsdfFontFace face = createTestFace();
            TestSupport.assertEquals("", face.trimToWidth("", 10.0f, 20.0f), "empty string");
            TestSupport.assertEquals("", face.trimToWidth(null, 10.0f, 20.0f), "null string");
            TestSupport.assertEquals("AV", face.trimToWidth("AV", 10.0f, 15.0f), "fits without trim");
            TestSupport.assertEquals("..", face.trimToWidth("AAAA", 10.0f, 5.0f), "tiny maxWidth yields ..");

            // ".." width at px=10 is 5.0. Budget for maxWidth=19.0 is 14.0 -> "AA" is 14.0 -> "AA.."
            TestSupport.assertEquals("AA..", face.trimToWidth("AAAA", 10.0f, 19.0f), "exact trim AA..");
            TestSupport.assertEquals("\u00A7aAA..", face.trimToWidth("\u00A7aAAAA", 10.0f, 19.0f), "§ code prefix preserved");
            TestSupport.assertEquals("..", face.trimToWidth("\u00A7aAAAA", 10.0f, 8.0f), "never leaves dangling §");

            // Bounded cache check (> 2048 unique short strings)
            for (int i = 0; i < 2300; i++) {
                StringBuilder sb = new StringBuilder();
                int v = i;
                for (int b = 0; b < 12; b++) {
                    sb.append((v & (1 << b)) != 0 ? 'A' : 'x');
                }
                face.getWidth(sb.toString(), 10.0f);
            }
            TestSupport.assertTrue(face.getBaseWidthCacheSize() <= 2048,
                    "baseWidthCache remains bounded <= 2048 (actual=" + face.getBaseWidthCacheSize() + ")");

            int beforeLong = face.getBaseWidthCacheSize();
            String longStr = "A".repeat(200);
            float w1 = face.getWidth(longStr, 10.0f);
            TestSupport.assertNear(1400.0, w1, 0.01, "long string width still computed accurately");
            TestSupport.assertEquals(beforeLong, face.getBaseWidthCacheSize(), "long string (>160 chars) not cached");
        });

        TestSupport.test("MsdfFontFace trimToWidth accounts for kerning to dot and guards NaN/non-positive maxWidth", () -> {
            String kernToDotJson = """
                    {
                      "atlas": { "distanceRange": 8.0, "size": 32.0, "width": 256.0, "height": 256.0, "yOrigin": "bottom" },
                      "metrics": { "lineHeight": 1.2, "ascender": 0.9, "descender": -0.25 },
                      "glyphs": [
                        { "unicode": 32, "advance": 0.30 },
                        { "unicode": 46, "advance": 0.25 },
                        { "unicode": 65, "advance": 0.70 },
                        { "unicode": 86, "advance": 0.70 },
                        { "unicode": 120, "advance": 0.50 }
                      ],
                      "kerning": [
                        { "unicode1": 65, "unicode2": 46, "advance": 0.35 },
                        { "unicode1": 86, "unicode2": 46, "advance": -0.10 },
                        { "unicode1": 65, "unicode2": 86, "advance": -0.15 }
                      ]
                    }
                    """;
            MsdfFontFace face = new MsdfFontFace("kern_dot_test", null, null,
                    MsdfFontData.parse(new StringReader(kernToDotJson)));

            TestSupport.assertEquals("", face.trimToWidth("AAAA", 10.0f, Float.NaN), "NaN maxWidth yields empty");
            TestSupport.assertEquals("", face.trimToWidth("AAAA", 10.0f, 0.0f), "zero maxWidth yields empty");
            TestSupport.assertEquals("", face.trimToWidth("AAAA", 10.0f, -5.0f), "negative maxWidth yields empty");
            TestSupport.assertEquals("AAAA", face.trimToWidth("AAAA", 10.0f, Float.POSITIVE_INFINITY),
                    "+Inf maxWidth preserves full string");

            // "AA.." would be (0.70 + 0.70 + 0.35(kern A->.) + 0.25 + 0.25) * 10 = 22.5 > 19.0!
            // Must trim back to "A.." (0.70 + 0.35 + 0.50) * 10 = 15.5 <= 19.0.
            String trimmed = face.trimToWidth("AAAA", 10.0f, 19.0f);
            TestSupport.assertEquals("A..", trimmed, "positive A->. kerning prevents overshoot");
            TestSupport.assertTrue(face.getWidth(trimmed, 10.0f) <= 19.0f + 1.0e-4f,
                    "trimmed width fits maxWidth (actual=" + face.getWidth(trimmed, 10.0f) + ")");

            // Deterministic fuzz over 250 random strings and budgets
            Random rng = new Random(42L);
            char[] alphabet = {'A', 'V', 'x', '.', '\t', ' '};
            for (int t = 0; t < 250; t++) {
                int len = 3 + rng.nextInt(18);
                StringBuilder sb = new StringBuilder(len);
                for (int k = 0; k < len; k++) {
                    sb.append(alphabet[rng.nextInt(alphabet.length)]);
                }
                float maxW = 5.0f + rng.nextFloat() * 75.0f;
                String res = face.trimToWidth(sb.toString(), 10.0f, maxW);
                float actualW = face.getWidth(res, 10.0f);
                TestSupport.assertTrue(actualW <= maxW + 1.0e-4f,
                        "fuzz case " + t + " overshot maxW=" + maxW + " with actual=" + actualW + " (" + res + ")");
            }
        });
    }
}
