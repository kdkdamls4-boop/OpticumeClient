package dev.opticumeclient.client.config;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compact UTF-8 JSON + GZIP + URL-safe Base64 codec for sharing configs ({@code OC_CFG1:})
 * and themes ({@code OC_THM1:}) via clipboard with strict zip-bomb and payload size bounds.
 */
public final class ClipboardCodec {
    public static final String CONFIG_PREFIX = "OC_CFG1:";
    public static final int MAX_CONFIG_CHARS = 256 * 1024;
    public static final int MAX_CONFIG_BYTES = 512 * 1024;

    public static final String THEME_PREFIX = "OC_THM1:";
    public static final int MAX_THEME_CHARS = 16 * 1024;
    public static final int MAX_THEME_BYTES = 32 * 1024;

    public static final String AUTOBUY_PREFIX = "OC_AB1:";
    public static final int MAX_AUTOBUY_CHARS = 256 * 1024;
    public static final int MAX_AUTOBUY_BYTES = 512 * 1024;

    private static final Gson COMPACT_GSON = new Gson();

    private ClipboardCodec() {
    }

    public static String encode(String prefix, JsonObject obj) {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("Prefix is required");
        }
        if (obj == null) {
            throw new IllegalArgumentException("Payload object is null");
        }
        byte[] utf8 = COMPACT_GSON.toJson(obj).getBytes(StandardCharsets.UTF_8);
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(128, utf8.length / 2));
            try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
                gzip.write(utf8);
            }
            String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray());
            return prefix + b64;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode payload", e);
        }
    }

    public static JsonObject decode(String rawInput, String expectedPrefix, int maxChars, int maxDecompressedBytes) {
        if (rawInput == null) {
            throw new IllegalArgumentException("Clipboard is empty");
        }
        String trimmed = rawInput.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Clipboard is empty");
        }
        if (trimmed.length() > maxChars) {
            throw new IllegalArgumentException("Code exceeds maximum length (" + maxChars + " chars)");
        }
        if (expectedPrefix == null || !trimmed.startsWith(expectedPrefix)) {
            throw new IllegalArgumentException("Invalid code prefix (expected " + expectedPrefix + ")");
        }

        String payload = trimmed.substring(expectedPrefix.length()).replaceAll("\\s+", "");
        if (payload.isEmpty()) {
            throw new IllegalArgumentException("Empty code payload");
        }

        byte[] rawBytes;
        try {
            rawBytes = Base64.getUrlDecoder().decode(payload);
        } catch (IllegalArgumentException urlErr) {
            try {
                rawBytes = Base64.getDecoder().decode(payload);
            } catch (IllegalArgumentException stdErr) {
                throw new IllegalArgumentException("Invalid Base64 payload");
            }
        }

        byte[] jsonBytes = isGzip(rawBytes)
                ? gunzipBounded(rawBytes, maxDecompressedBytes)
                : checkPlainBounds(rawBytes, maxDecompressedBytes);

        String jsonStr = new String(jsonBytes, StandardCharsets.UTF_8);
        JsonElement el;
        try {
            el = JsonParser.parseString(jsonStr);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON payload");
        }
        if (el == null || !el.isJsonObject()) {
            throw new IllegalArgumentException("Decoded payload is not a JSON object");
        }
        return el.getAsJsonObject();
    }

    private static boolean isGzip(byte[] bytes) {
        return bytes != null && bytes.length >= 2
                && (bytes[0] & 0xFF) == 0x1F
                && (bytes[1] & 0xFF) == 0x8B;
    }

    private static byte[] checkPlainBounds(byte[] bytes, int maxBytes) {
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException("Payload exceeds size limit (" + maxBytes + " bytes)");
        }
        return bytes;
    }

    private static byte[] gunzipBounded(byte[] compressed, int maxDecompressedBytes) {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxDecompressedBytes, 8192))) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = gzip.read(buf)) != -1) {
                total += n;
                if (total > maxDecompressedBytes) {
                    throw new IllegalArgumentException("Payload exceeds size limit (" + maxDecompressedBytes + " bytes)");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException e) {
            throw new IllegalArgumentException("Corrupted compressed payload");
        }
    }
}
