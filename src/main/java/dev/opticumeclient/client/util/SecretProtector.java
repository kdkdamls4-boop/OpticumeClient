package dev.opticumeclient.client.util;

import com.sun.jna.platform.win32.Crypt32Util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/**
 * Shared helper for protecting local credentials using Windows DPAPI.
 */
public final class SecretProtector {
    public static final String DPAPI_PREFIX = "dpapi:";

    private SecretProtector() {
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    public static boolean supportsProtectedSecretStorage() {
        return isWindows();
    }

    public static String protectSecret(String plain) {
        if (plain == null || plain.isEmpty() || !isWindows()) {
            return "";
        }
        try {
            byte[] enc = Crypt32Util.cryptProtectData(plain.getBytes(StandardCharsets.UTF_8));
            return DPAPI_PREFIX + Base64.getEncoder().encodeToString(enc);
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String unprotectSecret(String stored) {
        if (stored == null || stored.isBlank() || !stored.startsWith(DPAPI_PREFIX) || !isWindows()) {
            return "";
        }
        try {
            byte[] enc = Base64.getDecoder().decode(stored.substring(DPAPI_PREFIX.length()));
            byte[] dec = Crypt32Util.cryptUnprotectData(enc);
            return new String(dec, StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return "";
        }
    }
}
